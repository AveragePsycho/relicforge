package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A sleeper's day bed: a two-block mat of fibre and pale gill where a Bloomed lies through the day (empty at night).
 * {@link #AXIS} x or z; the {@code foot} is the lower-coordinate block, the {@code head} the one after it. Break either
 * half and the whole nest goes, quietly.
 */
public class NestBlock extends GrowthBlock {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
    private static final VoxelShape OUTLINE = Block.box(0, 0, 0, 16, 5, 16), FLOOR = Block.box(0, 0, 0, 16, 2, 16);

    public NestBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(TIER, 1)
                .setValue(AXIS, Direction.Axis.Z).setValue(PART, BedPart.FOOT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TIER, AXIS, PART);
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    /** From this half toward the other. */
    static Direction toPartner(BlockState state) {
        Direction plus = state.getValue(AXIS) == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        return state.getValue(PART) == BedPart.FOOT ? plus : plus.getOpposite();
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (dir == toPartner(state) && !(other.is(this) && other.getValue(PART) != state.getValue(PART)))
            return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return OUTLINE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return FLOOR;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        if (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90)
            return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        return state;
    }
}
