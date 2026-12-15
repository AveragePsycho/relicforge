package com.jams.relicforge.city.goods;

import net.minecraft.world.item.ItemStack;

/** Uses left in a city good that holds several (thread D): kept as "Used" on the stack, shown on the item bar. */
public final class Uses {
    private Uses() {}

    public static final String TAG = "Used";

    public static int left(ItemStack stack, int uses) {
        return Math.max(0, uses - (stack.hasTag() ? stack.getTag().getInt(TAG) : 0));
    }

    /** Spends one use of a one-item stack; the stack is empty once the last is gone. */
    public static ItemStack spend(ItemStack stack, int uses) {
        int used = (stack.hasTag() ? stack.getTag().getInt(TAG) : 0) + 1;
        if (used >= uses) {
            stack.shrink(1);
            return stack;
        }
        stack.getOrCreateTag().putInt(TAG, used);
        return stack;
    }

    public static int width(ItemStack stack, int uses) {
        return Math.round(13f * left(stack, uses) / Math.max(1, uses));
    }
}
