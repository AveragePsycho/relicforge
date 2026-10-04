package com.jams.relicforge.effect;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A patch of ground that keeps applying a relic for a while: the downpour a rain zone leaves
 * (StainSlayer's "Splash Zone"), the puddle a flask leaves, or the lingering_residue motif.
 * Once a second, everything standing in it takes the relic's payloads at reduced strength,
 * so stacks, damage over time, drains and control effects keep building while they stay.
 */
public final class LingeringZone {
    private LingeringZone() {}

    private static final double HEIGHT = 2.5;

    /**
     * @param intensity share of a full hit applied each second
     * @param rain      draw falling rain (rain zones) rather than a bubbling puddle
     */
    public static void start(CastContext ctx, Vec3 center, double radius, int ticks, double intensity, boolean rain) {
        int seconds = Math.max(1, ticks / 20);
        CastContext pulse = ctx.pulse(ctx.intensity() * intensity, 20);
        Visuals.zone(ctx.level(), ctx.genome(), center, radius, rain);
        RelicScheduler.repeat(20, seconds, 20, i -> {
            if (ctx.caster().isRemoved()) return; // caster logged out or respawned
            Visuals.zone(ctx.level(), ctx.genome(), center, radius, rain);
            double r2 = radius * radius;
            double dealt = 0;
            for (LivingEntity e : ctx.level().getEntitiesOfClass(LivingEntity.class,
                    new AABB(center, center).inflate(radius, HEIGHT, radius),
                    e -> Targeting.isValidTarget(pulse, e) && horizontalDistSqr(e.position(), center) <= r2)) {
                dealt += PayloadApplier.applyTo(pulse, e);
            }
            EffectRunner.heal(pulse, dealt);
        });
    }

    private static double horizontalDistSqr(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }
}
