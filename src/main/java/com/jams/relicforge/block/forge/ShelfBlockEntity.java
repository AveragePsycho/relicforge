package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: a Shelf by the Casting Forge: three stacks of meltables the kiln is loaded from by hand. */
public class ShelfBlockEntity extends HeldItemsBlockEntity {
    public static final int SLOTS = 3;

    public ShelfBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SHELF.get(), pos, state, SLOTS);
    }
}
