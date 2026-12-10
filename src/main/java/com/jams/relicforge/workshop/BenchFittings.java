package com.jams.relicforge.workshop;

import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.WireGame;
import com.jams.relicforge.item.FittingItem;
import net.minecraft.world.item.ItemStack;

/**
 * Forging rework step 4: what the benches' own crafts make ({@link BenchCraft}): a cut gem from the Jeweller's Bench, a
 * spool of wire from the Wire Bench, as fittings.
 */
public final class BenchFittings {
    private BenchFittings() {}

    /** The fitting a craft of {@code kind} ({@link BenchCraft#GEM} or {@link BenchCraft#WIRE}) makes from {@code material}. */
    public static ItemStack make(String kind, String material, double quality, int level) {
        if (BenchCraft.GEM.equals(kind)) return gem(material, quality);
        return wire(material, quality, WireGame.dies(level));
    }

    /** A cut gem: a GEM for gear, a relic's lens at the Fitter's Bench (RelicFittings.as). Its stone gives its element. */
    public static ItemStack gem(String material, double quality) {
        return gem(material, quality, "", "");
    }

    /** The same cut in a shape (Assemblies Q17 A), signed by its maker. */
    public static ItemStack gem(String material, double quality, String shape, String maker) {
        return FittingItem.create(new Fitting(FittingSlot.GEM, gemItem(material), element(material), quality, shape, maker));
    }

    /**
     * A spool of wire drawn through {@code dies} dies: INLAY for gear, wound as a relic's coil. A finer gauge (more dies)
     * holds more. Expandable stations (E8): the dies are the bench's draw plates; a long run gives more spools (BenchCraft).
     */
    public static ItemStack wire(String material, double quality, int dies) {
        return wire(material, quality, dies, "", "");
    }

    /** The same drawn and laid in a shape (Assemblies Q17 A), signed by its maker. */
    public static ItemStack wire(String material, double quality, int dies, String shape, String maker) {
        double gauge = Math.min(1, 0.8 + 0.04 * dies);
        return FittingItem.create(new Fitting(FittingSlot.INLAY, metalItem(material), "", quality * gauge, shape, maker));
    }

    /** The element a gem carries into its setting. */
    public static String element(String gem) {
        return switch (gem) {
            case "diamond" -> "ice";
            case "emerald" -> "verdant";
            case "amethyst" -> "psychic";
            case "lapis" -> "void";
            case "quartz" -> "lightning";
            case "prismarine" -> "water";
            default -> "";
        };
    }

    static String gemItem(String gem) {
        return switch (gem) {
            case "lapis" -> "minecraft:lapis_lazuli";
            case "amethyst" -> "minecraft:amethyst_shard";
            case "prismarine" -> "minecraft:prismarine_crystals";
            default -> "minecraft:" + gem;
        };
    }

    static String metalItem(String metal) {
        return "lattice".equals(metal) ? "relicforge:lattice_ingot" : "minecraft:" + metal + "_ingot";
    }
}
