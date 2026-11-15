package com.jams.relicforge.compat.jei;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * One Runeworks row as the viewer shows it: any of {@code inputs} in, {@code outputs} out, each with its chance label
 * ("" for a sure thing), and whether it is the module's Deed III craft (a Rich flask).
 */
public record WorksView(String op, boolean rich, List<ItemStack> inputs, List<ItemStack> outputs, List<String> chances) {
    public WorksView {
        inputs = List.copyOf(inputs);
        outputs = List.copyOf(outputs);
        chances = List.copyOf(chances);
    }
}
