package com.jams.relicforge.core.decor;

import java.util.List;

/**
 * Decor palette (create-tier plan 05) as pure data: every decor block, the place it comes from and its kind, and each
 * place's Swatch with the Backrooms level that hands it out. Written by tools/gen_decor.py (edit the generator, not
 * this file); the Minecraft side is {@code registry.DecorBlocks}, built from the same table.
 */
public final class DecorPalette {
    private DecorPalette() {}

    public enum Kind { CUBE, COLUMN, FACING, GLASS, PANE, GRATE, STAIRS, SLAB, WALL, CARPET_LAYER, PANEL, LIGHT_PANEL, POOL_LIGHT }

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
            new Entry("decor_pool_light", "pool_rooms", Kind.POOL_LIGHT, null, "pickaxe"),
            new Entry("decor_hotel_wall_crimson", "hotel", Kind.CUBE, null, "axe"),
            new Entry("decor_hotel_wall_panelled", "hotel", Kind.CUBE, null, "axe"),
            new Entry("decor_hotel_wall_ruby", "hotel", Kind.CUBE, null, "axe"),
            new Entry("decor_hotel_wall_cream", "hotel", Kind.CUBE, null, "axe"),
            new Entry("decor_hotel_carpet_crimson", "hotel", Kind.CUBE, null, "wool"),
            new Entry("decor_hotel_carpet_crimson_thin", "hotel", Kind.CARPET_LAYER, "decor_hotel_carpet_crimson", "wool"),
            new Entry("decor_hotel_carpet_navy", "hotel", Kind.CUBE, null, "wool"),
            new Entry("decor_hotel_carpet_navy_thin", "hotel", Kind.CARPET_LAYER, "decor_hotel_carpet_navy", "wool"),
            new Entry("decor_hotel_carpet_green", "hotel", Kind.CUBE, null, "wool"),
            new Entry("decor_hotel_carpet_green_thin", "hotel", Kind.CARPET_LAYER, "decor_hotel_carpet_green", "wool"),
            new Entry("decor_hotel_marble", "hotel", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_hotel_marble_stairs", "hotel", Kind.STAIRS, "decor_hotel_marble", "pickaxe"),
            new Entry("decor_hotel_marble_slab", "hotel", Kind.SLAB, "decor_hotel_marble", "pickaxe"),
            new Entry("decor_hotel_marble_wall", "hotel", Kind.WALL, "decor_hotel_marble", "pickaxe"),
            new Entry("decor_walnut_panel", "hotel", Kind.CUBE, null, "axe"),
            new Entry("decor_walnut_panel_stairs", "hotel", Kind.STAIRS, "decor_walnut_panel", "axe"),
            new Entry("decor_walnut_panel_slab", "hotel", Kind.SLAB, "decor_walnut_panel", "axe"),
            new Entry("decor_boiler_brick", "boiler_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_boiler_brick_stairs", "boiler_rooms", Kind.STAIRS, "decor_boiler_brick", "pickaxe"),
            new Entry("decor_boiler_brick_slab", "boiler_rooms", Kind.SLAB, "decor_boiler_brick", "pickaxe"),
            new Entry("decor_boiler_brick_wall", "boiler_rooms", Kind.WALL, "decor_boiler_brick", "pickaxe"),
            new Entry("decor_riveted_plate", "boiler_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_riveted_plate_stairs", "boiler_rooms", Kind.STAIRS, "decor_riveted_plate", "pickaxe"),
            new Entry("decor_riveted_plate_slab", "boiler_rooms", Kind.SLAB, "decor_riveted_plate", "pickaxe"),
            new Entry("decor_catwalk_grate", "boiler_rooms", Kind.GRATE, null, "pickaxe"),
            new Entry("decor_parkade_concrete", "parkade", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_parkade_concrete_stairs", "parkade", Kind.STAIRS, "decor_parkade_concrete", "pickaxe"),
            new Entry("decor_parkade_concrete_slab", "parkade", Kind.SLAB, "decor_parkade_concrete", "pickaxe"),
            new Entry("decor_parkade_concrete_wall", "parkade", Kind.WALL, "decor_parkade_concrete", "pickaxe"),
            new Entry("decor_hazard_stripe", "parkade", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_hazard_stripe_stairs", "parkade", Kind.STAIRS, "decor_hazard_stripe", "pickaxe"),
            new Entry("decor_hazard_stripe_slab", "parkade", Kind.SLAB, "decor_hazard_stripe", "pickaxe"),
            new Entry("decor_sodium_lamp", "parkade", Kind.LIGHT_PANEL, null, "pickaxe"),
            new Entry("decor_library_parquet", "library", Kind.CUBE, null, "axe"),
            new Entry("decor_library_parquet_stairs", "library", Kind.STAIRS, "decor_library_parquet", "axe"),
            new Entry("decor_library_parquet_slab", "library", Kind.SLAB, "decor_library_parquet", "axe"),
            new Entry("decor_panelled_bookcase", "library", Kind.COLUMN, null, "axe"),
            new Entry("decor_linoleum", "school", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_linoleum_stairs", "school", Kind.STAIRS, "decor_linoleum", "pickaxe"),
            new Entry("decor_linoleum_slab", "school", Kind.SLAB, "decor_linoleum", "pickaxe"),
            new Entry("decor_chalkboard_panel", "school", Kind.CUBE, null, "axe"),
            new Entry("decor_blue_locker_front", "school", Kind.FACING, null, "pickaxe"),
            new Entry("decor_red_locker_front", "school", Kind.FACING, null, "pickaxe"),
            new Entry("decor_green_locker_front", "school", Kind.FACING, null, "pickaxe"),
            new Entry("decor_grey_locker_front", "school", Kind.FACING, null, "pickaxe"),
            new Entry("decor_mall_tile", "mall", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_mall_tile_stairs", "mall", Kind.STAIRS, "decor_mall_tile", "pickaxe"),
            new Entry("decor_mall_tile_slab", "mall", Kind.SLAB, "decor_mall_tile", "pickaxe"),
            new Entry("decor_mall_tile_wall", "mall", Kind.WALL, "decor_mall_tile", "pickaxe"),
            new Entry("decor_shopfront_glass", "mall", Kind.GLASS, null, "pickaxe"),
            new Entry("decor_shopfront_glass_pane", "mall", Kind.PANE, "decor_shopfront_glass", "pickaxe"),
            new Entry("decor_stained_ceiling_tile", "lobby", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_damp_office_carpet", "lobby", Kind.CUBE, null, "wool"),
            new Entry("decor_peeled_wallpaper", "lobby", Kind.PANEL, null, "axe"),
            new Entry("decor_grimy_pool_tile", "pool_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_crumbling_boiler_brick", "boiler_rooms", Kind.CUBE, null, "pickaxe"),
            new Entry("decor_oil_stained_concrete", "parkade", Kind.CUBE, null, "pickaxe")
    );

    public static final List<Swatch> SWATCHES = List.of(
            new Swatch("swatch_lobby", "lobby", "lobby"),
            new Swatch("swatch_pool_rooms", "pool_rooms", "pool_rooms"),
            new Swatch("swatch_hotel", "hotel", "hotel"),
            new Swatch("swatch_boiler_rooms", "boiler_rooms", "boiler_rooms"),
            new Swatch("swatch_parkade", "parkade", "parkade"),
            new Swatch("swatch_library", "library", "library"),
            new Swatch("swatch_school", "school", "school"),
            new Swatch("swatch_mall", "mall", "mall")
    );

    /** The chance a Lost Property opened on a Swatch's level holds that Swatch too. */
    public static final double LOST_PROPERTY_CHANCE = 0.05;

    /** The Swatch item id handed out on {@code level}, or null if that level has none. */
    public static String swatchFor(String level) {
        for (Swatch s : SWATCHES) if (s.level().equals(level)) return s.item();
        return null;
    }
}
