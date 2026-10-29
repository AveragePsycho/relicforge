package com.jams.relicforge.interstice;

import com.jams.relicforge.core.interstice.Stitches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Stitch (Nether/End expansion 4.2): the doorway-sized tear at a Seam's heart, held shut by heavy staples. Hold use
 * on it and the staples come out one by one ({@link #PICKED}, top first; each a pop and a tell); with the last the
 * tear opens ({@link #OPEN}) for a few seconds, and whoever steps in crosses into the Seam's room. Two blocks tall,
 * facing the Strand. Unbreakable, as the room's own blocks are. What happens is StitchService's.
 */
public class StitchBlock extends HorizontalDirectionalBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final IntegerProperty PICKED = IntegerProperty.create("picked", 0, Stitches.STITCHES);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    private static final VoxelShape NS = Block.box(3, 0, 6, 13, 16, 10), EW = Block.box(6, 0, 3, 10, 16, 13);

    public StitchBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(RoomKind.PROPERTY, RoomKind.LOBBY).setValue(PICKED, 0).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, RoomKind.PROPERTY, PICKED, OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? Shapes.empty() : getShape(state, level, pos, ctx);
    }

    /** The lower half of the Stitch {@code pos} is part of. */
    public static BlockPos lower(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) StitchService.hold(sl, lower(state, pos), sp);
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!state.getValue(OPEN) || !(level instanceof ServerLevel sl) || !(entity instanceof ServerPlayer sp)) return;
        BlockPos lower = lower(state, pos).immutable(); // pos is the mover's reused cursor
        // once the move is done, never mid-move (DimensionTravel.soon)
        com.jams.relicforge.dimension.DimensionTravel.soon(sp, () -> {
            if (sp.level() == sl) StitchService.through(sl, lower, sp);
        });
    }

    /** Sets {@code picked} and {@code open} on both halves. */
    public static void set(Level level, BlockPos lower, int picked, boolean open) {
        for (BlockPos p : new BlockPos[] {lower, lower.above()}) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof StitchBlock && (s.getValue(PICKED) != picked || s.getValue(OPEN) != open)) {
                level.setBlock(p, s.setValue(PICKED, picked).setValue(OPEN, open), Block.UPDATE_CLIENTS);
            }
        }
    }
}
