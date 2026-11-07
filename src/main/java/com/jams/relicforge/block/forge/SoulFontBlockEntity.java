package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: the Soul Font: the item laid on it to be sacrificed (rf758: a second on a full 5x5 rim). */
public class SoulFontBlockEntity extends HeldItemsBlockEntity {
    public SoulFontBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SOUL_FONT.get(), pos, state, 2);
    }
}
