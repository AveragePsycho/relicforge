package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * A workshop station's block entity. It holds nothing: it exists so the client can draw the gems
 * that hover over an upgraded station (client/workshop/StationGemRenderer).
 */
public class StationBlockEntity extends BlockEntity {
    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WORKSHOP_STATION.get(), pos, state);
    }

    /** The gems float up to a block above the station. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).expandTowards(0, 1, 0);
    }
}
