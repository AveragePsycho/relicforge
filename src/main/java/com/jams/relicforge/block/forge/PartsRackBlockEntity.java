package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Assemblies step 3: the Parts Rack's six pegs (see {@link PartsRackBlock}). */
public class PartsRackBlockEntity extends HeldItemsBlockEntity {
    public static final int SLOTS = 6;

    public PartsRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PARTS_RACK.get(), pos, state, SLOTS);
    }
}
