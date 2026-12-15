package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Bloom's growth blocks (outbreak thread G; models tools/gen_bloom_blocks.py). Soft, quick to break, burn, drop
 * nothing, take no spawns. Everything but the stalk and the nest is walk-through.
 */
public final class BloomBlocks {
    private BloomBlocks() {}

    public static RegistryObject<Block> FILM, BRACKET, CAPS, CURTAIN, SAC, PUFFBALL, STALK, GILLS, NEST;
    /** Growth id (without {@code bloom_}) to its item, in the creative tab's order. */
    public static final Map<String, RegistryObject<Item>> ITEMS = new LinkedHashMap<>();
    static final Map<String, RegistryObject<Block>> BLOCKS = new LinkedHashMap<>();

    private static BlockBehaviour.Properties soft(MapColor colour, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(colour).sound(sound).strength(0.2f).noOcclusion().noLootTable()
                .pushReaction(PushReaction.DESTROY).ignitedByLava().isValidSpawn((s, l, p, e) -> false);
    }

    /** Called from ModBlocks' static block. */
    public static void blocks() {
        FILM = put("film", ModBlocks.BLOCKS.register("bloom_film", () -> new BloomFilmBlock(
                soft(MapColor.COLOR_GREEN, SoundType.GLOW_LICHEN).noCollission().replaceable())));
        BRACKET = put("bracket", ModBlocks.BLOCKS.register("bloom_bracket", () -> new BracketBlock(
                soft(MapColor.TERRACOTTA_RED, SoundType.FUNGUS).noCollission(), false)));
        CAPS = put("caps", ModBlocks.BLOCKS.register("bloom_caps", () -> new CapsBlock(
                soft(MapColor.TERRACOTTA_RED, SoundType.FUNGUS).noCollission())));
        CURTAIN = put("curtain", ModBlocks.BLOCKS.register("bloom_curtain", () -> new CurtainBlock(
                soft(MapColor.COLOR_GREEN, SoundType.CAVE_VINES).noCollission())));
        SAC = put("sac", ModBlocks.BLOCKS.register("bloom_sac", () -> new SacBlock(
                soft(MapColor.SAND, SoundType.HONEY_BLOCK))));
        PUFFBALL = put("puffball", ModBlocks.BLOCKS.register("bloom_puffball", () -> new PuffballBlock(
                soft(MapColor.SAND, SoundType.FUNGUS).noCollission())));
        STALK = put("stalk", ModBlocks.BLOCKS.register("bloom_stalk", () -> new StalkBlock(
                soft(MapColor.TERRACOTTA_BROWN, SoundType.WART_BLOCK).strength(0.6f))));
        GILLS = put("gills", ModBlocks.BLOCKS.register("bloom_gills", () -> new BracketBlock(
                soft(MapColor.TERRACOTTA_WHITE, SoundType.SHROOMLIGHT).noCollission().lightLevel(s -> 3), true)));
        NEST = put("nest", ModBlocks.BLOCKS.register("bloom_nest", () -> new NestBlock(
                soft(MapColor.COLOR_GREEN, SoundType.MOSS))));
    }

    /** Whether {@code s} is one of the Bloom's growth blocks. */
    public static boolean isGrowth(net.minecraft.world.level.block.state.BlockState s) {
        return s.getBlock() instanceof GrowthBlock || s.getBlock() instanceof BloomFilmBlock;
    }

    private static RegistryObject<Block> put(String id, RegistryObject<Block> b) {
        BLOCKS.put(id, b);
        return b;
    }

    /** Called from ModItems' static block. */
    public static void items() {
        ITEMS.put("film", ModItems.ITEMS.register("bloom_film", () -> new BlockItem(FILM.get(), new Item.Properties())));
        ITEMS.put("bracket", ModItems.ITEMS.register("bloom_bracket", () -> new BlockItem(BRACKET.get(), new Item.Properties())));
        ITEMS.put("caps", ModItems.ITEMS.register("bloom_caps", () -> new BlockItem(CAPS.get(), new Item.Properties())));
        ITEMS.put("curtain", ModItems.ITEMS.register("bloom_curtain", () -> new BlockItem(CURTAIN.get(), new Item.Properties())));
        ITEMS.put("sac", ModItems.ITEMS.register("bloom_sac", () -> new BlockItem(SAC.get(), new Item.Properties())));
        ITEMS.put("puffball", ModItems.ITEMS.register("bloom_puffball", () -> new BlockItem(PUFFBALL.get(), new Item.Properties())));
        ITEMS.put("stalk", ModItems.ITEMS.register("bloom_stalk", () -> new BlockItem(STALK.get(), new Item.Properties())));
        ITEMS.put("gills", ModItems.ITEMS.register("bloom_gills", () -> new BlockItem(GILLS.get(), new Item.Properties())));
        ITEMS.put("nest", ModItems.ITEMS.register("bloom_nest", () -> new BlockItem(NEST.get(), new Item.Properties())));
    }
}
