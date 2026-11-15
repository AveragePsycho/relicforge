package com.jams.relicforge.backrooms;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A region plaque (secrets step 1, S22 A): the wall block over a doorway in a border between two Backrooms regions,
 * with a split-flap plate on each face showing the code of the region through the doorway (the far side)
 * ({@link RegionPlaqueBlockEntity}, client RegionPlaqueRenderer). It keeps the wall it replaced and draws it, so it reads
 * as the same wall with a plate on it. {@link #AXIS}: X for a border running along z (faces west and east), Z for one
 * running along x. Placed by {@link RegionPlaques}; borders never move, so neither does it.
 */
public class RegionPlaqueBlock extends BaseEntityBlock {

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
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    /**
     * rf664: a small sign hung on two chains under the lintel instead of the lintel itself, for doorways whose lintel sits
     * flush with the ceiling (the plate would be buried or read as a block stuck to the ceiling). Nothing to bump into.
     */
    public static final BooleanProperty HANGING = BlockStateProperties.HANGING;
    private static final VoxelShape HANG_X = Block.box(7, 5, 2, 9, 16, 14), HANG_Z = Block.box(2, 5, 7, 14, 16, 9);

    public RegionPlaqueBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(HANGING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, HANGING);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    /** It is a wall: light stops at it as at the wall it took the place of. */
    @Override
    @SuppressWarnings("deprecation")
    public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(HANGING) ? 0 : 15;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (!state.getValue(HANGING)) return Shapes.block();
        return state.getValue(AXIS) == Direction.Axis.X ? HANG_X : HANG_Z;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HANGING) ? Shapes.empty() : Shapes.block();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(HANGING);
    }

    /**
     * Steering (S21 A): working a plaque moves the room beyond its doorway on one step, in sight, at a cost in Overtime.
     * A refusal is a dull knock, no line: the room through the door is occupied, built in, or already moving.
     */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                     net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (hand != net.minecraft.world.InteractionHand.MAIN_HAND) return net.minecraft.world.InteractionResult.PASS;
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || !(player instanceof net.minecraft.server.level.ServerPlayer sp))
            return net.minecraft.world.InteractionResult.SUCCESS;
        com.jams.relicforge.core.backrooms.LevelPlan plan = BackroomsLevels.plan(server);
        if (plan == null) return net.minecraft.world.InteractionResult.PASS;
        boolean alongX = state.getValue(AXIS) == Direction.Axis.X;
        // The side they're on; the room beyond is the other one.
        boolean onLow = alongX ? player.getX() < pos.getX() + 0.5 : player.getZ() < pos.getZ() + 0.5;
        int bx = alongX ? (onLow ? pos.getX() : pos.getX() - 1) : pos.getX(), bz = alongX ? pos.getZ() : (onLow ? pos.getZ() : pos.getZ() - 1);
        boolean moved = VisibleShifts.steer(server, sp, plan.regionOf(bx), plan.regionOf(bz));
        server.playSound(null, pos, moved ? net.minecraft.sounds.SoundEvents.LEVER_CLICK : net.minecraft.sounds.SoundEvents.WOOD_HIT,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, moved ? 0.6f : 0.5f);
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RegionPlaqueBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModBlockEntities.REGION_PLAQUE.get(), RegionPlaqueBlockEntity::serverTick);
    }
}
