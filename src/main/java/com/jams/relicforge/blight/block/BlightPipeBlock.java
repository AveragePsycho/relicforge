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
    /** Its light gone out (rf224): a Hold floor whose Knot was cut. */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty DARK =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("dark");
    /** The pipe's cross-section: a face it joins must cover it. */
    private static final net.minecraft.world.phys.shapes.VoxelShape CENTRE = Block.box(4.5, 4.5, 4.5, 11.5, 11.5, 11.5);
    public BlightPipeBlock(Properties properties) {
        super(0.21875f, properties);
        BlockState s = stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(DARK, false);
        for (Direction d : Direction.values()) s = s.setValue(PROPERTY_BY_DIRECTION.get(d), false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN, BlightBlocks.ASPECT, DARK);
    }

    /** Whether a pipe joins the block {@code other} (at {@code at}) on its {@code toward} side. */
    public static boolean joins(BlockGetter level, BlockPos at, BlockState other, Direction toward) {
        if (other.getBlock() instanceof BlightPipeBlock || other.is(ModBlocks.BLIGHT_CONDUIT.get())) return true;
        // A strut end-on (rf215): the post holding it up, or a brace.
        if (other.getBlock() instanceof BlightStrutBlock) return other.getValue(BlightStrutBlock.AXIS) == toward.getAxis();
        if (!BuiltInRegistries.BLOCK.getKey(other.getBlock()).getPath().startsWith("blight_")) return false;
        // Any face that covers the pipe's middle (rf222): rotors, lenses, tether posts and thorns aren't full faces, and a
        // pipe running into one used to stop a block short of it with no flange.
        Direction face = toward.getOpposite();
        return other.isFaceSturdy(level, at, face) || !net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(
                other.getBlockSupportShape(level, at).getFaceShape(face), CENTRE, net.minecraft.world.phys.shapes.BooleanOp.ONLY_SECOND);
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
