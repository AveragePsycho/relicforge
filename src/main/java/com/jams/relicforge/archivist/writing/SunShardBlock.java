package com.jams.relicforge.archivist.writing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Shard of the Sun (the finale's trophy, section 8): a splinter of the light that was never a sun. It lights like a
 * beacon, and set under a roof it opens a patch of day sky on the ceiling above it, a shaft of light falling to it
 * (drawn by {@code client.archivist.writing.SunShardRenderer}).
 */
public class SunShardBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 15, 12);

    public SunShardBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SunShardBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }
}
