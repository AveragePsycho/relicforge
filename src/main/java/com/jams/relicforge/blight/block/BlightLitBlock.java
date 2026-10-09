package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Blight comb: hexagonal cells of chitin with the Hive's light inside them (a Heart's chamber is grown from it). */
public class BlightLitBlock extends Block {
    public BlightLitBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(24) == 0) BlightBlocks.flake(state, level, pos, random, 1.05);
    }
}
