package com.jams.relicforge.blight.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** A membrane (rf205): a translucent pane of hex cells in chitin leading, glass-like, tinted the Hive's light. */
public class BlightMembraneBlock extends IronBarsBlock {
    public BlightMembraneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlightBlocks.ASPECT);
    }
}
