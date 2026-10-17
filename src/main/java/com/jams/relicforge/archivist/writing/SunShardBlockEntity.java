package com.jams.relicforge.archivist.writing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Holds nothing: it is there so the Shard of the Sun's patch of sky can be drawn, up to {@link #REACH} blocks overhead. */
public class SunShardBlockEntity extends BlockEntity {
    /** How far up the shard looks for a ceiling to open. */
    public static final int REACH = 24;

    public SunShardBlockEntity(BlockPos pos, BlockState state) {
        super(WritingRegistry.SUN_SHARD_BE.get(), pos, state);
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockPos p = getBlockPos();
        return new AABB(p.getX() - 3, p.getY(), p.getZ() - 3, p.getX() + 4, p.getY() + REACH + 1, p.getZ() + 4); // the turning disc's corners reach ~2.7 out
    }
}
