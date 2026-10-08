package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Furniture left on an empty office floor: a desk, a chair, a CRT monitor (rarely still on, glowing
 * faintly). {@link #FACING} is the way its front faces. All of it can stand in water ({@link #WATERLOGGED}),
 * as it does in the flooded room.
 */
public class OfficeFurnitureBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public enum Kind { DESK, CHAIR, MONITOR }

    /** A monitor still on: its screen glows. */
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    private final Kind kind;

    public OfficeFurnitureBlock(Kind kind, Properties properties) {
        super(kind == Kind.MONITOR ? properties.lightLevel(s -> s.getValue(LIT) ? 4 : 0) : properties);
        this.kind = kind;
        BlockState s = stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(WATERLOGGED, false);
        if (kind == Kind.MONITOR) s = s.setValue(LIT, false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, WATERLOGGED);
    }

    private static final VoxelShape DESK = Shapes.or(Block.box(0, 13, 0, 16, 15, 16), Block.box(1, 0, 1, 15, 13, 15));
    private static final VoxelShape CHAIR = Block.box(3, 0, 3, 13, 15, 13);
    private static final VoxelShape MONITOR = Block.box(3, 0, 3, 13, 9, 13);

    @Override
    @SuppressWarnings("deprecation")
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (kind) {
            case DESK -> DESK;
            case CHAIR -> CHAIR;
            case MONITOR -> MONITOR;
        };
    }
}
