package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A strut (rf205; rf212 joins up): a thin chitin post on any axis for the Works' frames and braces. Each end
 * ({@link #LO}, {@link #HI}, the low and high ends along its axis) runs straight on into the next strut, ends in a
 * collar in the air, or meets a block (a gantry, a lens, a wall, the ground) with a flange plate, so a run of struts
 * reads as one post standing on what it holds up. A pipe at an end joins it (rf215): the pipe reaches an arm to it.
 * rf276: an upright strut under a gantry hung at the top of its block (or over one laid at the bottom) {@link End#REACH}es
 * on through that block's open part to meet the grate, so the post holds the catwalk up instead of stopping short.
 */
public class BlightStrutBlock extends RotatedPillarBlock {
    public enum End implements StringRepresentable {
        JOIN, CAP, FOOT, REACH;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<End> LO = EnumProperty.create("lo", End.class);
    public static final EnumProperty<End> HI = EnumProperty.create("hi", End.class);

    private static final VoxelShape Y = Block.box(4.5, 0, 4.5, 11.5, 16, 11.5);
    private static final VoxelShape X = Block.box(0, 4.5, 4.5, 16, 11.5, 11.5);
    private static final VoxelShape Z = Block.box(4.5, 4.5, 0, 11.5, 11.5, 16);

    public BlightStrutBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Y).setValue(LO, End.CAP).setValue(HI, End.CAP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, LO, HI);
    }

    /** The low and high ends' directions for an axis (as the blockstate turns the model: y up, x east, z north). */
    public static Direction lo(Direction.Axis a) {
        return switch (a) {
            case X -> Direction.WEST;
            case Y -> Direction.DOWN;
            case Z -> Direction.SOUTH;
        };
    }

    /** What a strut along {@code axis} at {@code pos} does at its end toward {@code d}. */
    static End end(BlockGetter level, BlockPos pos, Direction.Axis axis, Direction d) {
        BlockPos at = pos.relative(d);
        BlockState o = level.getBlockState(at);
        if (o.getBlock() instanceof BlightStrutBlock && o.getValue(AXIS) == axis) return End.JOIN;
        // A pipe it holds up (rf215): the pipe puts an arm down to meet it, so the post runs on into the arm.
        if (o.getBlock() instanceof BlightPipeBlock) return End.JOIN;
        if (axis == Direction.Axis.Y && o.getBlock() instanceof BlightGantryBlock
                && o.getValue(BlightGantryBlock.HALF) == (d == Direction.UP ? Half.TOP : Half.BOTTOM)) return End.REACH;
        if (o.isAir() || o.canBeReplaced() || o.getCollisionShape(level, at).isEmpty()) return End.CAP;
        return End.FOOT;
    }

    public BlockState joined(BlockGetter level, BlockPos pos, BlockState s) {
        Direction.Axis a = s.getValue(AXIS);
        Direction lo = lo(a);
        return s.setValue(LO, end(level, pos, a, lo)).setValue(HI, end(level, pos, a, lo.getOpposite()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState s = super.getStateForPlacement(context);
        return s == null ? null : joined(context.getLevel(), context.getClickedPos(), s);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (dir.getAxis() != state.getValue(AXIS)) return state;
        End e = end(level, pos, state.getValue(AXIS), dir);
        return state.setValue(dir == lo(state.getValue(AXIS)) ? LO : HI, e);
    }

    @Override
    public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        BlockState s = super.rotate(state, rotation);
        return s.getValue(AXIS) == state.getValue(AXIS) ? s : s.setValue(LO, state.getValue(HI)).setValue(HI, state.getValue(LO));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape post = switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
        if (state.getValue(AXIS) == Direction.Axis.Y) {
            if (state.getValue(LO) == End.FOOT) post = Shapes.or(post, Block.box(3, 0, 3, 13, 1, 13));
            if (state.getValue(HI) == End.FOOT) post = Shapes.or(post, Block.box(3, 15, 3, 13, 16, 13));
        }
        return post;
    }
}
