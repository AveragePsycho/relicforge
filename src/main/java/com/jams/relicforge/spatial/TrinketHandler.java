package com.jams.relicforge.spatial;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.NotNull;

/** The Spatial Core's four trinket slots as an item handler, for the core screen. One piece each, of the slot's kind. */
public class TrinketHandler implements IItemHandlerModifiable {
    private final SpatialCore core;

    public TrinketHandler(SpatialCore core) {
        this.core = core;
    }

    @Override
    public int getSlots() {
        return SpatialCore.TRINKETS;
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return core.getTrinket(slot);
    }

    @Override
    public void setStackInSlot(int slot, @NotNull ItemStack stack) {
        core.setTrinket(slot, stack);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !isItemValid(slot, stack) || !core.getTrinket(slot).isEmpty()) return stack;
        if (!simulate) core.setTrinket(slot, stack.copyWithCount(1));
        ItemStack rest = stack.copy();
        rest.shrink(1);
        return rest;
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        ItemStack current = core.getTrinket(slot);
        if (amount <= 0 || current.isEmpty()) return ItemStack.EMPTY;
        if (!simulate) core.setTrinket(slot, ItemStack.EMPTY);
        return current.copy();
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return SpatialCore.fitsTrinket(slot, stack);
    }
}
