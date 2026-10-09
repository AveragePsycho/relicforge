package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * Blight veins: a membrane of chitin threads with the Hive's light in them, creeping over the floors, walls and
 * ceilings of a territory (Jams's answer 3A). They take nothing: they grow into air over what's there, and when the
 * Heart dies they recede, newest first.
 */
public class BlightVeinBlock extends MultifaceBlock {
    private final MultifaceSpreader spreader = new MultifaceSpreader(this);

    public BlightVeinBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    public MultifaceSpreader getSpreader() {
        return spreader;
    }

    /** Veins for {@code pos} in the given aspect, on every face that can hold them, or null if none can. */
    public BlockState grown(BlockGetter level, BlockPos pos, int aspect) {
        BlockState s = defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        boolean any = false;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (MultifaceBlock.canAttachTo(level, d, n, level.getBlockState(n))) {
                s = s.setValue(MultifaceBlock.getFaceProperty(d), true);
                any = true;
            }
        }
        return any ? s : null;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(60) == 0) BlightBlocks.flake(state, level, pos, random, 0.1);
    }
}
