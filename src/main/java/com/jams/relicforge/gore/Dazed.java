package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.LimbState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A creature with a broken head is dazed (design: "broken head dazes: staggered turns, misses"). Now and then it
 * reels: it stops, jerks round off its line and stumbles a step sideways before it carries on. Its blows often miss
 * (a whiff, no hurt), and what it shoots flies wide. Bosses aren't dazed (their head is a part, not their mind).
 * Only the dazed are kept, in a weak set walked once a tick, so the rest of the world pays nothing. Told by the body
 * alone, never a word.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Dazed {
    private Dazed() {}

    /** Chance a dazed creature's blow misses. */
    static final double MISS = 0.4;
    /** Ticks between reels, at least and at most; how long a reel holds it; how far round it jerks, degrees. */
    static final int REEL_MIN = 30, REEL_MAX = 80, REEL_FOR = 12;
    static final float TURN_MIN = 30, TURN_MAX = 75;
    /** How far off its line a dazed shot flies, radians at most. */
    static final double WIDE = 0.25;

    /** Dazed creatures and the game time of their next reel (negative: reeling until minus that). */
    private static final Map<Mob, long[]> DAZED = Collections.synchronizedMap(new WeakHashMap<>());

    public static boolean dazed(LivingEntity e) {
        if (!(e instanceof Mob m)) return false;
        Limbs l = Limbs.get(m);
        if (l == null || l.boss || l.plan == null || l.state == 0) return false;
        for (int i : l.plan.of(BodyPlan.Role.HEAD)) if (LimbState.stage(l.state, i) == LimbState.BROKEN) return true;
        return false;
    }

    /** After its limbs changed or it was loaded: joins or leaves the dazed. */
    static void update(LivingEntity e) {
        if (!(e instanceof Mob m) || e.level().isClientSide()) return;
        if (dazed(m)) DAZED.computeIfAbsent(m, k -> new long[]{e.level().getGameTime() + next(e.getRandom()), 0});
        else DAZED.remove(m);
    }

    private static int next(RandomSource r) {
        return REEL_MIN + r.nextInt(REEL_MAX - REEL_MIN + 1);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DAZED.isEmpty()) return;
        Mob[] all;
        synchronized (DAZED) {
            all = DAZED.keySet().toArray(new Mob[0]);
        }
        for (Mob m : all) {
            if (m == null) continue;
            if (!m.isAlive() || m.isRemoved()) {
                DAZED.remove(m);
                continue;
            }
            if (!(m.level() instanceof ServerLevel sl)) continue;
            long[] t = DAZED.get(m);
            if (t == null) continue;
            long now = sl.getGameTime();
            if (now < t[1]) {
                // Reeling: it stands swaying where it is.
                m.getNavigation().stop();
                m.setZza(0);
                m.setXxa(0);
                continue;
            }
            if (now < t[0]) continue;
            reel(sl, m);
            t[1] = now + REEL_FOR;
            t[0] = now + REEL_FOR + next(m.getRandom());
        }
    }

    /** It jerks round off its line and stumbles a step to one side. */
    private static void reel(ServerLevel sl, Mob m) {
        RandomSource r = m.getRandom();
        float turn = (TURN_MIN + r.nextFloat() * (TURN_MAX - TURN_MIN)) * (r.nextBoolean() ? 1 : -1);
        float yaw = Mth.wrapDegrees(m.getYRot() + turn);
        m.setYRot(yaw);
        m.setYHeadRot(yaw);
        m.yBodyRot = yaw;
        m.getNavigation().stop();
        if (m.onGround()) {
            double a = Math.toRadians(yaw + (turn > 0 ? 90 : -90));
            m.setDeltaMovement(m.getDeltaMovement().add(-Math.sin(a) * 0.18, 0, Math.cos(a) * 0.18));
            m.hurtMarked = true;
        }
    }

    /** A dazed creature's blow often finds nothing: a whiff where its hit should be. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attack(LivingAttackEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        Entity by = event.getSource().getEntity();
        if (!(by instanceof Mob m) || event.getSource().getDirectEntity() != m || !DAZED.containsKey(m)) return;
        if (m.getRandom().nextDouble() >= MISS) return;
        event.setCanceled(true);
        target.level().playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.HOSTILE, 0.8f, 0.7f + m.getRandom().nextFloat() * 0.2f);
    }

    /** What a dazed creature shoots flies wide. */
    @SubscribeEvent
    public static void shot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Projectile p) || DAZED.isEmpty()) return;
        if (!(p.getOwner() instanceof Mob m) || !DAZED.containsKey(m) || p.tickCount > 0) return;
        RandomSource r = m.getRandom();
        Vec3 v = p.getDeltaMovement();
        double yaw = (r.nextDouble() * 2 - 1) * WIDE, pitch = (r.nextDouble() * 2 - 1) * WIDE * 0.6;
        p.setDeltaMovement(v.yRot((float) yaw).xRot((float) pitch));
    }
}
