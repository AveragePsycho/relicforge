package com.jams.relicforge.core.decor;

import java.util.List;

/**
 * Decor palette (create-tier plan 05) as pure data: every decor block, the place it comes from and its kind, and each
 * place's Swatch with the Backrooms level that hands it out. Written by tools/gen_decor.py (edit the generator, not
 * this file); the Minecraft side is {@code registry.DecorBlocks}, built from the same table.
 */
public final class DecorPalette {
    private DecorPalette() {}

    public enum Kind { CUBE, STAIRS, SLAB, WALL, CARPET_LAYER, PANEL, LIGHT_PANEL, POOL_LIGHT }

    /** A decor block: {@code parent} is the full block a stair, slab, wall or thin carpet is cut from; {@code tool} is
     * pickaxe, axe or wool (no tool, sheared fast). */
    public record Entry(String id, String place, Kind kind, String parent, String tool) {}

    /** A place's Swatch item and the Backrooms level whose Department Head and Lost Property hand it out. */
    public record Swatch(String item, String place, String level) {}

    public static final List<Entry> BLOCKS = List.of(
            new Entry("decor_seared_brick", "workshop", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_seared_brick_stairs", "workshop", Kind.STAIRS, "decor_seared_brick", "pickaxe"),
            new Entry("decor_seared_brick_slab", "workshop", Kind.SLAB, "decor_seared_brick", "pickaxe"),
            new Entry("decor_seared_brick_wall", "workshop", Kind.WALL, "decor_seared_brick", "pickaxe"),
            new Entry("decor_sooted_seared_brick", "workshop", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_sooted_seared_brick_stairs", "workshop", Kind.STAIRS, "decor_sooted_seared_brick", "pickaxe"),
            new Entry("decor_sooted_seared_brick_slab", "workshop", Kind.SLAB, "decor_sooted_seared_brick", "pickaxe"),
            new Entry("decor_sooted_seared_brick_wall", "workshop", Kind.WALL, "decor_sooted_seared_brick", "pickaxe"),
            new Entry("decor_seared_tile", "workshop", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_seared_tile_stairs", "workshop", Kind.STAIRS, "decor_seared_tile", "pickaxe"),
            new Entry("decor_seared_tile_slab", "workshop", Kind.SLAB, "decor_seared_tile", "pickaxe"),
            new Entry("decor_seared_tile_wall", "workshop", Kind.WALL, "decor_seared_tile", "pickaxe"),
            new Entry("decor_yellowed_wallpaper", "lobby", Kind.PANEL, null, "axe"),
            new Entry("decor_yellowed_lattice_wallpaper", "lobby", Kind.PANEL, null, "axe"),
            new Entry("decor_office_carpet", "lobby", Kind.CUBE, null, "wool"),
            new Entry("decor_office_carpet_thin", "lobby", Kind.CARPET_LAYER, "decor_office_carpet", "wool"),
            new Entry("decor_ceiling_tile", "lobby", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_ceiling_tile_stairs", "lobby", Kind.STAIRS, "decor_ceiling_tile", "pickaxe"),
            new Entry("decor_ceiling_tile_slab", "lobby", Kind.SLAB, "decor_ceiling_tile", "pickaxe"),
            new Entry("decor_ceiling_tile_wall", "lobby", Kind.WALL, "decor_ceiling_tile", "pickaxe"),
            new Entry("decor_light_panel", "lobby", Kind.LIGHT_PANEL, null, "pickaxe"),
            new Entry("decor_pool_tile", "pool_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_pool_tile_stairs", "pool_rooms", Kind.STAIRS, "decor_pool_tile", "pickaxe"),
            new Entry("decor_pool_tile_slab", "pool_rooms", Kind.SLAB, "decor_pool_tile", "pickaxe"),
            new Entry("decor_pool_tile_wall", "pool_rooms", Kind.WALL, "decor_pool_tile", "pickaxe"),
            new Entry("decor_pool_tile_trim", "pool_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_pool_tile_trim_stairs", "pool_rooms", Kind.STAIRS, "decor_pool_tile_trim", "pickaxe"),
            new Entry("decor_pool_tile_trim_slab", "pool_rooms", Kind.SLAB, "decor_pool_tile_trim", "pickaxe"),
            new Entry("decor_pool_tile_trim_wall", "pool_rooms", Kind.WALL, "decor_pool_tile_trim", "pickaxe"),
            new Entry("decor_pool_light", "pool_rooms", Kind.POOL_LIGHT, null, "pickaxe")
    );

    public static final List<Swatch> SWATCHES = List.of(
            new Swatch("swatch_lobby", "lobby", "lobby"),
            new Swatch("swatch_pool_rooms", "pool_rooms", "pool_rooms")
    );

    /** The chance a Lost Property opened on a Swatch's level holds that Swatch too. */
    public static final double LOST_PROPERTY_CHANCE = 0.05;

    /** The Swatch item id handed out on {@code level}, or null if that level has none. */
    public static String swatchFor(String level) {
        for (Swatch s : SWATCHES) if (s.level().equals(level)) return s.item();
        return null;
    }
}
