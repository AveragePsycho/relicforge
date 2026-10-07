package com.jams.relicforge.effect;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.effect.EffectProfile;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The motifs that need more than a number: delayed, chained and shattering effects. (Lingering: see LingeringZone.) */
public final class MotifEffects {
    private MotifEffects() {}

    /** delayed_detonation: the target is fused and bursts a couple of seconds later. */
    public static void fuse(CastContext ctx, LivingEntity target) {
        long seed = ctx.genome().seed();
        Afflictions a = Afflictions.get(target).orElse(null);
        if (a == null || !a.pendingFuses.add(seed)) return;
        Visuals.charge(ctx, target.getBoundingBox().getCenter(), 0.3f);
        RelicScheduler.later(EffectProfile.DETONATION_DELAY_TICKS, () -> {
            a.pendingFuses.remove(seed);
            if (!target.isAlive() || target.level() != ctx.level()) return;
            Vec3 at = target.getBoundingBox().getCenter();
            RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.6f);
            Visuals.rupture(ctx, at, 2.5);
            AfflictionService.burst(ctx, at, 2.5, ctx.profile().damage() * 0.6 * Math.max(0.5, ctx.intensity()), null);
        });
    }

    /** chain_reaction: a creature killed by this relic bursts, passing half its stacks to neighbours. */
    public static void chainReaction(CastContext ctx, LivingEntity dead, int stacksBefore) {
        if (ctx.depth() >= CastContext.MAX_CHAIN_DEPTH) return;
        Vec3 at = dead.getBoundingBox().getCenter();
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 1f, 1.2f);
        Visuals.burst(ctx, at, 20);
        CastContext hop = ctx.deeper(0.5);
        List<LivingEntity> near = ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3.5),
                e -> e != dead && Targeting.isValidTarget(ctx, e));
        for (LivingEntity e : near) {
            Visuals.line(ctx, at, e.getBoundingBox().getCenter(), 1);
            PayloadApplier.applyTo(hop, e);
            if (stacksBefore > 1) AfflictionService.addStacks(hop, e, stacksBefore / 2);
        }
    }

    /**
     * on_shatter_trigger: a construct breaking releases a freezing blast that deals flat damage and
     * adds a stack (Arctic Feedback Loop). Prisoners take double.
     */
    public static void shatter(CastContext ctx, Vec3 at, double radius, LivingEntity except) {
        RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
        Visuals.shatter(ctx, at, radius);
        double base = Math.max(25, ctx.profile().damage() * 0.3);
        double r2 = radius * radius;
        for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                e -> e != except && Targeting.isValidTarget(ctx, e) && e.getBoundingBox().getCenter().distanceToSqr(at) <= r2)) {
            double amount = AfflictionService.imprisoned(e) ? base * 2 : base;
            AfflictionService.damage(ctx, e, amount);
            AfflictionService.addStacks(ctx, e, 1);
        }
    }
}
