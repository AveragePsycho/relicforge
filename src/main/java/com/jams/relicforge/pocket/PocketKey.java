package com.jams.relicforge.pocket;

import java.util.Objects;
import net.minecraft.world.item.ItemStack;

/** One pile's identity in the Pocket: an item with its exact tags (a single, never-changing copy). */
public final class PocketKey {
    private final ItemStack stack;
    private final int hash;

    private PocketKey(ItemStack stack) {
        this.stack = stack;
        this.hash = 31 * stack.getItem().hashCode() + Objects.hashCode(stack.getTag());
    }

    public static PocketKey of(ItemStack stack) {
        return new PocketKey(stack.copyWithCount(1));
    }

    /** A copy to hand out, {@code n} strong (callers cap it at the item's stack size). */
    public ItemStack stack(int n) {
        return stack.copyWithCount(n);
    }

    /** The key's own stack, for drawing and reading; never change it. */
    public ItemStack view() {
        return stack;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PocketKey k && hash == k.hash && ItemStack.isSameItemSameTags(stack, k.stack);
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
