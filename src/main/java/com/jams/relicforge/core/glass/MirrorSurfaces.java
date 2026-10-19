package com.jams.relicforge.core.glass;

import java.util.Set;

/**
 * What a Looking-Glass relic can step into and out of (core.rite.LookingGlassRite): anything that would
 * show you your face. Glass of every kind (panes and stained and tinted glass too), ice, still water, and
 * polished stone and metal. Pure: the runtime asks with the block's registry id; a pack can add more
 * through the block tag {@code relicforge:mirror_surfaces}.
 */
public final class MirrorSurfaces {
    private MirrorSurfaces() {}

    /** Blocks within this many blocks of where you stand (or the one you look at, nearer than {@link #REACH}) let you through. */
    public static final double NEAR = 2.5;
    /** How far a looked-at surface can be and still take you. */
    public static final double REACH = 5;

    /** Whole ids that shine though their names don't say so. */
    static final Set<String> SHINY = Set.of("minecraft:obsidian", "minecraft:crying_obsidian", "minecraft:quartz_block",
            "minecraft:smooth_quartz", "minecraft:amethyst_block", "minecraft:iron_block", "minecraft:gold_block",
            "minecraft:diamond_block", "minecraft:emerald_block", "minecraft:netherite_block", "minecraft:calcite",
            "minecraft:waxed_copper_block", "minecraft:copper_block");

    /**
     * Whether a block shows a reflection.
     *
     * @param id          its registry id ("minecraft:glass_pane")
     * @param stillWater  it's a water source (water that flows ripples too much to see yourself in)
     */
    public static boolean mirror(String id, boolean stillWater) {
        if (id == null || id.isEmpty()) return false;
        if (stillWater) return true;
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (path.contains("glass")) return true;
        if (path.equals("ice") || path.endsWith("_ice")) return true;
        if (path.startsWith("polished_") && !path.endsWith("_slab") && !path.endsWith("_stairs") && !path.endsWith("_wall")) return true;
        return SHINY.contains(id);
    }
}
