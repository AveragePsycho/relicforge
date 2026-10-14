package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Abyss's odds and ends (Abyss step 1), all standing in water and all part of the place (unbreakable, no drops,
 * like every Backrooms block): a hanging chain, an upturned lifeboat's planking and its gunwale, a buoy's red and white
 * bands, a lamp hung on a chain; (step 2) a black cable, a bare bulb on one, an anchor chain's rusted iron, the Riser's
 * lift controls (use them to ride up a landing, sneak-use to ride down). {@link #VARIANT} is one of {@code Tile.PROP_}.
 */
public class AbyssPropBlock extends Block implements SimpleWaterloggedBlock {
    public static final int MAX = Tile.PROP_LIFT;
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, MAX);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape CHAIN = Block.box(6.5, 0, 6.5, 9.5, 16, 9.5);
    private static final VoxelShape GUNWALE = Block.box(0, 8, 0, 16, 16, 16);
    private static final VoxelShape CABLE = Block.box(7, 0, 7, 9, 16, 9);
    private static final VoxelShape BULB = Shapes.or(Block.box(6, 2, 6, 10, 8, 10), Block.box(7, 8, 7, 9, 16, 9));
    private static final VoxelShape LAMP = Shapes.or(Block.box(5, 1, 5, 11, 8, 11), Block.box(6, 8, 6, 10, 10, 10), Block.box(6.5, 10, 6.5, 9.5, 16, 9.5));

    public AbyssPropBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(VARIANT, 0).setValue(WATERLOGGED, true));
    }

    public static int light(BlockState s) {
        return switch (s.getValue(VARIANT)) {
            case Tile.PROP_LAMP -> 15;
            case Tile.PROP_BULB -> 10;
            case Tile.PROP_LIFT -> 4;
            default -> 0;
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VARIANT, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(VARIANT)) {
            case Tile.PROP_CHAIN -> CHAIN;
            case Tile.PROP_GUNWALE -> GUNWALE;
            case Tile.PROP_LAMP -> LAMP;
            case Tile.PROP_CABLE -> CABLE;
            case Tile.PROP_BULB, Tile.PROP_BULB_DEAD -> BULB;
            default -> Shapes.block();
        };
    }

    /** The Riser's lift: up a landing, or down one if you're sneaking. */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                                     net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
                                                     net.minecraft.world.phys.BlockHitResult hit) {
        if (state.getValue(VARIANT) != Tile.PROP_LIFT) return super.use(state, level, pos, player, hand, hit);
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) AbyssEvents.callLift(sp, pos, !sp.isShiftKeyDown());
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }
}
