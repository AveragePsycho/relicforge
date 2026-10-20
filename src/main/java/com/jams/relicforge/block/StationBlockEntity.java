package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A workshop station's block entity. It holds nothing and draws nothing (the upgraded model shows the
 * tier); it stays registered so stations already placed in worlds keep loading cleanly.
 */
public class StationBlockEntity extends BlockEntity {
    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WORKSHOP_STATION.get(), pos, state);
    }
}
