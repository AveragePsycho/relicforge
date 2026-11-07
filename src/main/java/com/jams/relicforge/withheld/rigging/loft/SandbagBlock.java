package com.jams.relicforge.withheld.rigging.loft;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A sandbag in the Fly Loft (Vault dungeons step 5): hung on a chain over an arbor until a pin rail lets it go. When
 * one comes to rest on an arbor (or on sandbags on one), the arbor weighs its load.
 */
public class SandbagBlock extends Block {
    public SandbagBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level.isClientSide || old.is(this)) return;
        BlockPos below = pos.below();
        while (level.getBlockState(below).getBlock() instanceof SandbagBlock && pos.getY() - below.getY() < 8) below = below.below();
        if (level.getBlockState(below).getBlock() instanceof ArborBlock) ArborBlock.weigh(level, below);
    }
}
