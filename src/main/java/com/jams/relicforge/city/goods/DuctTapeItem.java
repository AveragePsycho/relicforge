package com.jams.relicforge.city.goods;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Duct Tape (thread D): eight uses. In the crafting grid with a worn tool, weapon or component it mends a tenth of its
 * wear ({@link TapeMendRecipe}), and it binds Barricade Boards; each costs a use, and the roll stays in the grid.
 */
public class DuctTapeItem extends Item {
    public static final int USES = 8;

    public DuctTapeItem(Properties p) {
        super(p);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return Uses.left(stack, USES) < USES;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Uses.width(stack, USES);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xA8ACB0;
    }

    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return true;
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        return Uses.spend(stack.copyWithCount(1), USES);
    }
}
