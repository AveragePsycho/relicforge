package com.jams.relicforge.item;

import net.minecraft.world.item.Item;

/**
 * rf772 (liquids step 4): an Ingot Mold. Set on a Casting Table under the kiln's pour, using the table casts one ingot of
 * the kiln's bottom layer back out (workshop.Kilns.castOut). It's never used up.
 */
public class IngotMoldItem extends Item {
    public IngotMoldItem(Properties properties) {
        super(properties);
    }
}
