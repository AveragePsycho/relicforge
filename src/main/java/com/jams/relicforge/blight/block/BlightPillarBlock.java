package com.jams.relicforge.blight.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A ribbed pillar (rf205): a pillar on any axis, the Hive's light up its middle groove. */
public class BlightPillarBlock extends RotatedPillarBlock {
    public BlightPillarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlightBlocks.ASPECT);
    }
}
