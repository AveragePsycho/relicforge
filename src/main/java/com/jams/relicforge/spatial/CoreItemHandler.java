package com.jams.relicforge.spatial;

import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.NotNull;

/**
 * The Spatial Core's ten slots as an item handler, so the core screen can use ordinary slots.
 * Every change goes through {@link SpatialCore#setSlot}, which keeps genomes, cast profiles and
 * client sync up to date. One relic per slot.
 */
public class CoreItemHandler implements IItemHandlerModifiable {
    private final SpatialCore core;

    public CoreItemHandler(SpatialCore core) {
        this.core = core;
    }

    @Override
    public int getSlots() {
        return SpatialCore.SLOTS;
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return core.getSlot(slot);
    }

    @Override
    public void setStackInSlot(int slot, @NotNull ItemStack stack) {
        core.setSlot(slot, stack);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !isItemValid(slot, stack) || !core.getSlot(slot).isEmpty()) return stack;
        if (!simulate) core.setSlot(slot, stack.copyWithCount(1));
        ItemStack rest = stack.copy();
        rest.shrink(1);
        return rest;
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack current = core.getSlot(slot);
        if (amount <= 0 || current.isEmpty()) return ItemStack.EMPTY;
        if (!simulate) core.setSlot(slot, ItemStack.EMPTY);
        return current.copy();
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return stack.getItem() instanceof RelicItem && RelicNbt.fromStack(stack).isPresent();
    }
}
