package com.jams.relicforge.withheld.rigging.loft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Something a wing's puzzle hauls along whole (Vault dungeons step 5): a flown deck across a pit, a drawer out of a
 * wall. {@link FlownDecks} moves it a block at a time with whoever stands on it, at most {@link #most()} blocks a haul.
 */
public abstract class DeckBlock extends Block {
    protected DeckBlock(Properties p) {
        super(p);
    }

    /** The furthest one haul takes it. */
    public abstract int most();

    /** What hauls a deck: a hand line on it, a handle on its front. */
    public interface Haul {
        /** The block it's fixed to (a deck, when it hauls one). */
        BlockPos onto(BlockState state, BlockPos pos);

        /** Which way a pull takes the deck it's on. */
        Direction way(BlockState state);

        /** It once its deck has landed: ready to haul it back. */
        BlockState turned(BlockState state);
    }
}
