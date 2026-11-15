package com.jams.relicforge.block;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One station of the forge workshop (Bellows Furnace, Anvil, Resonance Altar, Inscription Table,
 * Quench Trough). It faces the player who placed it and has a tier. Using it with the workpiece
 * runs its stage; with a diamond or a netherite ingot it upgrades (see {@link WorkshopService}).
 */
public class WorkshopStationBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock, net.minecraft.world.level.block.SimpleWaterloggedBlock {
    private final Station station;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public WorkshopStationBlock(Station station, Properties properties, double[][] boxes) {
        super(properties);
        this.station = station;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StationTier.PROPERTY, StationTier.CRUDE).setValue(com.jams.relicforge.block.Waterlog.WATERLOGGED, false));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes[d.get2DDataValue()] = shape(boxes, d);
    }

    public Station station() {
        return station;
    }

    /** Holds nothing; kept so stations already placed in worlds load cleanly (StationBlockEntity). */
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StationBlockEntity(pos, state);
    }

    /** Boxes in pixels for the block facing north, turned to face {@code facing}. */
    public static VoxelShape shape(double[][] boxes, Direction facing) {
        VoxelShape out = Shapes.empty();
        for (double[] b : boxes) {
            double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
            double[] r = switch (facing) {
                case SOUTH -> new double[]{16 - x1, 16 - z1, 16 - x0, 16 - z0};
                case EAST -> new double[]{16 - z1, x0, 16 - z0, x1};
                case WEST -> new double[]{z0, 16 - x1, z1, 16 - x0};
                default -> new double[]{x0, z0, x1, z1};
            };
            out = Shapes.or(out, Block.box(r[0], b[1], r[1], r[2], b[4], r[3]));
        }
        return out.optimize();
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
        if (!level.isClientSide() && player instanceof ServerPlayer sp) WorkshopService.useStation(sp, pos, state, station);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    /** Ambient life, so a working shop looks like one. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        Direction f = state.getValue(FACING);
        switch (station) {
            case BELLOWS_FURNACE -> {
                double fx = x + f.getStepX() * 0.52, fz = z + f.getStepZ() * 0.52;
                if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.FLAME, fx + (random.nextDouble() - 0.5) * 0.3, y + 0.3, fz + (random.nextDouble() - 0.5) * 0.3, 0, 0.01, 0);
                if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.SMOKE, x, y + 1.05, z, 0, 0.04, 0);
                if (random.nextInt(24) == 0) level.playLocalSound(x, y, z, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.6f, 1f, false);
            }
            case RESONANCE_ALTAR -> {
                if (random.nextInt(2) == 0) level.addParticle(ParticleTypes.ENCHANT, x + (random.nextDouble() - 0.5), y + 1.4, z + (random.nextDouble() - 0.5), 0, -0.6, 0);
                if (random.nextInt(60) == 0) level.playLocalSound(x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.5f, 1f, false);
            }
            case JEWELLERS_BENCH -> {
                if (random.nextInt(14) == 0) level.addParticle(ParticleTypes.END_ROD, x + (random.nextDouble() - 0.5) * 0.4, y + 0.9, z + (random.nextDouble() - 0.5) * 0.4, 0, 0.005, 0);
            }
            case INLAY_BENCH -> {
                if (random.nextInt(5) == 0) level.addParticle(ParticleTypes.ENCHANT, x, y + 1.3, z, (random.nextDouble() - 0.5) * 0.5, 0.2, (random.nextDouble() - 0.5) * 0.5);
            }
            case QUENCH_TROUGH -> {
                if (random.nextInt(10) == 0) level.addParticle(ParticleTypes.BUBBLE_POP, x + (random.nextDouble() - 0.5) * 0.6, y + 0.65, z + (random.nextDouble() - 0.5) * 0.3, 0, 0.01, 0);
            }
            default -> {
            }
        }
        if (state.getValue(StationTier.PROPERTY) == StationTier.RESONANT && random.nextInt(8) == 0) {
            level.addParticle(ParticleTypes.PORTAL, x + (random.nextDouble() - 0.5), y + random.nextDouble(), z + (random.nextDouble() - 0.5), 0, 0, 0);
        }
    }
}
