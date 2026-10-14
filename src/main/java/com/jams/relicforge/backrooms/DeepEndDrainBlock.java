package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;

/**
 * The drain grate at the bottom of a Pool Rooms hall's deep end (Abyss step 1, answer 98A): a big square of tiled-in
 * grating with dark water moving under it. Swim down onto it and it pulls you through into the Abyss
 * ({@link AbyssEvents}). Unbreakable, like the rest of the place.
 */
public class DeepEndDrainBlock extends Block {
    public DeepEndDrainBlock(Properties properties) {
        super(properties);
    }
}
