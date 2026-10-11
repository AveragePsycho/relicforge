package com.jams.relicforge.cast;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * Deliveries that move the caster: dash strikes carry you through everything in a line, blinks
 * put you where you're looking and detonate on arrival. Both stop short of walls and never leave
 * you inside a block, and both forgive fall damage.
 */
public final class Movement {
    private Movement() {}

    private static final double STEP = 0.25;
    /** The arrival burst is three quarters of the area radius: 3 blocks normally, 4.5 widened. */
    private static final double BLINK_BURST_SHARE = com.jams.relicforge.core.cast.DeliveryRules.BLINK_BURST_SHARE;

    /** Dash along the look direction (kept mostly level), hitting everything the body passes through. */
    public static Targeting.Hit dash(CastContext ctx) {
        LivingEntity p = ctx.caster();
        ServerLevel level = ctx.level();
        Vec3 look = ctx.look();
        Vec3 dir = new Vec3(look.x, Math.max(-0.35, Math.min(0.35, look.y)), look.z);
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();

        Vec3 from = p.position();
        AABB box = p.getBoundingBox();
        Vec3 to = from;
        for (double d = STEP; d <= ctx.profile().range(); d += STEP) {
            Vec3 candidate = from.add(dir.scale(d));
            if (!level.noCollision(p, box.move(candidate.subtract(from)))) break;
            to = candidate;
        }
        Vec3 travel = to.subtract(from);
        List<LivingEntity> hits = level.getEntitiesOfClass(LivingEntity.class, box.expandTowards(travel).inflate(0.6),
                e -> Targeting.isValidTarget(ctx, e));
        hits = hits.stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(from))).toList();

        land(p, to, dir.scale(0.35));
        Visuals.dash(ctx, from, to);
        return new Targeting.Hit(hits, to, 1.0, true);
    }

    /** Teleport to the aim point (or as near as the body fits) and burst on arrival. */
    public static Targeting.Hit blink(CastContext ctx) {
        LivingEntity p = ctx.caster();
        ServerLevel level = ctx.level();
        Vec3 eye = p.getEyePosition();
        Vec3 look = ctx.look();
        Vec3 aim = Targeting.blockEnd(ctx, eye, look, ctx.profile().range());
        Vec3 from = p.position();

        Vec3 dest = null;
        // Walk back from the aim point until the body fits, trying a few heights at each step.
        outer:
        for (double back = 0.6; back < ctx.profile().range(); back += 0.5) {
            Vec3 base = aim.subtract(look.scale(back));
            for (double dy : new double[]{-0.9, -0.4, 0, 0.5, 1.0, -1.4}) {
                Vec3 feet = base.add(0, dy, 0);
                if (level.noCollision(p, p.getBoundingBox().move(feet.subtract(from)))) {
                    dest = feet;
                    break outer;
                }
            }
        }
        if (dest == null) dest = from;

        double radius = ctx.profile().radius() * BLINK_BURST_SHARE;
        com.jams.relicforge.effect.RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.4f);
        land(p, dest, Vec3.ZERO);
        Visuals.blink(ctx, from, dest, radius);
        // rf257: a long blink (a delivery with the "rift" look) leaves a tear in the air all the way along.
        if (Targeting.settings(ctx.genome().delivery()).look().equals("rift")) Visuals.look(ctx, "rift", from, dest, 0, 0);
        return new Targeting.Hit(Targeting.inArea(ctx, dest, radius), dest, 1.0, true);
    }

    private static void land(LivingEntity p, Vec3 at, Vec3 carry) {
        place(p, (ServerLevel) p.level(), at, p.getYRot(), p.getXRot());
        p.setDeltaMovement(carry);
        p.hurtMarked = true;
    }

    /** Moves a caster within its level: players through their connection, mobs directly. Forgives the fall. */
    public static void place(LivingEntity e, ServerLevel level, Vec3 at, float yRot, float xRot) {
        if (e instanceof ServerPlayer p) p.teleportTo(level, at.x, at.y, at.z, yRot, xRot);
        else {
            e.teleportTo(at.x, at.y, at.z);
            e.setYRot(yRot);
            e.setXRot(xRot);
        }
        e.fallDistance = 0;
    }
}
