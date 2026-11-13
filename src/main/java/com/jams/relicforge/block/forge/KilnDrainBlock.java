package com.jams.relicforge.block.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Workshop review (2026-11-13): the Kiln Drain, which takes the look of the wall stone round it ({@link KilnWall}). */
public class KilnDrainBlock extends KilnPartBlock {
    public KilnDrainBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, Role.DRAIN);
        registerDefaultState(defaultBlockState().setValue(KilnWall.WALL, KilnWall.SEARED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(KilnWall.WALL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(KilnWall.WALL, KilnWall.around(context.getLevel(), context.getClickedPos()));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return state.setValue(KilnWall.WALL, KilnWall.around(level, pos));
    }
}
