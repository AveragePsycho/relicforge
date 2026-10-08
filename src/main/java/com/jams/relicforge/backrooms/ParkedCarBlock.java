package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One block of a car left in a parkade bay (rf150, life size since rf161): three blocks wide, five long, the
 * cabin a second block over the middle three rows. {@link #FACING} the way its front points; {@link #PART}
 * {@link Tile#carPart}; {@link #COLOUR} one of four faded paints.
 */
public class ParkedCarBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 29);
    public static final IntegerProperty COLOUR = IntegerProperty.create("colour", 0, 3);
    private static final VoxelShape CABIN = Block.box(0, 0, 0, 16, 11, 16);

    public ParkedCarBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0).setValue(COLOUR, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, COLOUR);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PART) >= Tile.CAR_WIDTH * Tile.CAR_LENGTH ? CABIN : super.getShape(state, level, pos, context);
    }
}
