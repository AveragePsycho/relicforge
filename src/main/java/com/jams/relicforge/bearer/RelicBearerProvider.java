package com.jams.relicforge.bearer;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;

import javax.annotation.Nullable;

public final class RelicBearerProvider implements ICapabilitySerializable<CompoundTag> {
    private final RelicBearer bearer = new RelicBearer();
    private final LazyOptional<RelicBearer> optional = LazyOptional.of(() -> bearer);

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        return RelicBearer.CAPABILITY.orEmpty(cap, optional);
    }

    @Override
    public CompoundTag serializeNBT() {
        return bearer.save();
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        bearer.load(tag);
    }

    public void invalidate() {
        optional.invalidate();
    }
}
