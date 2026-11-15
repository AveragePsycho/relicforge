package com.jams.relicforge.secret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The Incident Board (secrets design, "The board"): a cork board hung on a wall, where players pin the cards from their
 * Casebooks, string red thread between them, stick notes up and keep the Key. {@link #FACING} is the way the cork
 * faces. Use it to open the cork screen.
 */
public class IncidentBoardBlock extends BaseEntityBlock {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** rf663: joined to the board on that side (same group), so the frame there gives way to cork. Left/right as the viewer sees it. */
    public static final BooleanProperty UP = BooleanProperty.create("up"), DOWN = BooleanProperty.create("down"),
            LEFT = BooleanProperty.create("left"), RIGHT = BooleanProperty.create("right");
    private static final VoxelShape NORTH = Block.box(0, 0, 14, 16, 16, 16), SOUTH = Block.box(0, 0, 0, 16, 16, 2),
            WEST = Block.box(14, 0, 0, 16, 16, 16), EAST = Block.box(0, 0, 0, 2, 16, 16);

    public IncidentBoardBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(UP, false).setValue(DOWN, false).setValue(LEFT, false).setValue(RIGHT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, UP, DOWN, LEFT, RIGHT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (!level.isClientSide && by instanceof Player p && level.getBlockEntity(pos) instanceof IncidentBoardBlockEntity be) {
            be.owner = p.getUUID();
            be.ownerName = p.getGameProfile().getName();
            be.changed();
            IncidentBoards.join(level, pos);   // rf655: joins the boards beside it
        }
        if (!level.isClientSide) seams(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof IncidentBoardBlockEntity be) {
            seams(level, pos);   // boards hung before rf663 learn their seams when used
            IncidentBoards.open(sp, be);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // --- joining (rf655) -----------------------------------------------------------------------------

    /** The way "right" runs along a board's wall, as its viewer sees it. */
    public static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    /** The block at cell (i, j) of a wall of boards from {@code origin}: i to the viewer's right, j up. */
    public static BlockPos cell(BlockPos origin, Direction facing, int i, int j) {
        return origin.relative(right(facing), i).above(j);
    }

    /** The group a board at {@code pos} is part of: {anchor i, anchor j, cols, rows} in cells from {@code pos}. */
    public static int[] group(BlockGetter level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        return com.jams.relicforge.core.secret.BoardJoin.group((i, j) -> {
            BlockState s = level.getBlockState(cell(pos, facing, i, j));
            return s.getBlock() instanceof IncidentBoardBlock && s.getValue(FACING) == facing;
        }, 0, 0);
    }

    /** The anchor (bottom left) board of the group a board at {@code pos} is part of. */
    public static BlockPos anchor(BlockGetter level, BlockPos pos, BlockState state) {
        int[] g = group(level, pos, state);
        return cell(pos, state.getValue(FACING), g[0], g[1]);
    }

    /** Taking down the board that held a joined board's pins: they move onto what's left of the wall, not the void. */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        com.jams.relicforge.core.secret.Board held = null;
        if (!level.isClientSide && !now.is(this) && level.getBlockEntity(pos) instanceof IncidentBoardBlockEntity be && !be.board.pins.isEmpty()) {
            held = new com.jams.relicforge.core.secret.Board();
            held.keyRoll = be.board.keyRoll;
            held.absorb(be.board, 0, 0, 1, 1, System.currentTimeMillis());
        }
        super.onRemove(state, level, pos, now, moved);
        Direction facing = state.getValue(FACING);
        if (!level.isClientSide && !now.is(this))
            for (BlockPos n : new BlockPos[] {pos.relative(right(facing)), pos.relative(right(facing).getOpposite()), pos.above(), pos.below()}) seams(level, n);
        if (held == null) return;
        for (BlockPos n : new BlockPos[] {pos.relative(right(facing)), pos.relative(right(facing).getOpposite()), pos.above(), pos.below()}) {
            BlockState ns = level.getBlockState(n);
            if (!(ns.getBlock() instanceof IncidentBoardBlock) || ns.getValue(FACING) != facing) continue;
            if (level.getBlockEntity(anchor(level, n, ns)) instanceof IncidentBoardBlockEntity to) {
                to.board.absorb(held, 0, 0, 1, 1, System.currentTimeMillis());
                to.changed();
                return;
            }
        }
    }

    /** How many boards one seam pass may walk (a wall of them, joined or not). */
    static final int SEAM_WALK = 96;

    /**
     * rf663: sets the joined sides of every board on the wall connected to {@code start}, so a group draws as one board
     * (frame round the outside only). Runs are cut from their ends, so a change can move seams far along a run.
     */
    public static void seams(Level level, BlockPos start) {
        BlockState first = level.getBlockState(start);
        if (!(first.getBlock() instanceof IncidentBoardBlock)) return;
        Direction facing = first.getValue(FACING);
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        todo.add(start.immutable());
        seen.add(start.immutable());
        while (!todo.isEmpty() && seen.size() <= SEAM_WALK) {
            BlockPos at = todo.poll();
            BlockState s = level.getBlockState(at);
            int[] g = group(level, at, s);
            int i = -g[0], j = -g[1];
            BlockState want = s.setValue(LEFT, i > 0).setValue(RIGHT, i < g[2] - 1).setValue(DOWN, j > 0).setValue(UP, j < g[3] - 1);
            if (want != s) level.setBlock(at, want, Block.UPDATE_CLIENTS);
            for (BlockPos n : new BlockPos[] {at.relative(right(facing)), at.relative(right(facing).getOpposite()), at.above(), at.below()}) {
                BlockState ns = level.getBlockState(n);
                if (ns.getBlock() instanceof IncidentBoardBlock && ns.getValue(FACING) == facing && seen.add(n.immutable())) todo.add(n.immutable());
            }
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new IncidentBoardBlockEntity(pos, state);
    }
}
