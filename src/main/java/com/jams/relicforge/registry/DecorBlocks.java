package com.jams.relicforge.registry;

import com.jams.relicforge.backrooms.CatwalkGrateBlock;
import com.jams.relicforge.block.decor.DecorFacingBlock;
import com.jams.relicforge.block.decor.DecorPanelBlock;
import com.jams.relicforge.block.decor.LightPanelBlock;
import com.jams.relicforge.block.decor.PoolLightBlock;
import com.jams.relicforge.block.decor.SwatchItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Decor palette (create-tier plan 05): building blocks from the places a player has been, and each place's Swatch.
 * Written by tools/gen_decor.py from the same table as {@link com.jams.relicforge.core.decor.DecorPalette}; edit the
 * generator, not this file. The place blocks stay unbreakable: these are new blocks that reuse their textures.
 */
public final class DecorBlocks {
    private DecorBlocks() {}

    /** Decor block id to its block, in the creative tab's order. */
    public static final Map<String, RegistryObject<? extends Block>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<Item>> ITEMS = new LinkedHashMap<>();
    /** Backrooms level id to that place's Swatch. */
    public static final Map<String, RegistryObject<SwatchItem>> SWATCHES = new LinkedHashMap<>();

    static void blocks() {
        put(ModBlocks.BLOCKS.register("decor_seared_brick", () -> new Block(props(MapColor.TERRACOTTA_BROWN, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_stairs", () -> new StairBlock(() -> block("decor_seared_brick").defaultBlockState(), props(MapColor.TERRACOTTA_BROWN, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_BROWN, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_BROWN, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick", () -> new Block(props(MapColor.TERRACOTTA_BLACK, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_stairs", () -> new StairBlock(() -> block("decor_sooted_seared_brick").defaultBlockState(), props(MapColor.TERRACOTTA_BLACK, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_BLACK, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_BLACK, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile", () -> new Block(props(MapColor.TERRACOTTA_GRAY, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_stairs", () -> new StairBlock(() -> block("decor_seared_tile").defaultBlockState(), props(MapColor.TERRACOTTA_GRAY, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_GRAY, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_GRAY, ModSoundTypes.SEARED, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_yellowed_wallpaper", () -> new DecorPanelBlock(props(MapColor.COLOR_YELLOW, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_yellowed_lattice_wallpaper", () -> new DecorPanelBlock(props(MapColor.COLOR_YELLOW, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_office_carpet", () -> new Block(props(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_office_carpet_thin", () -> new CarpetBlock(props(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET, 0.1f, 0.1f, false))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile", () -> new Block(props(MapColor.SAND, ModSoundTypes.CEILING_TILE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_stairs", () -> new StairBlock(() -> block("decor_ceiling_tile").defaultBlockState(), props(MapColor.SAND, ModSoundTypes.CEILING_TILE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_slab", () -> new SlabBlock(props(MapColor.SAND, ModSoundTypes.CEILING_TILE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_wall", () -> new WallBlock(props(MapColor.SAND, ModSoundTypes.CEILING_TILE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_light_panel", () -> new LightPanelBlock(props(MapColor.SNOW, SoundType.GLASS, 0.6f, 0.6f, false).noOcclusion().lightLevel(LightPanelBlock::light))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile", () -> new Block(props(MapColor.SNOW, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_stairs", () -> new StairBlock(() -> block("decor_pool_tile").defaultBlockState(), props(MapColor.SNOW, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_slab", () -> new SlabBlock(props(MapColor.SNOW, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_wall", () -> new WallBlock(props(MapColor.SNOW, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_trim", () -> new Block(props(MapColor.COLOR_LIGHT_BLUE, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_trim_stairs", () -> new StairBlock(() -> block("decor_pool_tile_trim").defaultBlockState(), props(MapColor.COLOR_LIGHT_BLUE, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_trim_slab", () -> new SlabBlock(props(MapColor.COLOR_LIGHT_BLUE, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_tile_trim_wall", () -> new WallBlock(props(MapColor.COLOR_LIGHT_BLUE, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_pool_light", () -> new PoolLightBlock(props(MapColor.SNOW, SoundType.GLASS, 0.6f, 0.6f, false).noOcclusion().lightLevel(LightPanelBlock::light))));
        put(ModBlocks.BLOCKS.register("decor_hotel_wall_crimson", () -> new Block(props(MapColor.COLOR_RED, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_wall_panelled", () -> new Block(props(MapColor.COLOR_BROWN, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_wall_ruby", () -> new Block(props(MapColor.COLOR_RED, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_wall_cream", () -> new Block(props(MapColor.SAND, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_crimson", () -> new Block(props(MapColor.COLOR_RED, SoundType.WOOL, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_crimson_thin", () -> new CarpetBlock(props(MapColor.COLOR_RED, SoundType.WOOL, 0.1f, 0.1f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_navy", () -> new Block(props(MapColor.COLOR_BLUE, SoundType.WOOL, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_navy_thin", () -> new CarpetBlock(props(MapColor.COLOR_BLUE, SoundType.WOOL, 0.1f, 0.1f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_green", () -> new Block(props(MapColor.COLOR_GREEN, SoundType.WOOL, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_carpet_green_thin", () -> new CarpetBlock(props(MapColor.COLOR_GREEN, SoundType.WOOL, 0.1f, 0.1f, false))));
        put(ModBlocks.BLOCKS.register("decor_hotel_marble", () -> new Block(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hotel_marble_stairs", () -> new StairBlock(() -> block("decor_hotel_marble").defaultBlockState(), props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hotel_marble_slab", () -> new SlabBlock(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hotel_marble_wall", () -> new WallBlock(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_walnut_panel", () -> new Block(props(MapColor.COLOR_BROWN, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_walnut_panel_stairs", () -> new StairBlock(() -> block("decor_walnut_panel").defaultBlockState(), props(MapColor.COLOR_BROWN, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_walnut_panel_slab", () -> new SlabBlock(props(MapColor.COLOR_BROWN, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_boiler_brick", () -> new Block(props(MapColor.COLOR_RED, SoundType.NETHER_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_boiler_brick_stairs", () -> new StairBlock(() -> block("decor_boiler_brick").defaultBlockState(), props(MapColor.COLOR_RED, SoundType.NETHER_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_boiler_brick_slab", () -> new SlabBlock(props(MapColor.COLOR_RED, SoundType.NETHER_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_boiler_brick_wall", () -> new WallBlock(props(MapColor.COLOR_RED, SoundType.NETHER_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_riveted_plate", () -> new Block(props(MapColor.METAL, SoundType.METAL, 3.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_riveted_plate_stairs", () -> new StairBlock(() -> block("decor_riveted_plate").defaultBlockState(), props(MapColor.METAL, SoundType.METAL, 3.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_riveted_plate_slab", () -> new SlabBlock(props(MapColor.METAL, SoundType.METAL, 3.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_catwalk_grate", () -> new CatwalkGrateBlock(props(MapColor.METAL, SoundType.METAL, 2.0f, 6.0f, true).noOcclusion())));
        put(ModBlocks.BLOCKS.register("decor_parkade_concrete", () -> new Block(props(MapColor.STONE, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_parkade_concrete_stairs", () -> new StairBlock(() -> block("decor_parkade_concrete").defaultBlockState(), props(MapColor.STONE, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_parkade_concrete_slab", () -> new SlabBlock(props(MapColor.STONE, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_parkade_concrete_wall", () -> new WallBlock(props(MapColor.STONE, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hazard_stripe", () -> new Block(props(MapColor.COLOR_YELLOW, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hazard_stripe_stairs", () -> new StairBlock(() -> block("decor_hazard_stripe").defaultBlockState(), props(MapColor.COLOR_YELLOW, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_hazard_stripe_slab", () -> new SlabBlock(props(MapColor.COLOR_YELLOW, SoundType.STONE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sodium_lamp", () -> new LightPanelBlock(props(MapColor.COLOR_ORANGE, SoundType.LANTERN, 0.6f, 0.6f, false).noOcclusion().lightLevel(LightPanelBlock::light))));
        put(ModBlocks.BLOCKS.register("decor_library_parquet", () -> new Block(props(MapColor.WOOD, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_library_parquet_stairs", () -> new StairBlock(() -> block("decor_library_parquet").defaultBlockState(), props(MapColor.WOOD, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_library_parquet_slab", () -> new SlabBlock(props(MapColor.WOOD, SoundType.WOOD, 2.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_panelled_bookcase", () -> new Block(props(MapColor.WOOD, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_linoleum", () -> new Block(props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_linoleum_stairs", () -> new StairBlock(() -> block("decor_linoleum").defaultBlockState(), props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_linoleum_slab", () -> new SlabBlock(props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_chalkboard_panel", () -> new Block(props(MapColor.COLOR_GREEN, SoundType.WOOD, 1.0f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_blue_locker_front", () -> new DecorFacingBlock(props(MapColor.COLOR_BLUE, SoundType.METAL, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_red_locker_front", () -> new DecorFacingBlock(props(MapColor.COLOR_RED, SoundType.METAL, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_green_locker_front", () -> new DecorFacingBlock(props(MapColor.COLOR_GREEN, SoundType.METAL, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_grey_locker_front", () -> new DecorFacingBlock(props(MapColor.COLOR_GRAY, SoundType.METAL, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_mall_tile", () -> new Block(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_mall_tile_stairs", () -> new StairBlock(() -> block("decor_mall_tile").defaultBlockState(), props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_mall_tile_slab", () -> new SlabBlock(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_mall_tile_wall", () -> new WallBlock(props(MapColor.QUARTZ, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_shopfront_glass", () -> new GlassBlock(props(MapColor.NONE, SoundType.GLASS, 0.3f, 0.3f, false).noOcclusion().isValidSpawn((s, l, p, t) -> false).isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false))));
        put(ModBlocks.BLOCKS.register("decor_shopfront_glass_pane", () -> new IronBarsBlock(props(MapColor.NONE, SoundType.GLASS, 0.3f, 0.3f, false).noOcclusion())));
        put(ModBlocks.BLOCKS.register("decor_stained_ceiling_tile", () -> new Block(props(MapColor.SAND, ModSoundTypes.CEILING_TILE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_damp_office_carpet", () -> new Block(props(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_peeled_wallpaper", () -> new DecorPanelBlock(props(MapColor.COLOR_YELLOW, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_grimy_pool_tile", () -> new Block(props(MapColor.SNOW, SoundType.CALCITE, 1.5f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_crumbling_boiler_brick", () -> new Block(props(MapColor.COLOR_RED, SoundType.NETHER_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_oil_stained_concrete", () -> new Block(props(MapColor.STONE, SoundType.STONE, 1.5f, 6.0f, true))));
    }

    static void items() {
        SWATCHES.put("lobby", ModItems.ITEMS.register("swatch_lobby", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("pool_rooms", ModItems.ITEMS.register("swatch_pool_rooms", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("hotel", ModItems.ITEMS.register("swatch_hotel", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("boiler_rooms", ModItems.ITEMS.register("swatch_boiler_rooms", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("parkade", ModItems.ITEMS.register("swatch_parkade", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("library", ModItems.ITEMS.register("swatch_library", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("school", ModItems.ITEMS.register("swatch_school", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("mall", ModItems.ITEMS.register("swatch_mall", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        ITEMS.put("decor_seared_brick", ModItems.ITEMS.register("decor_seared_brick", () -> new BlockItem(block("decor_seared_brick"), new Item.Properties())));
        ITEMS.put("decor_seared_brick_stairs", ModItems.ITEMS.register("decor_seared_brick_stairs", () -> new BlockItem(block("decor_seared_brick_stairs"), new Item.Properties())));
        ITEMS.put("decor_seared_brick_slab", ModItems.ITEMS.register("decor_seared_brick_slab", () -> new BlockItem(block("decor_seared_brick_slab"), new Item.Properties())));
        ITEMS.put("decor_seared_brick_wall", ModItems.ITEMS.register("decor_seared_brick_wall", () -> new BlockItem(block("decor_seared_brick_wall"), new Item.Properties())));
        ITEMS.put("decor_sooted_seared_brick", ModItems.ITEMS.register("decor_sooted_seared_brick", () -> new BlockItem(block("decor_sooted_seared_brick"), new Item.Properties())));
        ITEMS.put("decor_sooted_seared_brick_stairs", ModItems.ITEMS.register("decor_sooted_seared_brick_stairs", () -> new BlockItem(block("decor_sooted_seared_brick_stairs"), new Item.Properties())));
        ITEMS.put("decor_sooted_seared_brick_slab", ModItems.ITEMS.register("decor_sooted_seared_brick_slab", () -> new BlockItem(block("decor_sooted_seared_brick_slab"), new Item.Properties())));
        ITEMS.put("decor_sooted_seared_brick_wall", ModItems.ITEMS.register("decor_sooted_seared_brick_wall", () -> new BlockItem(block("decor_sooted_seared_brick_wall"), new Item.Properties())));
        ITEMS.put("decor_seared_tile", ModItems.ITEMS.register("decor_seared_tile", () -> new BlockItem(block("decor_seared_tile"), new Item.Properties())));
        ITEMS.put("decor_seared_tile_stairs", ModItems.ITEMS.register("decor_seared_tile_stairs", () -> new BlockItem(block("decor_seared_tile_stairs"), new Item.Properties())));
        ITEMS.put("decor_seared_tile_slab", ModItems.ITEMS.register("decor_seared_tile_slab", () -> new BlockItem(block("decor_seared_tile_slab"), new Item.Properties())));
        ITEMS.put("decor_seared_tile_wall", ModItems.ITEMS.register("decor_seared_tile_wall", () -> new BlockItem(block("decor_seared_tile_wall"), new Item.Properties())));
        ITEMS.put("decor_yellowed_wallpaper", ModItems.ITEMS.register("decor_yellowed_wallpaper", () -> new BlockItem(block("decor_yellowed_wallpaper"), new Item.Properties())));
        ITEMS.put("decor_yellowed_lattice_wallpaper", ModItems.ITEMS.register("decor_yellowed_lattice_wallpaper", () -> new BlockItem(block("decor_yellowed_lattice_wallpaper"), new Item.Properties())));
        ITEMS.put("decor_office_carpet", ModItems.ITEMS.register("decor_office_carpet", () -> new BlockItem(block("decor_office_carpet"), new Item.Properties())));
        ITEMS.put("decor_office_carpet_thin", ModItems.ITEMS.register("decor_office_carpet_thin", () -> new BlockItem(block("decor_office_carpet_thin"), new Item.Properties())));
        ITEMS.put("decor_ceiling_tile", ModItems.ITEMS.register("decor_ceiling_tile", () -> new BlockItem(block("decor_ceiling_tile"), new Item.Properties())));
        ITEMS.put("decor_ceiling_tile_stairs", ModItems.ITEMS.register("decor_ceiling_tile_stairs", () -> new BlockItem(block("decor_ceiling_tile_stairs"), new Item.Properties())));
        ITEMS.put("decor_ceiling_tile_slab", ModItems.ITEMS.register("decor_ceiling_tile_slab", () -> new BlockItem(block("decor_ceiling_tile_slab"), new Item.Properties())));
        ITEMS.put("decor_ceiling_tile_wall", ModItems.ITEMS.register("decor_ceiling_tile_wall", () -> new BlockItem(block("decor_ceiling_tile_wall"), new Item.Properties())));
        ITEMS.put("decor_light_panel", ModItems.ITEMS.register("decor_light_panel", () -> new BlockItem(block("decor_light_panel"), new Item.Properties())));
        ITEMS.put("decor_pool_tile", ModItems.ITEMS.register("decor_pool_tile", () -> new BlockItem(block("decor_pool_tile"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_stairs", ModItems.ITEMS.register("decor_pool_tile_stairs", () -> new BlockItem(block("decor_pool_tile_stairs"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_slab", ModItems.ITEMS.register("decor_pool_tile_slab", () -> new BlockItem(block("decor_pool_tile_slab"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_wall", ModItems.ITEMS.register("decor_pool_tile_wall", () -> new BlockItem(block("decor_pool_tile_wall"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_trim", ModItems.ITEMS.register("decor_pool_tile_trim", () -> new BlockItem(block("decor_pool_tile_trim"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_trim_stairs", ModItems.ITEMS.register("decor_pool_tile_trim_stairs", () -> new BlockItem(block("decor_pool_tile_trim_stairs"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_trim_slab", ModItems.ITEMS.register("decor_pool_tile_trim_slab", () -> new BlockItem(block("decor_pool_tile_trim_slab"), new Item.Properties())));
        ITEMS.put("decor_pool_tile_trim_wall", ModItems.ITEMS.register("decor_pool_tile_trim_wall", () -> new BlockItem(block("decor_pool_tile_trim_wall"), new Item.Properties())));
        ITEMS.put("decor_pool_light", ModItems.ITEMS.register("decor_pool_light", () -> new BlockItem(block("decor_pool_light"), new Item.Properties())));
        ITEMS.put("decor_hotel_wall_crimson", ModItems.ITEMS.register("decor_hotel_wall_crimson", () -> new BlockItem(block("decor_hotel_wall_crimson"), new Item.Properties())));
        ITEMS.put("decor_hotel_wall_panelled", ModItems.ITEMS.register("decor_hotel_wall_panelled", () -> new BlockItem(block("decor_hotel_wall_panelled"), new Item.Properties())));
        ITEMS.put("decor_hotel_wall_ruby", ModItems.ITEMS.register("decor_hotel_wall_ruby", () -> new BlockItem(block("decor_hotel_wall_ruby"), new Item.Properties())));
        ITEMS.put("decor_hotel_wall_cream", ModItems.ITEMS.register("decor_hotel_wall_cream", () -> new BlockItem(block("decor_hotel_wall_cream"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_crimson", ModItems.ITEMS.register("decor_hotel_carpet_crimson", () -> new BlockItem(block("decor_hotel_carpet_crimson"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_crimson_thin", ModItems.ITEMS.register("decor_hotel_carpet_crimson_thin", () -> new BlockItem(block("decor_hotel_carpet_crimson_thin"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_navy", ModItems.ITEMS.register("decor_hotel_carpet_navy", () -> new BlockItem(block("decor_hotel_carpet_navy"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_navy_thin", ModItems.ITEMS.register("decor_hotel_carpet_navy_thin", () -> new BlockItem(block("decor_hotel_carpet_navy_thin"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_green", ModItems.ITEMS.register("decor_hotel_carpet_green", () -> new BlockItem(block("decor_hotel_carpet_green"), new Item.Properties())));
        ITEMS.put("decor_hotel_carpet_green_thin", ModItems.ITEMS.register("decor_hotel_carpet_green_thin", () -> new BlockItem(block("decor_hotel_carpet_green_thin"), new Item.Properties())));
        ITEMS.put("decor_hotel_marble", ModItems.ITEMS.register("decor_hotel_marble", () -> new BlockItem(block("decor_hotel_marble"), new Item.Properties())));
        ITEMS.put("decor_hotel_marble_stairs", ModItems.ITEMS.register("decor_hotel_marble_stairs", () -> new BlockItem(block("decor_hotel_marble_stairs"), new Item.Properties())));
        ITEMS.put("decor_hotel_marble_slab", ModItems.ITEMS.register("decor_hotel_marble_slab", () -> new BlockItem(block("decor_hotel_marble_slab"), new Item.Properties())));
        ITEMS.put("decor_hotel_marble_wall", ModItems.ITEMS.register("decor_hotel_marble_wall", () -> new BlockItem(block("decor_hotel_marble_wall"), new Item.Properties())));
        ITEMS.put("decor_walnut_panel", ModItems.ITEMS.register("decor_walnut_panel", () -> new BlockItem(block("decor_walnut_panel"), new Item.Properties())));
        ITEMS.put("decor_walnut_panel_stairs", ModItems.ITEMS.register("decor_walnut_panel_stairs", () -> new BlockItem(block("decor_walnut_panel_stairs"), new Item.Properties())));
        ITEMS.put("decor_walnut_panel_slab", ModItems.ITEMS.register("decor_walnut_panel_slab", () -> new BlockItem(block("decor_walnut_panel_slab"), new Item.Properties())));
        ITEMS.put("decor_boiler_brick", ModItems.ITEMS.register("decor_boiler_brick", () -> new BlockItem(block("decor_boiler_brick"), new Item.Properties())));
        ITEMS.put("decor_boiler_brick_stairs", ModItems.ITEMS.register("decor_boiler_brick_stairs", () -> new BlockItem(block("decor_boiler_brick_stairs"), new Item.Properties())));
        ITEMS.put("decor_boiler_brick_slab", ModItems.ITEMS.register("decor_boiler_brick_slab", () -> new BlockItem(block("decor_boiler_brick_slab"), new Item.Properties())));
        ITEMS.put("decor_boiler_brick_wall", ModItems.ITEMS.register("decor_boiler_brick_wall", () -> new BlockItem(block("decor_boiler_brick_wall"), new Item.Properties())));
        ITEMS.put("decor_riveted_plate", ModItems.ITEMS.register("decor_riveted_plate", () -> new BlockItem(block("decor_riveted_plate"), new Item.Properties())));
        ITEMS.put("decor_riveted_plate_stairs", ModItems.ITEMS.register("decor_riveted_plate_stairs", () -> new BlockItem(block("decor_riveted_plate_stairs"), new Item.Properties())));
        ITEMS.put("decor_riveted_plate_slab", ModItems.ITEMS.register("decor_riveted_plate_slab", () -> new BlockItem(block("decor_riveted_plate_slab"), new Item.Properties())));
        ITEMS.put("decor_catwalk_grate", ModItems.ITEMS.register("decor_catwalk_grate", () -> new BlockItem(block("decor_catwalk_grate"), new Item.Properties())));
        ITEMS.put("decor_parkade_concrete", ModItems.ITEMS.register("decor_parkade_concrete", () -> new BlockItem(block("decor_parkade_concrete"), new Item.Properties())));
        ITEMS.put("decor_parkade_concrete_stairs", ModItems.ITEMS.register("decor_parkade_concrete_stairs", () -> new BlockItem(block("decor_parkade_concrete_stairs"), new Item.Properties())));
        ITEMS.put("decor_parkade_concrete_slab", ModItems.ITEMS.register("decor_parkade_concrete_slab", () -> new BlockItem(block("decor_parkade_concrete_slab"), new Item.Properties())));
        ITEMS.put("decor_parkade_concrete_wall", ModItems.ITEMS.register("decor_parkade_concrete_wall", () -> new BlockItem(block("decor_parkade_concrete_wall"), new Item.Properties())));
        ITEMS.put("decor_hazard_stripe", ModItems.ITEMS.register("decor_hazard_stripe", () -> new BlockItem(block("decor_hazard_stripe"), new Item.Properties())));
        ITEMS.put("decor_hazard_stripe_stairs", ModItems.ITEMS.register("decor_hazard_stripe_stairs", () -> new BlockItem(block("decor_hazard_stripe_stairs"), new Item.Properties())));
        ITEMS.put("decor_hazard_stripe_slab", ModItems.ITEMS.register("decor_hazard_stripe_slab", () -> new BlockItem(block("decor_hazard_stripe_slab"), new Item.Properties())));
        ITEMS.put("decor_sodium_lamp", ModItems.ITEMS.register("decor_sodium_lamp", () -> new BlockItem(block("decor_sodium_lamp"), new Item.Properties())));
        ITEMS.put("decor_library_parquet", ModItems.ITEMS.register("decor_library_parquet", () -> new BlockItem(block("decor_library_parquet"), new Item.Properties())));
        ITEMS.put("decor_library_parquet_stairs", ModItems.ITEMS.register("decor_library_parquet_stairs", () -> new BlockItem(block("decor_library_parquet_stairs"), new Item.Properties())));
        ITEMS.put("decor_library_parquet_slab", ModItems.ITEMS.register("decor_library_parquet_slab", () -> new BlockItem(block("decor_library_parquet_slab"), new Item.Properties())));
        ITEMS.put("decor_panelled_bookcase", ModItems.ITEMS.register("decor_panelled_bookcase", () -> new BlockItem(block("decor_panelled_bookcase"), new Item.Properties())));
        ITEMS.put("decor_linoleum", ModItems.ITEMS.register("decor_linoleum", () -> new BlockItem(block("decor_linoleum"), new Item.Properties())));
        ITEMS.put("decor_linoleum_stairs", ModItems.ITEMS.register("decor_linoleum_stairs", () -> new BlockItem(block("decor_linoleum_stairs"), new Item.Properties())));
        ITEMS.put("decor_linoleum_slab", ModItems.ITEMS.register("decor_linoleum_slab", () -> new BlockItem(block("decor_linoleum_slab"), new Item.Properties())));
        ITEMS.put("decor_chalkboard_panel", ModItems.ITEMS.register("decor_chalkboard_panel", () -> new BlockItem(block("decor_chalkboard_panel"), new Item.Properties())));
        ITEMS.put("decor_blue_locker_front", ModItems.ITEMS.register("decor_blue_locker_front", () -> new BlockItem(block("decor_blue_locker_front"), new Item.Properties())));
        ITEMS.put("decor_red_locker_front", ModItems.ITEMS.register("decor_red_locker_front", () -> new BlockItem(block("decor_red_locker_front"), new Item.Properties())));
        ITEMS.put("decor_green_locker_front", ModItems.ITEMS.register("decor_green_locker_front", () -> new BlockItem(block("decor_green_locker_front"), new Item.Properties())));
        ITEMS.put("decor_grey_locker_front", ModItems.ITEMS.register("decor_grey_locker_front", () -> new BlockItem(block("decor_grey_locker_front"), new Item.Properties())));
        ITEMS.put("decor_mall_tile", ModItems.ITEMS.register("decor_mall_tile", () -> new BlockItem(block("decor_mall_tile"), new Item.Properties())));
        ITEMS.put("decor_mall_tile_stairs", ModItems.ITEMS.register("decor_mall_tile_stairs", () -> new BlockItem(block("decor_mall_tile_stairs"), new Item.Properties())));
        ITEMS.put("decor_mall_tile_slab", ModItems.ITEMS.register("decor_mall_tile_slab", () -> new BlockItem(block("decor_mall_tile_slab"), new Item.Properties())));
        ITEMS.put("decor_mall_tile_wall", ModItems.ITEMS.register("decor_mall_tile_wall", () -> new BlockItem(block("decor_mall_tile_wall"), new Item.Properties())));
        ITEMS.put("decor_shopfront_glass", ModItems.ITEMS.register("decor_shopfront_glass", () -> new BlockItem(block("decor_shopfront_glass"), new Item.Properties())));
        ITEMS.put("decor_shopfront_glass_pane", ModItems.ITEMS.register("decor_shopfront_glass_pane", () -> new BlockItem(block("decor_shopfront_glass_pane"), new Item.Properties())));
        ITEMS.put("decor_stained_ceiling_tile", ModItems.ITEMS.register("decor_stained_ceiling_tile", () -> new BlockItem(block("decor_stained_ceiling_tile"), new Item.Properties())));
        ITEMS.put("decor_damp_office_carpet", ModItems.ITEMS.register("decor_damp_office_carpet", () -> new BlockItem(block("decor_damp_office_carpet"), new Item.Properties())));
        ITEMS.put("decor_peeled_wallpaper", ModItems.ITEMS.register("decor_peeled_wallpaper", () -> new BlockItem(block("decor_peeled_wallpaper"), new Item.Properties())));
        ITEMS.put("decor_grimy_pool_tile", ModItems.ITEMS.register("decor_grimy_pool_tile", () -> new BlockItem(block("decor_grimy_pool_tile"), new Item.Properties())));
        ITEMS.put("decor_crumbling_boiler_brick", ModItems.ITEMS.register("decor_crumbling_boiler_brick", () -> new BlockItem(block("decor_crumbling_boiler_brick"), new Item.Properties())));
        ITEMS.put("decor_oil_stained_concrete", ModItems.ITEMS.register("decor_oil_stained_concrete", () -> new BlockItem(block("decor_oil_stained_concrete"), new Item.Properties())));
    }

    public static Block block(String id) {
        return BLOCKS.get(id).get();
    }

    private static void put(RegistryObject<? extends Block> block) {
        BLOCKS.put(block.getId().getPath(), block);
    }

    private static BlockBehaviour.Properties props(MapColor colour, SoundType sound, float hardness, float resistance, boolean tool) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(colour).sound(sound).strength(hardness, resistance);
        return tool ? p.requiresCorrectToolForDrops() : p;
    }
}
