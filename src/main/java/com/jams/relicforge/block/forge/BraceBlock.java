package com.jams.relicforge.block.forge;

import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/**
 * rf750 (forging rework): the Station Brace, the fixture every station's top two levels need. It's tempered with a
 * diamond and two relic shards (a level 4 fixture), then made Resonant with a netherite ingot, three Rare shards and a
 * Pressure Core (level 5): the old station upgrades, moved onto one block a whole workshop can share (Jams, Q2 A).
 */
public class BraceBlock extends ForgePartBlock {
    public BraceBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StationTier.PROPERTY, StationTier.CRUDE).setValue(com.jams.relicforge.block.Waterlog.WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, StationTier.PROPERTY, com.jams.relicforge.block.Waterlog.WATERLOGGED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer sp && WorkshopService.tryUpgrade(sp, pos, state)) return InteractionResult.CONSUME;
        return InteractionResult.PASS;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        StationTier t = state.getValue(StationTier.PROPERTY);
        if (t == StationTier.CRUDE || random.nextInt(t == StationTier.RESONANT ? 6 : 14) != 0) return;
        level.addParticle(t == StationTier.RESONANT ? ParticleTypes.PORTAL : ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.6,
                pos.getY() + random.nextDouble(), pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.6, 0, 0.02, 0);
    }
}
