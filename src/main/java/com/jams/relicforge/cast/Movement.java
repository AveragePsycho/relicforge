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

        // rf282: a ram raid (a dash with the "ram" look) throws what it hits aside and skids on past.
        boolean ram = Targeting.settings(ctx.genome().delivery()).look().equals("ram");
        if (ram) {
            for (LivingEntity e : hits) {
                Vec3 side = new Vec3(-dir.z, 0, dir.x);
                if (side.dot(e.position().subtract(from)) < 0) side = side.scale(-1);
                e.push(side.x * 0.7 + dir.x * 0.3, 0.3, side.z * 0.7 + dir.z * 0.3);
                e.hurtMarked = true;
            }
        }
        // Abyss step 6: Swallow (a dash with the "maw" look) carries what it catches along, to just ahead of where you stop.
        boolean maw = Targeting.settings(ctx.genome().delivery()).look().equals("maw");
        if (maw) {
            Vec3 mouth = to.add(dir.scale(1.2));
            for (LivingEntity e : hits) {
                if (EffectPrimitives.boss(e)) continue;
                Vec3 pull = mouth.subtract(e.position());
                e.setDeltaMovement(pull.scale(0.35).add(0, 0.1, 0));
                e.hurtMarked = true;
            }
        }
        // The Bloom: the Bulwark's Charge throws what it hits aside and bursts weak blocks in a Bloom city.
        boolean shell = Targeting.settings(ctx.genome().delivery()).look().equals("shell");
        if (shell) com.jams.relicforge.bloom.relic.BloomRelicFx.shell(ctx, from, to, dir, hits);
        land(p, to, dir.scale(ram || shell ? 0.7 : 0.35));
        Visuals.dash(ctx, from, to);
        if (ram) Visuals.look(ctx, "ram", from, to, 0, 0);
        if (maw) Visuals.look(ctx, "maw", from, to, 0, 0);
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
        // rf279: a blink with "through" in its settings steps through a wall in its way to the open space beyond.
        int through = (int) Math.round(Targeting.settings(ctx.genome().delivery()).num("through", ctx.genome().rarity().ordinal(), 0));
        if (through > 0 && eye.distanceTo(aim) < ctx.profile().range() - 0.05) dest = beyondWall(p, level, look, aim, through);
        // Walk back from the aim point until the body fits, trying a few heights at each step.
        outer:
        for (double back = 0.6; dest == null && back < ctx.profile().range(); back += 0.5) {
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
        // P7b: Noclip (the "seam" look) peels the wall open with its own buzz rather than an enderman's.
        boolean seam = Targeting.settings(ctx.genome().delivery()).look().equals("seam");
        if (!seam) com.jams.relicforge.effect.RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.4f);
        land(p, dest, Vec3.ZERO);
        Visuals.blink(ctx, from, dest, radius);
        // rf257: a long blink (a delivery with the "rift" look) leaves a tear in the air all the way along.
        if (Targeting.settings(ctx.genome().delivery()).look().equals("rift")) Visuals.look(ctx, "rift", from, dest, 0, 0);
        // rf289: Room Service (the "door" look): a door of light to go out by, another to come in by, a bell rung.
        if (Targeting.settings(ctx.genome().delivery()).look().equals("door")) Visuals.look(ctx, "door", from, dest, 0, 0);
        if (seam) Visuals.look(ctx, "seam", from, dest, 0, 0);
        return new Targeting.Hit(Targeting.inArea(ctx, dest, radius), dest, 1.0, true);
    }

    /**
     * rf279: where a blink comes out after stepping straight through the wall its aim struck at {@code aim}: walking level
     * from the caster's feet along the look, into the wall and through at most {@code through} solid blocks, the first
     * spot the body fits. Null (an ordinary blink) when the wall isn't at the caster's height, is thicker, or the way
     * crosses an unbreakable block (bedrock, a barrier), an unloaded chunk or the world border.
     */
    @javax.annotation.Nullable
    static Vec3 beyondWall(LivingEntity p, ServerLevel level, Vec3 look, Vec3 aim, int through) {
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 0.25) return null; // looking at the floor or the sky: no wall to step through
        dir = dir.normalize();
        Vec3 from = p.position();
        AABB box = p.getBoundingBox();
        double reach = new Vec3(aim.x - from.x, 0, aim.z - from.z).length();
        java.util.Set<net.minecraft.core.BlockPos> solid = new java.util.HashSet<>();
        boolean inside = false;
        for (double d = Math.max(0, reach - 0.75); d <= reach + through + 1.5; d += STEP) {
            Vec3 at = from.add(dir.scale(d));
            if (level.noCollision(p, box.move(at.subtract(from)))) {
                if (!inside) continue;
                net.minecraft.core.BlockPos out = net.minecraft.core.BlockPos.containing(at);
                return level.hasChunkAt(out) && level.getWorldBorder().isWithinBounds(out) ? at : null;
            }
            inside = true;
            // Every block the body would pass through: loaded, inside the border, breakable, and few enough.
            for (int dy = 0; dy < Math.ceil(p.getBbHeight()); dy++) {
                net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(at.x, at.y + dy + 0.01, at.z);
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
                if (state.getDestroySpeed(level, pos) < 0) return null;
                // Thickness counts columns of wall crossed, whatever their height.
                if (!state.getCollisionShape(level, pos).isEmpty()) solid.add(new net.minecraft.core.BlockPos(pos.getX(), 0, pos.getZ()));
            }
            if (solid.size() > through) return null;
        }
        return null;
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
