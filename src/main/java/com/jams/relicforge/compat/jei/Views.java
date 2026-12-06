package com.jams.relicforge.compat.jei;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/** The rows of the kiln, casting, lab and furnace categories, as stacks (built by ViewerRows). */
final class Views {
    private Views() {}

    /** Any of {@code inputs} melts to one unit of a melt coloured {@code tint}, at {@code heat}. */
    record Melt(List<ItemStack> inputs, int tint, int heat) {
        Melt {
            inputs = List.copyOf(inputs);
        }
    }

    /** A named alloy: a slot per part (any of its items), each part's melt colour and share, the alloy's name and colour. */
    record Alloy(String id, String name, int tint, List<List<ItemStack>> parts, List<Integer> tints, List<String> shares) {
        Alloy {
            parts = parts.stream().map(List::copyOf).toList();
            tints = List.copyOf(tints);
            shares = List.copyOf(shares);
        }
    }

    /** A cast: what holds the melt (a mold, the Ingot Mold, the Casting Basin), the units it takes, and what comes out. */
    record Cast(ItemStack shape, int units, List<ItemStack> outputs) {
        Cast {
            outputs = List.copyOf(outputs);
        }
    }

    /** A reagent: its item, its aspects (name, 0..1), its element (empty for none), and its toxicity. */
    record Reagent(String id, ItemStack item, List<String> aspects, List<Double> shares, String element, int toxicity) {
        Reagent {
            aspects = List.copyOf(aspects);
            shares = List.copyOf(shares);
        }
    }

    /** Grit, washed grit, dust and purified dust of one metal smelting back to it. */
    record Grit(List<ItemStack> inputs, ItemStack output) {
        Grit {
            inputs = List.copyOf(inputs);
        }
    }
}
