package com.jams.relicforge.workshop;

import net.minecraft.world.item.ItemStack;

/**
 * Forging rework step 4: what the benches' own crafts make ({@link BenchCraft}): a cut gem from the Jeweller's Bench, a
 * spool of wire from the Wire Bench, as fittings.
 */
public final class BenchFittings {
    private BenchFittings() {}

    /** The fitting a craft of {@code kind} ({@link BenchCraft#GEM} or {@link BenchCraft#WIRE}) makes from {@code material}. */
    public static ItemStack make(String kind, String material, double quality, int level) {
        return ItemStack.EMPTY;
    }
}
