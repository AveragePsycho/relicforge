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
 * lift controls (use them to ride up a landing, sneak-use to ride down); (step 4) a filter screen's grille, the Aquarium
 * tunnel's glass, a whale fall's heap of parts (use it to sift through it, once) and a bubble vent's grating.
 * {@link #VARIANT} is one of {@code Tile.PROP_}.
 */
public class AbyssPropBlock extends Block implements SimpleWaterloggedBlock {
    public static final int MAX = Tile.PROP_VENT;
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, MAX);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape CHAIN = Block.box(6.5, 0, 6.5, 9.5, 16, 9.5);
    private static final VoxelShape GUNWALE = Block.box(0, 8, 0, 16, 16, 16);
    private static final VoxelShape CABLE = Block.box(7, 0, 7, 9, 16, 9);
    private static final VoxelShape BULB = Shapes.or(Block.box(6, 2, 6, 10, 8, 10), Block.box(7, 8, 7, 9, 16, 9));
    private static final VoxelShape HEAP = Block.box(1, 0, 1, 15, 9, 15), PICKED = Block.box(2, 0, 2, 14, 4, 14);
    /** The Riser's console: its foot, pedestal and head (its panel faces east, into the car). */
    private static final VoxelShape CONSOLE = Shapes.or(Block.box(2, 0, 3, 11, 2, 13), Block.box(3, 2, 5, 9, 9, 11),
            Block.box(1, 9, 3, 12.5, 13, 13), Block.box(0, 9, 7, 3, 11, 9));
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
            case Tile.PROP_HEAP -> HEAP;
            case Tile.PROP_HEAP_PICKED -> PICKED;
            case Tile.PROP_LIFT -> CONSOLE;
            default -> Shapes.block();
        };
    }

    /** The Riser's lift: up a landing, or down one if you're sneaking. */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                                     net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
                                                     net.minecraft.world.phys.BlockHitResult hit) {
        if (state.getValue(VARIANT) == Tile.PROP_HEAP) {
            // A whale fall's heap: what the picking left, yours to sift through once.
            if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                for (net.minecraft.world.item.ItemStack stack : heap(sl.getRandom())) popResource(level, pos.above(), stack);
                level.setBlock(pos, state.setValue(VARIANT, Tile.PROP_HEAP_PICKED), Block.UPDATE_ALL);
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BONE_BLOCK_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.8f);
            }
            return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (state.getValue(VARIANT) != Tile.PROP_LIFT) return super.use(state, level, pos, player, hand, hit);
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) AbyssEvents.callLift(sp, pos, !sp.isShiftKeyDown());
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** What a whale fall's heap holds: the dead Mutant's fangs, scales, flukes and ribs, and once in a while its jaw. */
    static java.util.List<net.minecraft.world.item.ItemStack> heap(net.minecraft.util.RandomSource r) {
        java.util.List<net.minecraft.world.item.ItemStack> out = new java.util.ArrayList<>();
        out.add(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.FACSIMILE_FANG.get(), 1 + r.nextInt(3)));
        out.add(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.FACSIMILE_SCALE.get(), 2 + r.nextInt(3)));
        out.add(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.FACSIMILE_RIB.get(), 1 + r.nextInt(2)));
        if (r.nextInt(2) == 0) out.add(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.FACSIMILE_FLUKE.get()));
        if (r.nextInt(20) == 0) out.add(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.MEGALODON_JAW.get()));
        return out;
    }

    /**
     * Only the whole, opaque props (planking, buoys, iron, the lift, the vent's flange) hide what's against them: so the
     * water beside a lifeboat's hull doesn't draw its flowing face over the planks, and the rest (chains, the grille, the
     * glass) still show what's behind them.
     */
    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        int v = state.getValue(VARIANT);
        return Tile.propSolid(v) && v != Tile.PROP_GLASS && v != Tile.PROP_LIFT ? Shapes.block() : Shapes.empty();
    }

    /** The Aquarium's glass shows no seams between its panes. */
    @Override
    @SuppressWarnings("deprecation")
    public boolean skipRendering(BlockState state, BlockState other, Direction side) {
        return other.is(this) && state.getValue(VARIANT) == Tile.PROP_GLASS && other.getValue(VARIANT) == Tile.PROP_GLASS
                || super.skipRendering(state, other, side);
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
