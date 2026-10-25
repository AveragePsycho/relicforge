package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A planted Heart Seed (tone-down T3A): a lump of chitin with the Hive's light in its seam, threads crawling out of it
 * on the beat all night until its Hive roots there ({@link com.jams.relicforge.blight.Hives#sow}). Dug up, it's
 * forgotten.
 */
public class BlightHeartSeedBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 6, 12);

    public BlightHeartSeedBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    /** Threads crawl out over the ground round it. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        for (int i = 0; i < 3; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = 0.4 + random.nextDouble() * 2.5;
            BlightBlocks.flake(state, level, pos.offset((int) Math.round(Math.cos(a) * d), 0, (int) Math.round(Math.sin(a) * d)), random, 0.1);
        }
    }
}
