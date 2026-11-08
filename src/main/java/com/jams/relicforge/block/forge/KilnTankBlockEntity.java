package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * rf779d (Jams 2026-11-08, "tanks that share a face being visually the same tank, their contained contents reflecting as
 * much"): holds nothing; it's there so client.workshop.KilnTankRenderer can draw the fuel standing in a group of joined
 * Kiln Tanks as one column (the tank's FILL and LAVA say how much and what).
 */
public class KilnTankBlockEntity extends BlockEntity {
    public KilnTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KILN_TANK.get(), pos, state);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition);
    }
}
