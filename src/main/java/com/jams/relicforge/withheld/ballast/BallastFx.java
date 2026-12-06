package com.jams.relicforge.withheld.ballast;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.BallastRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Ballast suite's payloads and deliveries in the world (Withheld Index S5): sink (Heavy a while: it drops, can't
 * jump, fliers come down), buoy (Light: it floats up and drifts), the bends (every block it moves hurts), overburden
 * (more for every solid block over it), the air bubble that carries what it hits up, the depth charge's burst.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BallastFx {
    private BallastFx() {}

    /** Creatures made Heavy, until when (game time). */
    private static final Map<UUID, Long> HEAVY = new ConcurrentHashMap<>();
    /** Creatures with the bends: what hurts them, where they were last, how far they've gone since the last bite. */
    private static final Map<UUID, Bends> BENDS = new ConcurrentHashMap<>();

    static final class Bends {
        final CastContext ctx;
        final double share;
        final long until;
        Vec3 last;
        double moved;

        Bends(CastContext ctx, double share, long until, Vec3 last) {
            this.ctx = ctx;
            this.share = share;
            this.until = until;
            this.last = last;
        }
    }

    static boolean foe(LivingEntity caster, LivingEntity e) {
        return e != caster && e.isAlive() && !e.isSpectator() && !Allies.takesAlong(caster, e)
                && (!(e instanceof Player) || Allies.pvp(caster, e));
    }

    // --- sink and buoy -----------------------------------------------------------------------------------------

    /** Heavy for {@code ticks}: it drops like a stone, can't jump, and a flier comes down. */
    public static void heavy(LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level)) return;
        HEAVY.merge(target.getUUID(), level.getGameTime() + ticks, Math::max);
        SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(target.getX(), target.getY() + target.getBbHeight(), target.getZ()), 0.45f, 3); // was BUBBLE_COLUMN_UP
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4f, 0.5f);
    }

    public static boolean isHeavy(LivingEntity e) {
        Long until = HEAVY.get(e.getUUID());
        return until != null && until >= e.level().getGameTime();
    }

    /** Light: it floats up about {@code height} blocks and drifts down slowly after. */
    public static void buoy(LivingEntity target, double height) {
        if (!(target.level() instanceof ServerLevel level) || EffectPrimitives.boss(target)) return;
        HEAVY.remove(target.getUUID());
        int rise = (int) Math.round(height * 7);
        target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, rise, 2, false, false));
        target.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, rise + 60, 0, false, false));
        SceneFx.play(level, SceneVerb.BURST, SceneLook.BRINE, new Vec3(target.getX(), target.getY() + 0.5, target.getZ()), 0.6f, 5); // was BUBBLE_POP
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 1f, 1.2f);
    }

    // --- the bends, overburden ---------------------------------------------------------------------------------

    public static void bends(CastContext ctx, LivingEntity target, int ticks, double share) {
        BENDS.put(target.getUUID(), new Bends(ctx, share, target.level().getGameTime() + ticks, target.position()));
    }

    /** More for every solid block over it (up to ten). */
    public static void overburden(CastContext ctx, LivingEntity target, double share) {
        if (!(target.level() instanceof ServerLevel level)) return;
        int above = 0;
        BlockPos.MutableBlockPos q = target.blockPosition().above((int) Math.ceil(target.getBbHeight())).mutable();
        for (int i = 0; i < 16 && above < 10; i++, q.move(0, 1, 0))
            if (level.getBlockState(q).isSolidRender(level, q)) above++;
        double s = BallastRules.overburden(share, above);
        if (s <= 0) return;
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", s), target, target.position());
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.BRINE, new Vec3(target.getX(), target.getY() + target.getBbHeight(), target.getZ()), 0.6f, Math.max(1, Math.min(15, (6 + above * 2) / 3))); // was ASH
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        if (!HEAVY.isEmpty()) {
            Long until = HEAVY.get(e.getUUID());
            if (until != null) {
                if (until < level.getGameTime() || !e.isAlive()) HEAVY.remove(e.getUUID());
                else if (!e.onGround() && !EffectPrimitives.boss(e)) {
                    Vec3 v = e.getDeltaMovement();
                    boolean flier = e.isNoGravity() || e instanceof net.minecraft.world.entity.FlyingMob || e instanceof net.minecraft.world.entity.animal.FlyingAnimal;
                    e.setDeltaMovement(v.x * 0.8, Math.min(v.y, 0) - (flier ? 0.2 : 0.08), v.z * 0.8);
                    e.hurtMarked = true;
                    if (flier && e.tickCount % 10 == 0)
                        SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(e.getX(), e.getY() + e.getBbHeight(), e.getZ()), 0.3f, 1); // was BUBBLE
                }
            }
        }
        if (!BENDS.isEmpty()) {
            Bends b = BENDS.get(e.getUUID());
            if (b != null) {
                if (b.until < level.getGameTime() || !e.isAlive()) {
                    BENDS.remove(e.getUUID());
                    return;
                }
                b.moved += e.position().distanceTo(b.last);
                b.last = e.position();
                if (e.tickCount % 10 == 0 && b.moved > 0.3) {
                    double s = BallastRules.bends(b.share, b.moved) / 2;
                    b.moved = 0;
                    EffectPrimitives.apply(b.ctx, EffectSpec.of("damage", "share", s), e, e.position());
                    SceneFx.play(level, SceneVerb.BURST, SceneLook.BRINE, new Vec3(e.getX(), e.getY() + 1, e.getZ()), 0.45f, 2); // was BUBBLE_POP
                }
            }
        }
    }

    /** A Heavy creature's jumps go nowhere. */
    @SubscribeEvent
    public static void onJump(net.minecraftforge.event.entity.living.LivingEvent.LivingJumpEvent event) {
        LivingEntity e = event.getEntity();
        if (HEAVY.isEmpty() || !isHeavy(e)) return;
        Vec3 v = e.getDeltaMovement();
        e.setDeltaMovement(v.x, Math.min(v.y, 0.1), v.z);
    }

    // --- the deliveries ----------------------------------------------------------------------------------------

    /** air_bubble: what it hits is carried up in a bubble, which pops at height. */
    public static void bubble(CastContext ctx, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || target == ctx.caster() || EffectPrimitives.boss(target)) return;
        target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 40, 1, false, false));
        for (int i = 0; i < 40; i += 4) {
            int t = i;
            RelicScheduler.later(i, () -> {
                if (!target.isAlive()) return;
                SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ()), (float) Math.max(0.2, target.getBbWidth() * 0.6 * 1.5), 3); // was BUBBLE
                if (t == 36) {
                    SceneFx.play(level, SceneVerb.BURST, SceneLook.BRINE, new Vec3(target.getX(), target.getY() + 1, target.getZ()), 0.9f, 10); // was BUBBLE_POP
                    RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS, 1.4f, 0.8f);
                }
            });
        }
    }

    /** depth_charge: a moment after it goes in, the ground over it bursts up, throwing what stands there. */
    public static void depthCharge(CastContext ctx, Vec3 at, double radius) {
        if (!(ctx.caster().level() instanceof ServerLevel level)) return;
        SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, at, (float) Math.max(0.2, radius * 0.3 * 1.5), 7); // was BUBBLE_COLUMN_UP
        RelicScheduler.later(14, () -> {
            SceneFx.play(level, SceneVerb.SHATTER, SceneLook.BRINE, new Vec3(at.x, at.y + 0.5, at.z), (float) Math.max(0.2, radius * 0.6), 8); // was EXPLOSION
            SceneFx.play(level, SceneVerb.BURST, SceneLook.BRINE, new Vec3(at.x, at.y + 1, at.z), (float) Math.max(0.2, radius * 0.4 * 1.5), 13); // was BUBBLE_POP
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.8f, 0.5f);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius, 2, radius), e -> foe(ctx.caster(), e))) {
                if (EffectPrimitives.boss(e)) continue;
                e.setDeltaMovement(e.getDeltaMovement().add(0, 0.9, 0));
                e.hurtMarked = true;
            }
        });
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        HEAVY.clear();
        BENDS.clear();
    }
}
