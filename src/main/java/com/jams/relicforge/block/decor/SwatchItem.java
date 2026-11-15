package com.jams.relicforge.block.decor;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A place's Swatch (plan 05): a small sample book. In a crafting grid it works like a smithing template that is never
 * used up: eight plain blocks around it become that place's finish, and the book comes back. So a player who has one
 * can lend it, and a late joiner is never locked out of a place's blocks.
 */
public class SwatchItem extends Item {
    public SwatchItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return true;
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        return stack.copyWithCount(1);
    }
}
