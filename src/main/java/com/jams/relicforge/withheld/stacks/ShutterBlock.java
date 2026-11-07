package com.jams.relicforge.withheld.stacks;

import net.minecraft.world.level.block.Block;

/**
 * A shutter across a doorway in a wing (Vault dungeons step 5): unbreakable, dropped by the wing across a puzzle room's
 * ways on and taken away when the room's puzzle is done ({@link Rooms#open}). Each wing has its own look.
 */
public class ShutterBlock extends Block {
    public ShutterBlock(Properties p) {
        super(p);
    }
}
