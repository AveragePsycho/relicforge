package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.LimbRig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The world as a creature's rigs feel it (core.facsimile.LimbRig): the ground under a spot, the first solid face along a
 * line, and whether a point is inside something. Shared by Facsimiles and by the Blight's rigs on any creature.
 */
public final class LevelGround implements LimbRig.Ground {
    private final Entity entity;

    public LevelGround(Entity entity) {
        this.entity = entity;
    }

    /** The top of whatever solid is under (x, z), looking from a block above {@code nearY} to three below. */
    @Override
    public double surface(double x, double z, double nearY) {
        BlockHitResult hit = entity.level().clip(new ClipContext(new Vec3(x, nearY + 1.1, z), new Vec3(x, nearY - 3, z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        // Starting inside something (beside a wall, under a low roof) finds nothing: not the inside of the block.
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? Double.NaN : hit.getLocation().y;
    }

    @Override
    public double[] cast(double x0, double y0, double z0, double x1, double y1, double z1) {
        BlockHitResult hit = entity.level().clip(new ClipContext(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS || hit.isInside()) return null;
        Vec3 at = hit.getLocation();
        Direction face = hit.getDirection();
        return new double[]{at.x, at.y, at.z, face.getStepX(), face.getStepY(), face.getStepZ()};
    }

    @Override
    public boolean inside(double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        BlockState state = entity.level().getBlockState(pos);
        if (state.isAir()) return false;
        double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
        for (AABB box : state.getCollisionShape(entity.level(), pos).toAabbs()) {
            if (box.contains(lx, ly, lz)) return true;
        }
        return false;
    }
}
