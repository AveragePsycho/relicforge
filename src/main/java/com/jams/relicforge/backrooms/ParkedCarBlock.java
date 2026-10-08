package com.jams.relicforge.backrooms;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * One block of a car left in a parkade bay (rf149): two blocks wide, four long, its roof standing a little
 * above the block. {@link #FACING} the way its front points; {@link #PART} {@code w + 2 * l}, {@code w} 0 its
 * left side seen from behind, {@code l} 0 its front row; {@link #COLOUR} one of four faded paints.
 */
public class ParkedCarBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 7);
    public static final IntegerProperty COLOUR = IntegerProperty.create("colour", 0, 3);

    public ParkedCarBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0).setValue(COLOUR, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, COLOUR);
    }
}
