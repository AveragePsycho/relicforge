package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A whole block with a front (rf156): a school locker, a chalkboard set in a classroom wall. {@link #FACING}
 * is the way the front looks; {@link BackroomsVariantBlock#VARIANT} the layout's look number (a locker's
 * paint, whether the board is written on).
 */
public class BackroomsFacingBlock extends HorizontalDirectionalBlock {
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty VARIANT = BackroomsVariantBlock.VARIANT;

    public BackroomsFacingBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, VARIANT);
    }
}
