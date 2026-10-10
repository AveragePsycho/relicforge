package com.jams.relicforge.blight.block;

import com.jams.relicforge.blight.Defences;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A thorn cell (rf214; part 4 step 4): lit comb in a field round the Works. Step on one where the Hive has noticed you
 * and it flares, and a moment later lattice spikes thrust up out of it. Keep moving; walk the dark cells between.
 * {@link #PHASE}: 0 quiet, 1 flaring, 2 spiked, 3 resting (dim).
 */
public class BlightThornBlock extends BlightLitBlock {
    public static final IntegerProperty PHASE = IntegerProperty.create("phase", 0, 3);

    public BlightThornBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PHASE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PHASE);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level instanceof ServerLevel sl && state.getValue(PHASE) == 0) Defences.thornStep(sl, pos, state, entity);
        super.stepOn(level, pos, state, entity);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Defences.thornTick(level, pos, state);
    }
}
