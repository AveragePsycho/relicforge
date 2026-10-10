package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** A Ward core's block entity: the next pylon's core its beam runs to (null while the beam is down). Set by Defences. */
public class BlightWardBlockEntity extends BlockEntity {
    private @Nullable BlockPos next;

    public BlightWardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_WARD.get(), pos, state);
    }

    public @Nullable BlockPos next() {
        return next;
    }

    /** Points the beam at {@code to} (null: down), telling clients when it changes. */
    public void link(@Nullable BlockPos to) {
        if (java.util.Objects.equals(to, next)) return;
        next = to == null ? null : to.immutable();
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (next != null) tag.putLong("Next", next.asLong());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        next = tag.contains("Next") ? BlockPos.of(tag.getLong("Next")) : null;
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        // The beam reaches the next pylon.
        return next == null ? new AABB(worldPosition) : new AABB(worldPosition).minmax(new AABB(next));
    }
}
