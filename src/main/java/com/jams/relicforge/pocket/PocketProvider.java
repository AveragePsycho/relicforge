package com.jams.relicforge.pocket;

import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;

/** Saves the Pocket with the player; like SpatialCoreProvider, hands out a fresh optional after invalidation. */
public final class PocketProvider implements ICapabilitySerializable<CompoundTag> {
    private final Pocket pocket = new Pocket();
    private LazyOptional<Pocket> optional = LazyOptional.of(() -> pocket);

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        return Pocket.CAPABILITY.orEmpty(cap, optional);
    }

    @Override
    public CompoundTag serializeNBT() {
        return pocket.save();
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        pocket.load(tag);
    }

    public void invalidate() {
        optional.invalidate();
        optional = LazyOptional.of(() -> pocket);
    }
}
