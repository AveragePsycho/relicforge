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
import net.minecraft.world.phys.shapes.Shapes;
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
    /** v3 (Jams V2/V3 A): hall pieces, fill and traps. */
    public static RegistryObject<Block> TOWERING_CAP, STIPE_PILLAR, CAP_STAND, LANTERNS, VEIL, MOUND, TRIPSTRAND, SPORE_MINE, SNARE_MAT, CRIER_CAP;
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
        TOWERING_CAP = put("towering_cap", ModBlocks.BLOCKS.register("bloom_towering_cap", () -> new StackedGrowthBlock(
                soft(MapColor.TERRACOTTA_RED, SoundType.WART_BLOCK).strength(0.6f), false, true,
                Shapes.or(Block.box(2, 0, 2, 14, 2, 14), Block.box(6, 0, 6, 10, 16, 10)),
                Shapes.or(Block.box(6, 0, 6, 10, 16, 10), Block.box(4, 6, 4, 12, 10, 12)),
                Shapes.or(Block.box(6, 0, 6, 10, 6, 10), Block.box(0, 6, 0, 16, 14, 16))).length(3)));
        STIPE_PILLAR = put("stipe_pillar", ModBlocks.BLOCKS.register("bloom_stipe_pillar", () -> new StackedGrowthBlock(
                soft(MapColor.TERRACOTTA_WHITE, SoundType.WART_BLOCK).strength(0.8f), false, true,
                Shapes.or(Block.box(0, 0, 0, 16, 4, 16), Block.box(4, 0, 4, 12, 16, 12)),
                Block.box(4, 0, 4, 12, 16, 12),
                Shapes.or(Block.box(4, 0, 4, 12, 16, 12), Block.box(0, 12, 0, 16, 16, 16))).length(0)));
        CAP_STAND = put("cap_stand", ModBlocks.BLOCKS.register("bloom_cap_stand", () -> new StackedGrowthBlock(
                soft(MapColor.TERRACOTTA_RED, SoundType.FUNGUS).noCollission(), false, false,
                Block.box(1, 0, 1, 15, 16, 15), Block.box(1, 0, 1, 15, 16, 15), Block.box(0, 0, 0, 16, 12, 16))));
        LANTERNS = put("lanterns", ModBlocks.BLOCKS.register("bloom_lanterns", () -> new LanternsBlock(
                soft(MapColor.TERRACOTTA_WHITE, SoundType.SHROOMLIGHT).noCollission().lightLevel(st -> 6))));
        VEIL = put("veil", ModBlocks.BLOCKS.register("bloom_veil", () -> new VeilBlock(
                soft(MapColor.SAND, SoundType.CAVE_VINES).noCollission())));
        MOUND = put("mound", ModBlocks.BLOCKS.register("bloom_mound", () -> new FacingGrowthBlock(
                soft(MapColor.COLOR_GREEN, SoundType.MOSS), net.minecraft.core.Direction.DOWN, Block.box(1, 0, 1, 15, 7, 15), true)));
        TRIPSTRAND = put("tripstrand", ModBlocks.BLOCKS.register("bloom_tripstrand", () -> new TripstrandBlock(
                soft(MapColor.COLOR_GREEN, SoundType.CAVE_VINES).noCollission())));
        SPORE_MINE = put("spore_mine", ModBlocks.BLOCKS.register("bloom_spore_mine", () -> new SporeMineBlock(
                soft(MapColor.COLOR_GREEN, SoundType.MOSS).noCollission())));
        SNARE_MAT = put("snare_mat", ModBlocks.BLOCKS.register("bloom_snare_mat", () -> new SnareMatBlock(
                soft(MapColor.COLOR_GREEN, SoundType.ROOTS).noCollission())));
        CRIER_CAP = put("crier_cap", ModBlocks.BLOCKS.register("bloom_crier_cap", () -> new CrierCapBlock(
                soft(MapColor.SAND, SoundType.HONEY_BLOCK).noCollission())));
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
        for (String id : new String[]{"towering_cap", "stipe_pillar", "cap_stand", "lanterns", "veil", "mound", "tripstrand", "spore_mine", "snare_mat", "crier_cap"}) {
            RegistryObject<Block> b = BLOCKS.get(id);
            ITEMS.put(id, ModItems.ITEMS.register("bloom_" + id, () -> new BlockItem(b.get(), new Item.Properties())));
        }
    }
}
