package com.jams.relicforge.city.goods;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

import javax.annotation.Nullable;

/** Lamp Oil (thread D): furnace fuel for 32 items; a Bellows tank takes it as a burning fluid (gun.GunService). */
public class LampOilItem extends Item {
    public static final int BURN = 6400;

    public LampOilItem(Properties p) {
        super(p);
    }

    @Override
    public int getBurnTime(ItemStack stack, @Nullable RecipeType<?> type) {
        return BURN;
    }
}
