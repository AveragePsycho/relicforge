package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * Bloom film: the mould skin over walls, floors and ceilings round every growth, on any of a block's six faces like glow
 * lichen (one flat face each, the cheapest thing there is to draw). It never spreads by itself: the city dressing lays
 * it. {@link GrowthBlock#TIER} thickens it with the stage.
 */
public class BloomFilmBlock extends MultifaceBlock {
    private final MultifaceSpreader spreader = new MultifaceSpreader(this);

    public BloomFilmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(GrowthBlock.ASHEN, false).setValue(GrowthBlock.TIER, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(GrowthBlock.ASHEN, GrowthBlock.TIER);
    }

    @Override
    public MultifaceSpreader getSpreader() {
        return spreader;
    }

    @Override
    public boolean isFlammable(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return true;
    }

    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 100;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 60;
    }
}
