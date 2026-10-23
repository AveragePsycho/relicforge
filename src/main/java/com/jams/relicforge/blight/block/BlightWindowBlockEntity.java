package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** A Hold window pane's block entity: holds nothing; it is there so the pane's view can be drawn. */
public class BlightWindowBlockEntity extends BlockEntity {
    public BlightWindowBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_WINDOW.get(), pos, state);
    }

    @Override
    public AABB getRenderBoundingBox() {
        // the pane's corner cell draws the whole pane
        return new AABB(worldPosition).inflate(8);
    }
}
