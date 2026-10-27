package com.jams.relicforge.spatial;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.NotNull;

/** The Spatial Core's Kit (sundries, S4 A) as an item handler, for the core screen. One sundry each. */
public class KitHandler implements IItemHandlerModifiable {
    private final SpatialCore core;

    public KitHandler(SpatialCore core) {
        this.core = core;
    }

    @Override
    public int getSlots() {
        return SpatialCore.KIT;
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return core.getKit(slot);
    }

    @Override
    public void setStackInSlot(int slot, @NotNull ItemStack stack) {
        core.setKit(slot, stack);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !isItemValid(slot, stack) || !core.getKit(slot).isEmpty()) return stack;
        if (!simulate) core.setKit(slot, stack.copyWithCount(1));
        ItemStack rest = stack.copy();
        rest.shrink(1);
        return rest;
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack current = core.getKit(slot);
        if (amount <= 0 || current.isEmpty()) return ItemStack.EMPTY;
        if (!simulate) core.setKit(slot, ItemStack.EMPTY);
        return current.copy();
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return SpatialCore.fitsKit(stack);
    }
}
