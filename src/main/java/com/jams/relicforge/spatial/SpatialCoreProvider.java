package com.jams.relicforge.spatial;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;

import javax.annotation.Nullable;

public final class SpatialCoreProvider implements ICapabilitySerializable<CompoundTag> {
    private final SpatialCore core = new SpatialCore();
    private final LazyOptional<SpatialCore> optional = LazyOptional.of(() -> core);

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

    public void invalidate() {
        optional.invalidate();
    }
}
