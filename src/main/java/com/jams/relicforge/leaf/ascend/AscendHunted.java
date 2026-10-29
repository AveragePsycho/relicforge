package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.leaf.LeafHunter;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The Hunted Ascendancy (New Leaf depth pass, step 5d). Roots: Hunted Nerves, Watchful, Quarry Sense. Prey hides from
 * the hunt (Lie Low; Gone to Ground: crouched still under a roof, nothing finds you, the double included), Rival turns
 * the double (Know Thyself, Rivalry, Spoils, Sparring; Better Copy: a beaten double fights at your side ten minutes),
 * Trophy keeps what the hunt leaves (Pelt, Fresh Kill; Mounted Head: each double beaten this run a lasting edge). Trials:
 * a double beaten while it carried a lesson, three beaten in a run, one beaten without it landing a blow, fifteen elites
 * killed while it hunts you. Tells: the Path's dark red motes; a hidden walker's breath goes still (no particles).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendHunted {
    private AscendHunted() {}

    static final int RED = 0x9A2A2A;
    /** Cold Trail: the wait after a win, multiplied. Sparring: the double's health, multiplied. */
    static final double COLD_TRAIL = 1.5, SPARRING = 0.85;
    /** Know Thyself: against the double, dealt and taken. Rivalry: everything dealt while it hunts you. */
    static final double KNOW_DEALT = 1.15, KNOW_TAKEN = 0.85, RIVALRY = 1.10;
    /** Mounted Head: per double beaten this run, dealt and taken, up to this many. */
    static final double MOUNTED_DEALT = 0.05, MOUNTED_TAKEN = 0.03;
    static final int MOUNTED_MAX = 5;
    /** Fresh Kill: a kill while the double hunts you heals this share. Pelt: the ward a win leaves (health points). */
    static final double FRESH_KILL = 0.05;
    static final float PELT_WARD = 8;
    /** Better Copy: how long a beaten double fights for you (ticks), and at what power. */
    static final int COPY_TICKS = 20 * 60 * 10;
    static final double COPY_POWER = 0.8;
    /** Lie Low and Gone to Ground: crouched still this long (ticks); Lie Low only loses creatures past this far. */
    static final int HIDE_AFTER = 40;
    static final double LIE_LOW_PAST = 12, HIDE_RANGE = 32;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long stillSince = Long.MAX_VALUE;
        Vec3 at = Vec3.ZERO;
        boolean hidden;
        /** Doubles that landed a blow on the walker (Hunted's clean trial). */
        final Set<UUID> struck = new HashSet<>();
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.HUNTED, id);
    }

    private static boolean hunted(ServerPlayer p) {
        return LeafHunter.hunting(p) != null;
    }

    private static int wins(ServerPlayer p) {
        return SpatialCore.get(p).map(c -> c.stats().leaf().ascend().counter("hunt_wins")).orElse(0);
    }

    /** Cold Trail: the wait after a win, multiplied. */
    public static double later(ServerPlayer p) {
        return has(p, "cold_trail") ? COLD_TRAIL : 1;
    }

    /** Sparring: the double's health, multiplied. */
    public static double sparring(ServerPlayer p) {
        return has(p, "sparring") ? SPARRING : 1;
    }

    /** Spoils: the trophy satchel a grade better. */
    public static Grade spoils(ServerPlayer p, Grade g) {
        if (!has(p, "spoils")) return g;
        Grade[] all = Grade.values();
        return all[Math.min(all.length - 1, g.ordinal() + 1)];
    }

    /** Gone to Ground: whether {@code p} lies hidden now (the double and every creature lose them). */
    public static boolean hidden(ServerPlayer p) {
        Live l = LIVE.peek(p);
        return l != null && l.hidden && has(p, "gone_to_ground");
    }

    /** The double hunting {@code p} was beaten ({@code lessons}: what it carried). */
    public static void beaten(ServerPlayer p, Doppelganger d, int lessons) {
        if (!AscendKit.walks(p, Path.HUNTED)) return;
        Live l = LIVE.of(p);
        boolean clean = !l.struck.remove(d.getUUID());
        SpatialCore.get(p).ifPresent(c -> {
            c.stats().leaf().ascend().count("hunt_wins", 1);
            c.stats().markDirty();
        });
        AscendService.advance(p, "hunted_three", 1);
        if (lessons > 0) AscendService.advance(p, "hunted_lesson", 1);
        if (clean) AscendService.advance(p, "hunted_clean", 1);
        if (has(p, "pelt")) {
            p.heal(p.getMaxHealth());
            p.setAbsorptionAmount(Math.max(p.getAbsorptionAmount(), PELT_WARD));
            AscendKit.motes(p, RED, 12, 1.1f);
        }
        if (has(p, "mounted_head") && wins(p) <= MOUNTED_MAX) AscendKit.motes(p, RED, 20, 1.3f);
        // Better Copy: it gets up again, on your side this time.
        if (has(p, "better_copy")) {
            Doppelganger ally = LeafHunter.copy(p, d.position(), false, COPY_TICKS, COPY_POWER, Math.max(20, p.getMaxHealth()), new long[0]);
            if (ally != null && p.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, d.getX(), d.getY() + 1, d.getZ(), 24, 0.3, 0.8, 0.3, 0.05);
                level.playSound(null, d.blockPosition(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 0.9f, 0.8f);
            }
        }
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        float f = 1;
        if (victim instanceof ServerPlayer p && AscendKit.walks(p, Path.HUNTED)) {
            if (event.getSource().getEntity() instanceof Doppelganger d && LeafHunter.known(d.getUUID())) {
                LIVE.of(p).struck.add(d.getUUID());
                if (has(p, "know_thyself")) f *= (float) KNOW_TAKEN;
            }
            if (has(p, "mounted_head")) f *= (float) (1 - MOUNTED_TAKEN * Math.min(MOUNTED_MAX, wins(p)));
        }
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.HUNTED)) {
            if (victim instanceof Doppelganger d && LeafHunter.known(d.getUUID()) && has(p, "know_thyself")) f *= (float) KNOW_DEALT;
            if (has(p, "rivalry") && hunted(p)) f *= (float) RIVALRY;
            if (has(p, "mounted_head")) f *= (float) (1 + MOUNTED_DEALT * Math.min(MOUNTED_MAX, wins(p)));
        }
        if (f != 1) event.setAmount(event.getAmount() * f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.HUNTED) || !hunted(k) || dead instanceof Doppelganger) return;
        if (AscendKit.elite(dead)) AscendService.advance(k, "hunted_elites", 1);
        if (has(k, "fresh_kill")) k.heal((float) (k.getMaxHealth() * FRESH_KILL));
    }

    /** Gone to Ground: nothing takes a hidden walker as its target. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void target(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer p && hidden(p) && !AscendKit.boss(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        if (!AscendKit.walks(p, Path.HUNTED)) return;
        boolean lie = has(p, "lie_low"), ground = has(p, "gone_to_ground");
        if (!lie && !ground) return;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        boolean still = p.isCrouching() && p.position().distanceToSqr(l.at) < 0.01 && roofed(p);
        l.at = p.position();
        if (!still) {
            l.stillSince = Long.MAX_VALUE;
            l.hidden = false;
            return;
        }
        if (l.stillSince == Long.MAX_VALUE) l.stillSince = now;
        if (now - l.stillSince < HIDE_AFTER) return;
        boolean was = l.hidden;
        l.hidden = true;
        double past = ground ? 0 : LIE_LOW_PAST;
        for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(HIDE_RANGE))) {
            if (m.getTarget() != p || AscendKit.boss(m) || m.distanceTo(p) < past) continue;
            m.setTarget(null);
            m.getNavigation().stop();
        }
        // The hunt goes quiet round you: a soft breath of the Path's ink, once, as you settle.
        if (!was) AscendKit.motes(p, RED, 4, 0.6f);
    }

    private static boolean roofed(ServerPlayer p) {
        BlockPos head = BlockPos.containing(p.getX(), p.getEyeY(), p.getZ());
        return !p.level().canSeeSky(head);
    }
}
