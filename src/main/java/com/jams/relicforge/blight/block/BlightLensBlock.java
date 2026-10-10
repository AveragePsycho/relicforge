package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A lens (rf205): a crystal of the Hive's light in a chitin cradle; what the Masts and Wards focus their beams through. */
public class BlightLensBlock extends BlightLitBlock {
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 15.5, 14);

    public BlightLensBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
