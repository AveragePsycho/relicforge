package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A cubicle partition: a fabric panel a block and a half high on an aluminium rail, four pixels thick,
 * joining its neighbours the way glass panes do. The layout sets its joins as it generates (no item, so
 * nothing ever places one by hand).
 */
public class CubiclePartitionBlock extends CrossCollisionBlock {
    public CubiclePartitionBlock(Properties properties) {
        super(2.0f, 2.0f, 24.0f, 24.0f, 24.0f, properties);
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false)
                .setValue(WEST, false).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, WATERLOGGED);
    }
}
