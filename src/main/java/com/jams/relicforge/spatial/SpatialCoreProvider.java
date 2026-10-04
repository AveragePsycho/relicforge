package com.jams.relicforge.spatial;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;

import javax.annotation.Nullable;

public final class SpatialCoreProvider implements ICapabilitySerializable<CompoundTag> {
    private final SpatialCore core = new SpatialCore();
    private LazyOptional<SpatialCore> optional = LazyOptional.of(() -> core);

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        return SpatialCore.CAPABILITY.orEmpty(cap, optional);
    }

    @Override
    public CompoundTag serializeNBT() {
        return core.save();
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        core.load(tag);
    }

    /**
     * Forge invalidates a dead player's capabilities before {@code PlayerEvent.Clone}, and
     * {@code reviveCaps()} only flips a flag: a LazyOptional, once invalidated, stays empty for
     * good. Handing out a fresh one afterwards is what lets the clone read the old core; without it
     * every death wiped the core's relics, trinkets and stats.
     */
    public void invalidate() {
        optional.invalidate();
        optional = LazyOptional.of(() -> core);
    }
}
