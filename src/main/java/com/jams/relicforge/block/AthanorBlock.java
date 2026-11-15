package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * The Athanor (rf113), the alchemist's slow furnace: the alchemy lab's hub. Load it with reagents, a base and glass
 * bottles; it hands out the brew vessel. Faces its placer, has a tier, upgrades like the forge's blocks.
 */
public class AthanorBlock extends BaseEntityBlock {
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public AthanorBlock(Properties properties, double[][] boxes) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StationTier.PROPERTY, StationTier.CRUDE));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes[d.get2DDataValue()] = WorkshopStationBlock.shape(boxes, d);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, StationTier.PROPERTY);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AthanorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.ATHANOR.get(), AthanorBlockEntity::serverTick);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            if (WorkshopService.tryUpgrade(sp, pos, state)) return InteractionResult.CONSUME;
            if (level.getBlockEntity(pos) instanceof AthanorBlockEntity be) NetworkHooks.openScreen(sp, be, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof AthanorBlockEntity be) be.dropContents();
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** A low fire in its belly and a thread of vapour from the egg on top. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        Direction f = state.getValue(FACING);
        double fx = x + f.getStepX() * 0.4, fz = z + f.getStepZ() * 0.4;
        // Plan 01 phase B: the mod's own fire, embers and steam (client.vfx.LivingVfx), not vanilla's.
        if (random.nextInt(3) == 0) com.jams.relicforge.client.vfx.LivingVfx.labFlame(level, fx + (random.nextDouble() - 0.5) * 0.2, y + 0.25, fz + (random.nextDouble() - 0.5) * 0.2);
        if (random.nextInt(7) == 0) com.jams.relicforge.client.vfx.LivingVfx.labEmber(level, fx + (random.nextDouble() - 0.5) * 0.2, y + 0.3, fz + (random.nextDouble() - 0.5) * 0.2);
        if (random.nextInt(5) == 0) com.jams.relicforge.client.vfx.LivingVfx.labSteam(level, x, y + 1.0, z);
        if (random.nextInt(50) == 0) level.playLocalSound(x, y, z, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.5f, 1.1f, false);
        if (state.getValue(StationTier.PROPERTY) == StationTier.RESONANT && random.nextInt(8) == 0) {
            level.addParticle(ParticleTypes.PORTAL, x + (random.nextDouble() - 0.5), y + random.nextDouble(), z + (random.nextDouble() - 0.5), 0, 0, 0);
        }
    }
}
