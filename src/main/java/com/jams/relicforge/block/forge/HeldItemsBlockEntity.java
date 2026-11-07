package com.jams.relicforge.block.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework): a workshop block that holds a few stacks out in the open and shows them (a Shelf's three
 * stacks of meltables, the Casting Table's mold, the Soul Font's sacrifice). Synced to the client for its renderer.
 */
public abstract class HeldItemsBlockEntity extends BlockEntity {
    private final NonNullList<ItemStack> items;

    protected HeldItemsBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) {
        super(type, pos, state);
        items = NonNullList.withSize(slots, ItemStack.EMPTY);
    }

    public int slots() {
        return items.size();
    }

    public ItemStack get(int slot) {
        return slot < 0 || slot >= items.size() ? ItemStack.EMPTY : items.get(slot);
    }

    public void set(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) return;
        items.set(slot, stack);
        changed();
    }

    public List<ItemStack> all() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : items) out.add(s);
        return out;
    }

    /** Marks the block changed and sends it to whoever is watching. Call after changing a held stack in place. */
    public void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Drops everything it holds (the block was broken). */
    public void dropAll() {
        if (level == null) return;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.8,
                    worldPosition.getZ() + 0.5, items.get(i));
            items.set(i, ItemStack.EMPTY);
        }
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        net.minecraft.world.ContainerHelper.saveAllItems(tag, items, true);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        for (int i = 0; i < items.size(); i++) items.set(i, ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(tag, items);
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
        return new AABB(worldPosition).inflate(0.5);
    }
}
