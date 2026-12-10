package com.jams.relicforge.registry;

import com.jams.relicforge.block.forge.StationPartBlock;
import com.jams.relicforge.block.living.LivingPartBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * rf765: every station part's own block (written by tools/gen_station_parts.py; edit the generator, not this file).
 * A part block counts as its part at any station that takes that part ({@link com.jams.relicforge.workshop.Stations}).
 */
public final class StationPartBlocks {
    private StationPartBlocks() {}

    /** Part id to its block, in the generator's order. */
    public static final Map<String, RegistryObject<StationPartBlock>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<BlockItem>> ITEMS = new LinkedHashMap<>();

    static void blocks() {
        part("horn", "anvil_horn", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{3, 0, 6, 13, 2, 16}, {4, 2, 7, 12, 6, 15}, {4.5, 6, 7.5, 11.5, 7, 14.5}, {5, 7, 8, 11, 12, 15}, {5.5, 7.5, 4.5, 10.5, 11.5, 8}, {6, 8, 2, 10, 11, 4.5}, {7, 9, 0, 9, 10.5, 2}});
        part("hardy", "hardy_tool", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{3, 0, 3, 13, 9, 13}, {2.5, 9, 2.5, 13.5, 10.5, 13.5}, {7, 10.5, 7, 9, 12.5, 9}, {5, 12.5, 6.5, 11, 14, 9.5}, {6, 14, 7, 10, 15, 9}});
        part("brazier", "forge_brazier", SoundType.METAL, MapColor.METAL, 14, false, new double[][]{{3, 0, 3, 4.5, 5, 4.5}, {11.5, 0, 3, 13, 5, 4.5}, {7, 0, 11.5, 9, 5, 13}, {2, 5, 2, 14, 6, 14}, {1.5, 6, 1.5, 14.5, 9, 2.5}, {1.5, 6, 13.5, 14.5, 9, 14.5}, {1.5, 6, 2.5, 2.5, 9, 13.5}, {13.5, 6, 2.5, 14.5, 9, 13.5}, {2.5, 6, 2.5, 13.5, 8, 13.5}, {5, 8, 5, 8, 9, 8}, {8.5, 8, 7.5, 11, 9.5, 10.5}});
        part("slack_tub", "slack_tub", SoundType.WOOD, MapColor.WOOD, 0, false, new double[][]{{2, 0, 2, 14, 1, 14}, {2, 1, 2, 14, 11, 3}, {2, 1, 13, 14, 11, 14}, {2, 1, 3, 3, 11, 13}, {13, 1, 3, 14, 11, 13}, {2, 2, 2, 14, 3, 14}, {2, 8, 2, 14, 9, 14}, {3, 1, 3, 13, 9.5, 13}, {1, 6, 6.5, 2, 9, 9.5}, {14, 6, 6.5, 15, 9, 9.5}});
        part("oil_cask", "oil_cask", SoundType.WOOD, MapColor.WOOD, 0, false, new double[][]{{2, 0, 3, 4, 3.5, 13}, {12, 0, 3, 14, 3.5, 13}, {1, 4, 4, 15, 13, 12}, {1, 3, 5, 15, 14, 11}, {2.5, 3, 4, 4, 14, 12}, {12, 3, 4, 13.5, 14, 12}, {7, 7, 3, 9, 8.5, 4}, {7.5, 5.5, 3, 8.5, 7, 4}, {6, 13, 7, 10, 14.5, 9}});
        part("ice_chest", "ice_chest", SoundType.WOOD, MapColor.ICE, 0, false, new double[][]{{1, 0, 2, 15, 1, 14}, {1, 1, 2, 15, 9, 3}, {1, 1, 13, 15, 9, 14}, {1, 1, 3, 2, 9, 13}, {14, 1, 3, 15, 9, 13}, {2, 1, 3, 14, 7.5, 13}, {2, 8, 3, 6.5, 11, 7.5}, {7, 8, 4, 11, 10, 8}, {9, 8, 8.5, 13.5, 11.5, 12.5}, {3, 8, 8.5, 8, 9.5, 12.5}, {1, 0, 2, 2, 9, 3}, {14, 0, 2, 15, 9, 3}, {1, 0, 13, 2, 9, 14}, {14, 0, 13, 15, 9, 14}, {1, 9, 14, 15, 15, 15.5}, {0, 4, 6.5, 1, 6, 9.5}, {15, 4, 6.5, 16, 6, 9.5}});
        part("hoist", "quench_hoist", SoundType.WOOD, MapColor.WOOD, 0, true, new double[][]{{4, 0, 10, 12, 1.5, 16}, {6, 1.5, 12, 10, 16, 16}, {7, 13.5, 1, 9, 15.5, 12}, {7, 12, 2, 9, 13.5, 4.5}, {7.5, 10.5, 3, 8.5, 12, 4}, {7.5, 9, 3, 8.5, 10.5, 3.5}, {6.5, 7.5, 3, 9.5, 8.5, 4}, {6.5, 6, 3, 7.5, 7.5, 4}});
        part("wheel", "grinding_wheel", SoundType.STONE, MapColor.STONE, 0, true, new double[][]{{0.5, 0, 4, 15.5, 2, 12}, {1, 2, 6, 3.5, 11, 10}, {12.5, 2, 6, 15, 11, 10}, {0.5, 9, 7, 15.5, 10, 9}, {5.5, 3, 5.5, 10.5, 16, 10.5}, {5.5, 7, 1.5, 10.5, 12, 14.5}, {5.5, 4, 2.5, 10.5, 15, 13.5}, {5, 9, 7, 11, 10, 9}});
        part("treadle", "treadle", SoundType.WOOD, MapColor.WOOD, 0, true, new double[][]{{1, 0, 1, 15, 1, 15}, {2, 1, 2, 4, 3, 4}, {12, 1, 2, 14, 3, 4}, {7.5, 5, 12.5, 8.5, 14, 13.5}, {7, 12, 12, 9, 16, 14}});
        part("drip_cooler", "drip_cooler", ModSoundTypes.GLASSWARE, MapColor.COLOR_ORANGE, 0, true, new double[][]{{3, 0, 3, 4, 8, 4}, {12, 0, 3, 13, 8, 4}, {3, 0, 12, 4, 8, 13}, {12, 0, 12, 13, 8, 13}, {3, 8, 3, 13, 9, 13}, {3, 9, 3, 13, 15, 4}, {3, 9, 12, 13, 15, 13}, {3, 9, 4, 4, 15, 12}, {12, 9, 4, 13, 15, 12}, {4, 9, 4, 12, 13.5, 12}, {3, 14, 3, 13, 15, 4}, {3, 14, 12, 13, 15, 13}, {3, 14, 4, 4, 15, 12}, {12, 14, 4, 13, 15, 12}, {7, 9, 0.5, 9, 10.5, 3}, {7, 8, 0.5, 9, 9, 2}, {5, 0, 0, 11, 1, 3}});
        part("water_wheel", "water_wheel", SoundType.WOOD, MapColor.WOOD, 0, true, new double[][]{{5, 13, 6.5, 11, 15, 9.5}, {5, 1, 6.5, 11, 3, 9.5}, {1, 5, 6.5, 3, 11, 9.5}, {13, 5, 6.5, 15, 11, 9.5}, {6.5, 15, 5, 9.5, 16, 11}, {6.5, 0, 5, 9.5, 1, 11}, {0, 6.5, 5, 1, 9.5, 11}, {15, 6.5, 5, 16, 9.5, 11}, {7, 3, 7, 9, 13, 9}, {3, 7, 7, 13, 9, 9}, {6, 6, 5.5, 10, 10, 10.5}, {7, 7, 0, 9, 9, 16}});
        part("stake_flat", "flat_stake", SoundType.ANVIL, MapColor.METAL, 0, false, new double[][]{{4, 0, 4, 12, 6, 12}, {3.5, 0, 3.5, 12.5, 1, 12.5}, {7, 6, 7, 9, 11, 9}, {6, 10, 6, 10, 11, 10}, {3, 11, 3, 13, 12.5, 13}});
        part("stake_dome", "dome_stake", SoundType.ANVIL, MapColor.METAL, 0, false, new double[][]{{4, 0, 4, 12, 6, 12}, {3.5, 0, 3.5, 12.5, 1, 12.5}, {7, 6, 7, 9, 11, 9}, {4, 11, 4, 12, 12.5, 12}, {5, 12.5, 5, 11, 14, 11}, {6, 14, 6, 10, 14.5, 10}});
        part("stake_edge", "edge_stake", SoundType.ANVIL, MapColor.METAL, 0, false, new double[][]{{4, 0, 4, 12, 6, 12}, {3.5, 0, 3.5, 12.5, 1, 12.5}, {7, 6, 7, 9, 11, 9}, {2, 11, 6, 14, 12.5, 10}, {2, 12.5, 7, 14, 13.5, 9}});
        part("rivet_set", "rivet_set", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{1, 0, 3, 15, 5, 13}, {1.5, 5, 3.5, 9.5, 6, 12.5}, {10.5, 5, 4, 14.5, 7, 12}, {11, 6.5, 4.5, 14, 7.5, 11.5}, {3, 6, 8.5, 4, 13, 9.5}, {3, 12, 8, 4, 13, 10}, {5, 6, 9, 12, 7, 10}, {11, 6, 8, 13, 8.5, 11}});
        part("counterweight", "counterweight", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{2.5, 0, 5.5, 13.5, 3, 10.5}, {5.5, 0, 2.5, 10.5, 3, 13.5}, {3.5, 0, 3.5, 12.5, 3, 12.5}, {3.5, 3, 6, 12.5, 5.5, 10}, {6, 3, 3.5, 10, 5.5, 12.5}, {4.5, 3, 4.5, 11.5, 5.5, 11.5}, {4.5, 5.5, 6.5, 11.5, 7.5, 9.5}, {6.5, 5.5, 4.5, 9.5, 7.5, 11.5}, {5.5, 5.5, 5.5, 10.5, 7.5, 10.5}, {7, 7.5, 7, 9, 10, 9}, {6, 10, 7.5, 10, 11, 8.5}, {6, 11, 7.5, 7, 13, 8.5}, {9, 11, 7.5, 10, 13, 8.5}, {6, 13, 7.5, 10, 14, 8.5}});
        part("lantern", "beam_lantern", SoundType.METAL, MapColor.METAL, 15, false, new double[][]{{5, 0, 5, 11, 1, 11}, {7.5, 1, 11, 8.5, 15, 12}, {7, 0.5, 10.5, 9, 2, 12.5}, {7.5, 14, 4, 8.5, 15, 11}, {5.5, 5.5, 4.5, 10.5, 6.5, 9.5}, {5.5, 11, 4.5, 10.5, 12, 9.5}, {5.5, 6.5, 4.5, 6, 11, 5}, {10, 6.5, 4.5, 10.5, 11, 5}, {5.5, 6.5, 9, 6, 11, 9.5}, {10, 6.5, 9, 10.5, 11, 9.5}, {6, 6.5, 5, 10, 11, 9}, {7, 6.5, 6, 9, 9.5, 8}});
        part("tool_rest", "tool_rest", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{3, 0, 3, 13, 3, 13}, {2, 0, 6, 14, 1.5, 10}, {7, 3, 7, 9, 10, 9}, {6.5, 4, 6.5, 9.5, 5, 9.5}, {9.5, 4, 7.5, 12, 5, 8.5}, {1, 10, 7, 15, 11.5, 9}, {2, 11.5, 6, 10, 12, 7}, {10, 11.5, 6, 14, 12.5, 7}});
        part("flywheel", "flywheel", SoundType.METAL, MapColor.METAL, 0, true, new double[][]{{1, 0, 4, 15, 2, 12}, {1, 2, 6.5, 3, 9.5, 9.5}, {0.5, 8, 7, 10, 9.5, 9}, {5.5, 14, 9.5, 10.5, 15, 12}, {5.5, 2, 9.5, 10.5, 4, 12}, {1.5, 6, 9.5, 3, 11, 12}, {13, 6, 9.5, 14.5, 11, 12}, {7, 4, 10, 9, 14, 11.5}, {3, 8, 10, 13, 9.5, 11.5}, {6.5, 7, 9.5, 9.5, 10, 12.5}});
        part("spool_rack", "spool_rack", SoundType.WOOD, MapColor.WOOL, 0, false, new double[][]{{1, 0, 3, 15, 1, 13}, {1, 1, 11, 15, 15, 13}, {1, 7, 4, 15, 8, 11}, {2, 1, 5, 5, 2, 8}, {2.5, 2, 5.5, 4.5, 4, 7.5}, {2, 4, 5, 5, 5, 8}, {6.5, 1, 5, 9.5, 2, 8}, {7, 2, 5.5, 9, 4, 7.5}, {6.5, 4, 5, 9.5, 5, 8}, {11, 1, 5, 14, 2, 8}, {11.5, 2, 5.5, 13.5, 4, 7.5}, {11, 4, 5, 14, 5, 8}, {3.5, 8, 6, 6.5, 9, 9}, {4, 9, 6.5, 6, 11, 8.5}, {3.5, 11, 6, 6.5, 12, 9}, {9, 8, 6, 12, 9, 9}, {9.5, 9, 6.5, 11.5, 11, 8.5}, {9, 11, 6, 12, 12, 9}, {7.5, 14, 6, 8.5, 15, 11}});
        part("loom", "frame_loom", SoundType.WOOD, MapColor.WOOD, 0, true, new double[][]{{1, 0, 3, 15, 1.5, 13}, {1, 1.5, 9, 3, 15, 11}, {13, 1.5, 9, 15, 15, 11}, {1, 13, 8.5, 15, 15, 11.5}, {1, 3, 8.5, 15, 5, 11.5}, {3, 5, 9.5, 13, 7.5, 10.5}, {2.5, 9, 7.5, 13.5, 10, 9}, {4, 3.5, 3, 12, 4.5, 6}, {6, 4.5, 3.5, 10, 5, 5.5}});
        part("vise", "bench_vise", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{3, 0, 4, 13, 2, 12}, {5, 2, 5, 11, 7, 11}, {3, 7, 6, 7, 13, 10}, {9, 7, 6, 13, 13, 10}, {7, 7, 6.5, 9, 10, 9.5}, {0, 9.5, 7.5, 3, 10.5, 8.5}, {0, 6.5, 7.5, 1, 13.5, 8.5}, {0, 6, 7, 1.5, 7, 9}, {0, 13, 7, 1.5, 14, 9}});
        part("strain_gauge", "strain_gauge", SoundType.METAL, MapColor.METAL, 0, false, new double[][]{{4, 0, 5, 12, 2, 11}, {7, 2, 7, 9, 6, 9}, {3.5, 6, 6.5, 12.5, 15, 9.5}, {4, 15, 7, 12, 16, 9}});
        part("parts_rack", "parts_rack", SoundType.WOOD, MapColor.WOOD, 0, false, new double[][]{{1, 0, 12, 15, 16, 14}, {1, 0, 10, 15, 1.5, 14}, {2.5, 13, 9, 3.5, 14, 12}, {7.5, 13, 9, 8.5, 14, 12}, {12.5, 13, 9, 13.5, 14, 12}, {2.5, 6, 9, 3.5, 7, 12}, {12.5, 6, 9, 13.5, 7, 12}, {7.5, 6, 9, 8.5, 7, 12}, {1, 15, 11, 15, 16, 12}});
        part("test_butt", "test_butt", SoundType.WOOL, MapColor.WOOD, 0, false, new double[][]{{1, 0, 4, 15, 4, 12}, {2, 4, 4.5, 14, 8, 11.5}, {1.5, 8, 5, 14.5, 12, 11}, {3, 12, 5.5, 13, 15, 10.5}});
        part("rune_lamp", "rune_lamp", SoundType.GLASS, MapColor.COLOR_CYAN, 13, false, new double[][]{{5, 0, 5, 11, 1, 11}, {7, 1, 7, 9, 3, 9}, {5.5, 3, 5.5, 10.5, 10, 10.5}, {5, 3, 5, 11, 10, 11}, {5, 10, 5, 11, 11, 11}, {7.5, 11, 7.5, 8.5, 13, 8.5}});
        part("candles", "font_candles", SoundType.CANDLE, MapColor.STONE, 12, false, new double[][]{{1.5, 0, 5.5, 14.5, 1.5, 10.5}, {5.5, 0, 1.5, 10.5, 1.5, 14.5}, {2.5, 0, 2.5, 13.5, 1.5, 13.5}, {3, 1.5, 3, 6, 9.5, 6}, {3, 9, 3, 6, 10, 6}, {9.5, 1.5, 3.5, 12.5, 7, 6.5}, {9, 7, 3, 13, 7.5, 7}, {5.5, 1.5, 9.5, 8.5, 12, 12.5}, {5, 12, 9, 9, 12.5, 13}, {10.5, 1.5, 9.5, 12.5, 4.5, 11.5}, {10, 4, 9, 13, 5, 12}});
        part("soul_lantern", "font_lantern", SoundType.METAL, MapColor.METAL, 10, false, new double[][]{{5, 0, 5, 11, 1, 11}, {7.5, 1, 11, 8.5, 15, 12}, {7, 0.5, 10.5, 9, 2, 12.5}, {7.5, 14, 4, 8.5, 15, 11}, {5.5, 5.5, 4.5, 10.5, 6.5, 9.5}, {5.5, 11, 4.5, 10.5, 12, 9.5}, {5.5, 6.5, 4.5, 6, 11, 5}, {10, 6.5, 4.5, 10.5, 11, 5}, {5.5, 6.5, 9, 6, 11, 9.5}, {10, 6.5, 9, 10.5, 11, 9.5}, {6, 6.5, 5, 10, 11, 9}, {7, 6.5, 6, 9, 9.5, 8}});
        part("loupe", "loupe_stand", ModSoundTypes.BRASSWARE, MapColor.COLOR_YELLOW, 0, false, new double[][]{{4, 0, 8.5, 12, 1.5, 11.5}, {6.5, 0, 6, 9.5, 1.5, 14}, {5, 0, 7, 11, 1.5, 13}, {7.5, 1.5, 9.5, 8.5, 11, 10.5}, {7, 11, 9, 9, 12.5, 11}, {7.5, 11, 4, 8.5, 12, 9}, {7.5, 10.5, 3, 8.5, 11, 4}, {4.5, 9.5, 3, 11.5, 10.5, 4}, {4.5, 3.5, 3, 11.5, 4.5, 4}, {4.5, 4.5, 3, 5.5, 9.5, 4}, {10.5, 4.5, 3, 11.5, 9.5, 4}});
        part("cleaving_block", "cleaving_block", SoundType.STONE, MapColor.QUARTZ, 0, false, new double[][]{{2, 0, 2, 14, 7, 14}, {1.5, 7, 1.5, 14.5, 8, 14.5}, {4.5, 8, 4, 11.5, 9, 9.5}, {4.5, 9, 4, 5, 10, 9.5}, {6, 9, 5, 9, 11, 8}, {9, 9, 6, 10.5, 10, 8.5}, {7, 11, 6, 8, 14, 7}, {7, 13.5, 6, 8.5, 15, 7}, {2, 8, 10.5, 9, 9.5, 12}, {9, 8, 9.5, 12.5, 11, 13}});
        part("iron_lap", "iron_lap", SoundType.METAL, MapColor.METAL, 0, true, new double[][]{{2, 0, 2, 14, 5, 14}, {2.5, 5, 2.5, 13.5, 6, 13.5}, {1.5, 6, 5.5, 14.5, 7.5, 10.5}, {5.5, 6, 1.5, 10.5, 7.5, 14.5}, {2.5, 6, 2.5, 13.5, 7.5, 13.5}, {7, 7.5, 7, 9, 8.5, 9}, {14, 2, 7, 15.5, 3, 9}, {15, 3, 7.5, 16, 7, 8.5}, {14.5, 6, 7, 16, 7.5, 9}});
        part("felt_buff", "felt_buff", SoundType.WOOL, MapColor.WOOL, 0, true, new double[][]{{2, 0, 2, 14, 5, 14}, {2.5, 5, 2.5, 13.5, 6, 13.5}, {2, 6, 5.5, 14, 7, 10.5}, {5.5, 6, 2, 10.5, 7, 14}, {3, 6, 3, 13, 7, 13}, {2.5, 7, 5.5, 13.5, 9, 10.5}, {5.5, 7, 2.5, 10.5, 9, 13.5}, {3.5, 7.5, 3.5, 12.5, 9, 12.5}, {7, 9, 7, 9, 10, 9}, {14, 3, 10.5, 16, 4, 14.5}, {14, 4, 11, 16, 5, 14}});
        part("angle_plate", "angle_plate", SoundType.METAL, MapColor.COLOR_YELLOW, 0, false, new double[][]{{2, 0, 4, 14, 2, 12}, {2, 2, 7, 14, 5, 9}, {3.5, 5, 7, 12.5, 7, 9}, {5.5, 7, 7, 10.5, 8, 9}, {7, 1.5, 5.5, 9, 3.5, 7.5}});
        part("draw_plate", "draw_plate", ModSoundTypes.BRASSWARE, MapColor.METAL, 0, true, new double[][]{{1, 0, 4, 4, 4, 12}, {12, 0, 4, 15, 4, 12}, {1, 4, 6.5, 15, 15, 9.5}, {1, 15, 6, 15, 16, 10}});
        part("annealing_furnace", "annealing_furnace", SoundType.STONE, MapColor.COLOR_RED, 9, false, new double[][]{{1, 0, 2, 15, 10, 15}, {0.5, 10, 1.5, 15.5, 11.5, 15.5}, {11.5, 1.5, 0, 12.5, 7.5, 1.5}, {7, 11.5, 9, 11, 16, 13}, {6.5, 15, 8.5, 11.5, 16, 13.5}, {2.5, 11.5, 3, 6, 12.5, 7}});
        part("tallow_pot", "tallow_pot", SoundType.METAL, MapColor.COLOR_BLACK, 0, false, new double[][]{{4, 0, 4, 5, 4, 5}, {11, 0, 4, 12, 4, 5}, {7.5, 0, 11, 8.5, 4, 12}, {3, 4, 3, 13, 5, 13}, {6.5, 0, 6.5, 9.5, 2.5, 9.5}, {7.5, 2.5, 7.5, 8.5, 4, 8.5}, {3.5, 5, 3.5, 12.5, 6, 12.5}, {3.5, 6, 3.5, 12.5, 11, 4.5}, {3.5, 6, 11.5, 12.5, 11, 12.5}, {3.5, 6, 4.5, 4.5, 11, 11.5}, {11.5, 6, 4.5, 12.5, 11, 11.5}, {3, 10, 3, 13, 11, 4}, {3, 10, 12, 13, 11, 13}, {3, 10, 4, 4, 11, 12}, {12, 10, 4, 13, 11, 12}, {4.5, 6, 4.5, 11.5, 9.5, 11.5}, {2, 8, 7, 3, 10, 9}, {13, 8, 7, 14, 10, 9}});
        part("ratchet", "wire_ratchet", ModSoundTypes.BRASSWARE, MapColor.WOOD, 0, true, new double[][]{{1, 0, 3, 15, 2, 13}, {1, 2, 6, 3, 11, 10}, {13, 2, 6, 15, 11, 10}, {3, 6, 5.5, 11, 11, 10.5}, {3, 5.5, 6, 11, 11.5, 10}, {0.5, 8, 7.5, 16, 9, 8.5}, {11, 4.5, 6.5, 12.5, 12.5, 9.5}, {11, 7, 4, 12.5, 10, 12}, {11, 5.5, 5, 12.5, 11.5, 11}, {11, 12, 7.5, 12.5, 13, 8.5}, {11, 4, 7.5, 12.5, 5, 8.5}, {11, 8, 11.5, 12.5, 9, 12.5}, {11, 8, 3.5, 12.5, 9, 4.5}, {15, 12, 7, 16, 14.5, 9}, {11, 12.5, 8.5, 13, 13.5, 10}});
        part("bookshelf", "rune_shelf", SoundType.WOOD, MapColor.WOOD, 0, false, new double[][]{{1, 0, 3, 15, 1, 13}, {1, 15, 3, 15, 16, 13}, {1, 1, 3, 2, 15, 13}, {14, 1, 3, 15, 15, 13}, {2, 1, 12, 14, 15, 13}, {2, 7.5, 3, 14, 8.5, 12}, {2, 1, 5, 4, 7, 12}, {4, 1, 5, 5.5, 6, 12}, {5.5, 1, 5, 7.5, 7, 12}, {7.5, 1, 5.5, 9, 5.5, 12}, {2, 8.5, 5, 3.5, 14, 12}, {3.5, 8.5, 5, 6, 14.5, 12}, {6, 8.5, 5.5, 7.5, 13, 12}, {7.5, 8.5, 5, 9.5, 14, 12}, {10, 8.5, 5, 14, 10, 11}, {10.5, 10, 5.5, 13.5, 11, 10.5}});
        part("rune_book", "rune_book_stand", SoundType.WOOD, MapColor.WOOD, 0, false, new double[][]{{3, 0, 3, 13, 1.5, 13}, {6, 1.5, 6, 10, 11, 10}, {2, 9, 2.5, 14, 10.5, 3.5}});
        part("copper_tray", "copper_tray", SoundType.METAL, MapColor.COLOR_ORANGE, 0, false, new double[][]{{1, 0, 3, 15, 1, 13}, {1, 1, 3, 15, 2, 4}, {1, 1, 12, 15, 2, 13}, {1, 1, 4, 2, 2, 12}, {14, 1, 4, 15, 2, 12}, {3, 1, 7, 8, 2, 9}, {4.5, 1, 5.5, 6.5, 2, 10.5}, {4, 1, 6.5, 7, 2, 9.5}, {4.5, 1, 7, 6.5, 2, 9}, {9, 1, 5.5, 13, 2, 6.5}, {9, 1, 9.5, 12, 2, 10.5}, {12, 1, 9, 13.5, 2, 11}});
        part("amethyst", "amethyst_focus", SoundType.AMETHYST, MapColor.COLOR_PURPLE, 5, false, new double[][]{{3.5, 0, 6, 12.5, 2, 10}, {6, 0, 3.5, 10, 2, 12.5}, {4.5, 0, 4.5, 11.5, 2, 11.5}, {4, 2, 4, 12, 3, 12}, {4, 3, 7.5, 5, 7, 8.5}, {11, 3, 7.5, 12, 7, 8.5}, {7.5, 3, 4, 8.5, 7, 5}, {7.5, 3, 11, 8.5, 7, 12}, {6, 3, 6, 10, 12, 10}, {7, 12, 7, 9, 14.5, 9}});
        part("bellows", "kiln_bellows", SoundType.WOOD, MapColor.WOOD, 0, true, new double[][]{{2, 0, 2, 14, 2, 14}, {3, 2, 4, 13, 3, 15}, {3, 7, 4, 13, 8, 15}, {7, 8, 13, 9, 9, 16}, {6, 9, 15, 10, 10.5, 16}, {3.5, 3, 4.5, 12.5, 7, 7}, {4, 3, 7, 12, 7, 9}, {3.5, 3, 9, 12.5, 7, 11.5}, {4, 3, 11.5, 12, 7, 14}, {6, 3, 0, 10, 6, 4}});
    }

    static void items() {
        BLOCKS.forEach((part, block) -> ITEMS.put(part, ModItems.ITEMS.register(block.getId().getPath(),
                () -> new BlockItem(block.get(), new Item.Properties()))));
    }

    /** living: a part that moves (plan 01), drawn by its block entity's renderer (block.living.LivingPartBlock). */
    private static void part(String part, String id, SoundType sound, MapColor colour, int light, boolean living, double[][] shape) {
        BLOCKS.put(part, ModBlocks.BLOCKS.register(id, () -> {
            BlockBehaviour.Properties props = BlockBehaviour.Properties.of().mapColor(colour)
                    .strength(1.5f, 4.0f).sound(sound).noOcclusion().lightLevel(s -> light);
            // Assemblies step 3: the Parts Rack holds what hangs on it.
            if ("parts_rack".equals(part)) return new com.jams.relicforge.block.forge.PartsRackBlock(props, shape, part);
            return living ? new LivingPartBlock(props, shape, part) : new StationPartBlock(props, shape, part);
        }));
    }
}
