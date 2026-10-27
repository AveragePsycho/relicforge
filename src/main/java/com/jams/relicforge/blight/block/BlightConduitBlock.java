package com.jams.relicforge.blight.block;

import com.jams.relicforge.blight.Crucibles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A conduit (part 3): a lit channel run across a Crucible's floor from the wall to its Hegemon. While it's lit, the
 * part it feeds regrows broken plates and cage bars. Break any of it (it's as tough as a Knot) and the whole run goes
 * dark ({@link Crucibles#conduitCut}).
 * <p>
 * rf590: a run reads as one channel. Its light runs only where the run goes, to each side a neighbour carries it on
 * ({@link Side#FLAT}: another conduit, a Knot or pipe, the Blight's own wall; or the next conduit a block down beyond
 * a step), cutting straight across a corner where the run turns, so a diagonal run is one diagonal line of light and
 * not a flight of crosses. Where the next conduit along is a block up beyond a step, it folds up that side
 * ({@link Side#RISE}): a riser flush with the next one's top. Each conduit works its sides out as its neighbours come
 * and go; one never worked out (laid by a chunk generator) keeps the old cross ({@link #SHAPED} false).
 */
public class BlightConduitBlock extends Block {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    /** Whether its sides have been worked out (rf590). */
    public static final BooleanProperty SHAPED = BooleanProperty.create("shaped");

    /**
     * Where its run goes on a side: nowhere, on level (or down a step), up a step, or into a pipe (rf590b: through a
     * socket on that side the pipe's end is sunk in).
     */
    public enum Side implements StringRepresentable {
        NONE, FLAT, RISE, PIPE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Side> NORTH = EnumProperty.create("north", Side.class);
    public static final EnumProperty<Side> EAST = EnumProperty.create("east", Side.class);
    public static final EnumProperty<Side> SOUTH = EnumProperty.create("south", Side.class);
    public static final EnumProperty<Side> WEST = EnumProperty.create("west", Side.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);
    /** Its shape with each set of risers (north 1, east 2, south 4, west 8). */
    private static final VoxelShape[] SHAPES = new VoxelShape[16];

    static {
        VoxelShape[] risers = {Block.box(0, 6, 0, 16, 16, 6), Block.box(10, 6, 0, 16, 16, 16), Block.box(0, 6, 10, 16, 16, 16),
                Block.box(0, 6, 0, 6, 16, 16)};
        for (int m = 0; m < 16; m++) {
            VoxelShape s = SHAPE;
            for (int k = 0; k < 4; k++) if ((m & (1 << k)) != 0) s = Shapes.or(s, risers[k]);
            SHAPES[m] = s;
        }
    }

    public BlightConduitBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(LIT, true).setValue(SHAPED, false)
                .setValue(NORTH, Side.NONE).setValue(EAST, Side.NONE).setValue(SOUTH, Side.NONE).setValue(WEST, Side.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT, LIT, SHAPED, NORTH, EAST, SOUTH, WEST);
    }

    /** The property for {@code d}'s side (null for up and down). */
    public static EnumProperty<Side> side(Direction d) {
        return switch (d) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> null;
        };
    }

    private static int risers(BlockState s) {
        return (s.getValue(NORTH) == Side.RISE ? 1 : 0) | (s.getValue(EAST) == Side.RISE ? 2 : 0)
                | (s.getValue(SOUTH) == Side.RISE ? 4 : 0) | (s.getValue(WEST) == Side.RISE ? 8 : 0);
    }

    /** Where a conduit at {@code pos} runs on its {@code d} side. */
    public Side sideOf(BlockGetter level, BlockPos pos, Direction d) {
        BlockPos at = pos.relative(d);
        BlockState n = level.getBlockState(at);
        if (n.getBlock() instanceof BlightPipeBlock) return Side.PIPE;
        if (n.is(this) || n.getBlock() instanceof BlightKnotBlock) return Side.FLAT;
        // Into the Blight's own wall (a Crucible's socket, a Spire's plinth).
        if (BuiltInRegistries.BLOCK.getKey(n.getBlock()).getPath().startsWith("blight_") && n.isFaceSturdy(level, at, d.getOpposite())) return Side.FLAT;
        if (level.getBlockState(at.above()).is(this)) return Side.RISE;
        if (level.getBlockState(at.below()).is(this)) return Side.FLAT;
        return Side.NONE;
    }

    /** {@code state} with its sides as its neighbours at {@code pos} have them. */
    public BlockState shaped(BlockGetter level, BlockPos pos, BlockState state) {
        state = state.setValue(SHAPED, true);
        for (Direction d : Direction.Plane.HORIZONTAL) state = state.setValue(side(d), sideOf(level, pos, d));
        return state;
    }

    /** The conduits a block up or down beyond each side of {@code pos}: a step between them is theirs to meet too. */
    private void reshapeAround(LevelAccessor level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            reshape(level, pos.relative(d).below());
            reshape(level, pos.relative(d).above());
        }
    }

    private void reshape(LevelAccessor level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (!s.is(this)) return;
        BlockState next = shaped(level, at, s);
        if (next != s) level.setBlock(at, next, 2);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return shaped(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        EnumProperty<Side> p = side(dir);
        return p == null || !state.getValue(SHAPED) ? state : state.setValue(p, sideOf(level, pos, dir));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (level.isClientSide) return;
        // Laid by code (a Spire's veins, a relit run) with its sides not worked out: work them out, and its neighbours'.
        // One a chunk generator laid and never worked out keeps its old cross when it's only lit or put out.
        if (!old.is(this) || old.getValue(SHAPED)) reshape(level, pos);
        if (!old.is(this)) reshapeAround(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES[risers(state)];
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !next.is(this) && state.getValue(LIT)) {
            Crucibles.conduitCut(server, pos);
            com.jams.relicforge.blight.Convergences.veinCut(server, pos);
        }
        super.onRemove(state, level, pos, next, moved);
        if (!level.isClientSide && !next.is(this)) reshapeAround(level, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) && random.nextInt(6) == 0) BlightBlocks.flake(state, level, pos, random, 0.45);
    }
}
