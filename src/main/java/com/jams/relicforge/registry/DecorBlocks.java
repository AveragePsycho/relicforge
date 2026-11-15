package com.jams.relicforge.registry;

import com.jams.relicforge.block.decor.DecorPanelBlock;
import com.jams.relicforge.block.decor.LightPanelBlock;
import com.jams.relicforge.block.decor.PoolLightBlock;
import com.jams.relicforge.block.decor.SwatchItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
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
        put(ModBlocks.BLOCKS.register("decor_seared_brick", () -> new Block(props(MapColor.TERRACOTTA_BROWN, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_stairs", () -> new StairBlock(() -> block("decor_seared_brick").defaultBlockState(), props(MapColor.TERRACOTTA_BROWN, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_BROWN, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_brick_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_BROWN, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick", () -> new Block(props(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_stairs", () -> new StairBlock(() -> block("decor_sooted_seared_brick").defaultBlockState(), props(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_sooted_seared_brick_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE_BRICKS, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile", () -> new Block(props(MapColor.TERRACOTTA_GRAY, SoundType.DEEPSLATE_TILES, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_stairs", () -> new StairBlock(() -> block("decor_seared_tile").defaultBlockState(), props(MapColor.TERRACOTTA_GRAY, SoundType.DEEPSLATE_TILES, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_slab", () -> new SlabBlock(props(MapColor.TERRACOTTA_GRAY, SoundType.DEEPSLATE_TILES, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_seared_tile_wall", () -> new WallBlock(props(MapColor.TERRACOTTA_GRAY, SoundType.DEEPSLATE_TILES, 2.0f, 6.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_yellowed_wallpaper", () -> new DecorPanelBlock(props(MapColor.COLOR_YELLOW, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_yellowed_lattice_wallpaper", () -> new DecorPanelBlock(props(MapColor.COLOR_YELLOW, SoundType.WOOD, 1.5f, 3.0f, false))));
        put(ModBlocks.BLOCKS.register("decor_office_carpet", () -> new Block(props(MapColor.COLOR_BROWN, SoundType.WOOL, 0.8f, 0.8f, false))));
        put(ModBlocks.BLOCKS.register("decor_office_carpet_thin", () -> new CarpetBlock(props(MapColor.COLOR_BROWN, SoundType.WOOL, 0.1f, 0.1f, false))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile", () -> new Block(props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_stairs", () -> new StairBlock(() -> block("decor_ceiling_tile").defaultBlockState(), props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_slab", () -> new SlabBlock(props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
        put(ModBlocks.BLOCKS.register("decor_ceiling_tile_wall", () -> new WallBlock(props(MapColor.SAND, SoundType.STONE, 1.0f, 3.0f, true))));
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
    }

    static void items() {
        SWATCHES.put("lobby", ModItems.ITEMS.register("swatch_lobby", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
        SWATCHES.put("pool_rooms", ModItems.ITEMS.register("swatch_pool_rooms", () -> new SwatchItem(new Item.Properties().stacksTo(16))));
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
    }

    public static Block block(String id) {
        return BLOCKS.get(id).get();
    }

    private static void put(RegistryObject<? extends Block> block) {
        BLOCKS.put(block.getId().getPath(), block);
    }

    // TODO(plan 07): the workshop's own block sound sets, when they land, in place of the nearest vanilla ones.
    private static BlockBehaviour.Properties props(MapColor colour, SoundType sound, float hardness, float resistance, boolean tool) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(colour).sound(sound).strength(hardness, resistance);
        return tool ? p.requiresCorrectToolForDrops() : p;
    }
}
