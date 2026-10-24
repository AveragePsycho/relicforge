package com.jams.relicforge.rite;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What a cornerstone press is aimed at (Hexcraft, Fateweaver, Clay Art, Cultivation): the first creature the caster's
 * relic could strike along their look, short of walls, or the block they look at.
 */
public final class Aim {
    private Aim() {}

    /** The nearest valid target within {@code reach} along the caster's look, stopping at the first wall; or null. */
    @Nullable
    public static LivingEntity creature(CastContext ctx, double reach) {
        Vec3 eye = ctx.eye();
        Vec3 end = eye.add(ctx.look().scale(reach));
        BlockHitResult wall = ctx.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        List<LivingEntity> ray = Targeting.alongRay(ctx, eye, end, 0.3);
        for (LivingEntity e : ray) if (e != ctx.caster() && e.isAlive()) return e;
        return null;
    }

    /** The block the caster looks at within {@code reach} (fluids count), or null. */
    @Nullable
    public static BlockHitResult block(CastContext ctx, double reach, boolean fluids) {
        Vec3 eye = ctx.eye();
        Vec3 end = eye.add(ctx.look().scale(reach));
        BlockHitResult hit = ctx.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                fluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, ctx.caster()));
        return hit.getType() == HitResult.Type.MISS ? null : hit;
    }

    /** Where the caster's look meets a block or ends, within {@code reach}. */
    public static Vec3 point(CastContext ctx, double reach) {
        BlockHitResult hit = block(ctx, reach, false);
        return hit == null ? ctx.eye().add(ctx.look().scale(reach)) : hit.getLocation();
    }

    /** The block position the look meets, or null. */
    @Nullable
    public static BlockPos pos(CastContext ctx, double reach) {
        BlockHitResult hit = block(ctx, reach, false);
        return hit == null ? null : hit.getBlockPos();
    }

    /** A point just in front of the caster's hand, for what comes out of it. */
    public static Vec3 hand(LivingEntity caster) {
        Vec3 look = caster.getLookAngle();
        return caster.getEyePosition().add(look.scale(0.6)).add(0, -0.35, 0);
    }
}
