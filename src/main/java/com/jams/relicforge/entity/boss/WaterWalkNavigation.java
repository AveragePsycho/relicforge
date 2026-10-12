package com.jams.relicforge.entity.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

/**
 * rf285: walking paths for a Department Head that walks on water (the Lifeguard): water is ground to it, as lava is
 * to a strider (vanilla's StriderPathNavigation), so it crosses the pool instead of going round it.
 */
public class WaterWalkNavigation extends GroundPathNavigation {
    public WaterWalkNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected boolean hasValidPathType(BlockPathTypes type) {
        return type == BlockPathTypes.WATER || type == BlockPathTypes.WATER_BORDER || super.hasValidPathType(type);
    }

    @Override
    public boolean isStableDestination(BlockPos pos) {
        return level.getFluidState(pos).is(FluidTags.WATER) || super.isStableDestination(pos);
    }
}
