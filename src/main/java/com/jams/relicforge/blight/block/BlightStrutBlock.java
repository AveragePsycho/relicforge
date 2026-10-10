package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A strut (rf205): a thin chitin post on any axis, collared at both ends, for the Works' frames and braces. */
public class BlightStrutBlock extends RotatedPillarBlock {
    private static final VoxelShape Y = Block.box(4.5, 0, 4.5, 11.5, 16, 11.5);
    private static final VoxelShape X = Block.box(0, 4.5, 4.5, 16, 11.5, 11.5);
    private static final VoxelShape Z = Block.box(4.5, 4.5, 0, 11.5, 11.5, 16);

    public BlightStrutBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
    }
}
