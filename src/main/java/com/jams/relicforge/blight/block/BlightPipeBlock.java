package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A conduit pipe (rf205): a real pipe that joins its neighbours on all six sides, as the veins do: other pipes, the
 * Crucible's floor conduits, and the solid face of any of the Blight's blocks (where it ends in a flange). The Hive's
 * light pulses along it (an animated texture on the shared clock).
 */
public class BlightPipeBlock extends PipeBlock {
    public BlightPipeBlock(Properties properties) {
        super(0.21875f, properties);
        BlockState s = stateDefinition.any().setValue(BlightBlocks.ASPECT, 0);
        for (Direction d : Direction.values()) s = s.setValue(PROPERTY_BY_DIRECTION.get(d), false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN, BlightBlocks.ASPECT);
    }

    /** Whether a pipe joins the block {@code other} (at {@code at}) on its {@code toward} side. */
    public static boolean joins(BlockGetter level, BlockPos at, BlockState other, Direction toward) {
        if (other.getBlock() instanceof BlightPipeBlock || other.is(ModBlocks.BLIGHT_CONDUIT.get())) return true;
        // A strut end-on (rf215): the post holding it up, or a brace.
        if (other.getBlock() instanceof BlightStrutBlock) return other.getValue(BlightStrutBlock.AXIS) == toward.getAxis();
        if (!BuiltInRegistries.BLOCK.getKey(other.getBlock()).getPath().startsWith("blight_")) return false;
        return other.isFaceSturdy(level, at, toward.getOpposite());
    }

    /** Every side's join, for a pipe at {@code pos}. */
    public BlockState joined(BlockGetter level, BlockPos pos, BlockState state) {
        for (Direction d : Direction.values()) {
            BlockPos at = pos.relative(d);
            state = state.setValue(PROPERTY_BY_DIRECTION.get(d), joins(level, at, level.getBlockState(at), d));
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(dir), joins(level, otherPos, other, dir));
    }
}
