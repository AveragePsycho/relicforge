package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: the Casting Table: the mold the next pour fills. */
public class CastingTableBlockEntity extends HeldItemsBlockEntity {
    public CastingTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CASTING_TABLE.get(), pos, state, 1);
    }
}
