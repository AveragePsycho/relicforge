package com.jams.relicforge.block;

import com.jams.relicforge.alchemy.LabService;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One station of the alchemy lab (rf113): the Mortar, Crucible, Alembic or Sealing Bench. Like the forge's stations
 * it faces its placer, has a tier, and upgrades with a diamond or netherite; using it with the brew in hand runs its
 * stage ({@link LabService}).
 */
public class LabStationBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    private final LabStation station;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public LabStationBlock(LabStation station, Properties properties, double[][] boxes) {
        super(properties);
        this.station = station;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StationTier.PROPERTY, StationTier.CRUDE).setValue(com.jams.relicforge.block.Waterlog.WATERLOGGED, false));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes[d.get2DDataValue()] = WorkshopStationBlock.shape(boxes, d);
    }

    public LabStation station() {
        return station;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, StationTier.PROPERTY, com.jams.relicforge.block.Waterlog.WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return com.jams.relicforge.block.Waterlog.placed(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    // Plan 07 (block feel): waterlogging (block.Waterlog); blocks on core.workshop.DryBlocks refuse water.
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return com.jams.relicforge.block.Waterlog.fluid(state);
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.level.BlockGetter level, BlockPos pos, BlockState state, net.minecraft.world.level.material.Fluid fluid) {
        return !com.jams.relicforge.block.Waterlog.dry(this) && net.minecraft.world.level.block.SimpleWaterloggedBlock.super.canPlaceLiquid(level, pos, state, fluid);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        com.jams.relicforge.block.Waterlog.tick(state, level, pos);
        return super.updateShape(state, dir, other, level, pos, otherPos);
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
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer sp) LabService.useStation(sp, pos, state, station);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    /** Ambient life: vapour off the crucible and still, a drip into the receiver, wax smoke at the bench. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        switch (station) {
            case CRUCIBLE -> {
                // Plan 01 phase B: the mod's own fire and bubbles (client.vfx.LivingVfx), not vanilla's.
                if (random.nextInt(3) == 0) com.jams.relicforge.client.vfx.LivingVfx.labFlame(level, x + (random.nextDouble() - 0.5) * 0.4, y + 0.12, z + (random.nextDouble() - 0.5) * 0.4);
                if (random.nextInt(6) == 0) com.jams.relicforge.client.vfx.LivingVfx.labEmber(level, x + (random.nextDouble() - 0.5) * 0.5, y + 0.15, z + (random.nextDouble() - 0.5) * 0.5);
                if (random.nextInt(4) == 0) com.jams.relicforge.client.vfx.LivingVfx.labBubble(level, x + (random.nextDouble() - 0.5) * 0.4, y + 0.66, z + (random.nextDouble() - 0.5) * 0.4);
                if (random.nextInt(30) == 0) level.playLocalSound(x, y, z, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.25f, 1.3f, false);
            }
            case ALEMBIC -> {
                // The burner's flame and the head's breath of steam; the drip into the receiver is the block's own
                // (client.living.ClientLiving, one drop every 30 to 50 ticks).
                if (random.nextInt(3) == 0) com.jams.relicforge.client.vfx.LivingVfx.labFlame(level, x - 0.12, y + 0.12, z);
                if (random.nextInt(8) == 0) com.jams.relicforge.client.vfx.LivingVfx.labSteam(level, x - 0.12, y + 0.9, z);
            }
            case SEALING_BENCH -> {
                if (random.nextInt(8) == 0) level.addParticle(ParticleTypes.SMOKE, x + 0.25, y + 0.8, z - 0.15, 0, 0.01, 0);
            }
            default -> {
            }
        }
        if (state.getValue(StationTier.PROPERTY) == StationTier.RESONANT && random.nextInt(8) == 0) {
            level.addParticle(ParticleTypes.PORTAL, x + (random.nextDouble() - 0.5), y + random.nextDouble(), z + (random.nextDouble() - 0.5), 0, 0, 0);
        }
    }
}
