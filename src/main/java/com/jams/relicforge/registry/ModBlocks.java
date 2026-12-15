package com.jams.relicforge.registry;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.WorkshopStationBlock;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.block.RelicWallBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);

    /** The Hearth: starts every forging in the workshop around it (once the forge station, hence the id). */
    public static final RegistryObject<RelicForgeBlock> RELIC_FORGE = BLOCKS.register("relic_forge",
            () -> new RelicForgeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(2.0f, 6.0f) // bare hands break and drop it (about 3 s); a pickaxe is faster
                    .sound(ModSoundTypes.SEARED) // plan 07: the kiln family's own fired brick
                    .noOcclusion()
                    .lightLevel(state -> 12),
                    new double[][]{{0, 0, 0, 16, 16, 16}})); // rf767: the Casting Forge, a block of the kiln's wall

    // The forge workshop's stations (depth pass, step 4). Shapes face north; the block turns them.
    public static final RegistryObject<WorkshopStationBlock> BELLOWS_FURNACE = station(Station.BELLOWS_FURNACE, SoundType.STONE, 2.0f, 13,
            new double[][]{{0.75, 0, 1.25, 12.25, 9, 14.25}, {2, 9, 3, 11, 11, 13}, {3.5, 11, 5, 9.5, 15.5, 11}, {12.5, 0, 3, 15.5, 10, 15}});
    public static final RegistryObject<WorkshopStationBlock> FORGE_ANVIL = station(Station.FORGE_ANVIL, SoundType.ANVIL, 2.5f, 0,
            new double[][]{{3, 0, 3, 13, 6, 13}, {4, 6, 5, 12, 8.5, 11}, {6, 8.5, 6, 10, 11.25, 10}, {0.25, 11.25, 5.5, 14.75, 14, 10.5}});
    public static final RegistryObject<WorkshopStationBlock> RESONANCE_ALTAR = station(Station.RESONANCE_ALTAR, SoundType.AMETHYST, 2.0f, 7,
            new double[][]{{1.5, 0, 1.5, 14.5, 4, 14.5}, {2.25, 4, 3.75, 13.75, 15.5, 12.25}});
    public static final RegistryObject<WorkshopStationBlock> QUENCH_TROUGH = station(Station.QUENCH_TROUGH, SoundType.WOOD, 1.5f, 0,
            new double[][]{{1, 0, 3, 15, 2.5, 13}, {1, 2.5, 3, 15, 9, 4.5}, {1, 2.5, 11.5, 15, 9, 13}, {1, 2.5, 4.5, 2.5, 9, 11.5}, {13.5, 2.5, 4.5, 15, 9, 11.5}});
    // rf750 step 2 (forging rework): the finishing stations. Shapes face north.
    public static final RegistryObject<WorkshopStationBlock> GRINDSTONE_MILL = station(Station.GRINDSTONE_MILL, SoundType.STONE, 2.0f, 0,
            new double[][]{{1, 0, 2, 15, 2, 14}, {2, 2, 7, 4, 10, 9}, {12, 2, 7, 14, 10, 9}, {5, 3, 2, 11, 15, 14}});
    public static final RegistryObject<WorkshopStationBlock> ARMOURERS_STAND = station(Station.ARMOURERS_STAND, SoundType.WOOD, 1.5f, 0,
            new double[][]{{3, 0, 3, 13, 2, 13}, {7, 2, 7, 9, 8, 9}, {3, 8, 5, 13, 15, 11}});
    public static final RegistryObject<WorkshopStationBlock> BALANCE_BEAM = station(Station.BALANCE_BEAM, SoundType.WOOD, 1.5f, 0,
            new double[][]{{4, 0, 4, 12, 2, 12}, {7, 2, 7, 9, 14, 9}, {0, 14, 7, 16, 15.5, 9}, {0.5, 7, 5, 5.5, 8.5, 11}, {10.5, 7, 5, 15.5, 8.5, 11}});
    // rf753 step 3: the fitting stations. Shapes face north.
    public static final RegistryObject<WorkshopStationBlock> LATHE = station(Station.LATHE, SoundType.WOOD, 1.5f, 0,
            new double[][]{{0, 0, 4, 16, 2, 12}, {1, 2, 6, 3, 10, 10}, {13, 2, 6, 15, 10, 10}, {3, 6.5, 7, 13, 8.5, 9}, {5, 2, 2, 11, 4, 5}});
    public static final RegistryObject<WorkshopStationBlock> STITCHING_FRAME = station(Station.STITCHING_FRAME, SoundType.WOOD, 1.5f, 0,
            new double[][]{{2, 0, 6, 14, 2, 10}, {2, 2, 7, 4, 15, 9}, {12, 2, 7, 14, 15, 9}, {4, 5, 7.5, 12, 13, 8.5}});
    public static final RegistryObject<WorkshopStationBlock> FITTERS_BENCH = station(Station.FITTERS_BENCH, SoundType.WOOD, 1.5f, 0,
            new double[][]{{0.5, 0, 2, 15.5, 11, 14}, {2, 11, 4, 6, 13, 8}, {10, 11, 9, 14, 12, 12}});
    // Forging rework step 4 (relic thread): the Jeweller's, Inlay and Wire Benches. Shapes face north.
    public static final RegistryObject<WorkshopStationBlock> JEWELLERS_BENCH = station(Station.JEWELLERS_BENCH, SoundType.WOOD, 1.5f, 0,
            new double[][]{{1, 0, 3, 15, 11, 13}, {2, 11, 5, 9, 13, 11}, {10, 11, 6, 14, 15, 10}});
    public static final RegistryObject<WorkshopStationBlock> INLAY_BENCH = station(Station.INLAY_BENCH, SoundType.WOOD, 1.5f, 4,
            new double[][]{{1, 0, 2, 15, 10, 14}, {2, 10, 3, 14, 13, 12}});
    public static final RegistryObject<WorkshopStationBlock> WIRE_BENCH = station(Station.WIRE_BENCH, SoundType.WOOD, 1.5f, 0,
            new double[][]{{0, 0, 4, 16, 9, 12}, {1, 9, 6, 4, 15, 10}, {9, 9, 5, 15, 15, 11}});

    // rf750 (forging rework): the multiblock stations' parts. Shapes face north; the block turns them.
    public static final RegistryObject<com.jams.relicforge.block.forge.SoulFontBlock> SOUL_FONT = BLOCKS.register("soul_font",
            () -> new com.jams.relicforge.block.forge.SoulFontBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                    .strength(2.0f, 6.0f).sound(SoundType.STONE).noOcclusion().lightLevel(state -> 6),
                    new double[][]{{2, 0, 2, 14, 3, 14}, {4, 3, 4, 12, 10, 12}, {1.5, 10, 1.5, 14.5, 13, 14.5}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ShelfBlock> SHELF = BLOCKS.register("forge_shelf",
            () -> new com.jams.relicforge.block.forge.ShelfBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(1.5f, 3.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 0, 13, 16, 16, 16}, {0, 0, 4, 2, 16, 13}, {14, 0, 4, 16, 16, 13}, {0, 6, 4, 16, 7.5, 13}, {0, 0, 4, 16, 1.5, 13}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.CastingTableBlock> CASTING_TABLE = BLOCKS.register("casting_table",
            () -> new com.jams.relicforge.block.forge.CastingTableBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(2.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(),
                    new double[][]{{1, 0, 1, 4, 10, 4}, {12, 0, 1, 15, 10, 4}, {1, 0, 12, 4, 10, 15}, {12, 0, 12, 15, 10, 15}, {0, 10, 0, 16, 13, 16}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.PatternBenchBlock> PATTERN_BENCH = BLOCKS.register("pattern_bench",
            () -> new com.jams.relicforge.block.forge.PatternBenchBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(1.5f, 3.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 0, 1, 16, 12, 15}, {2, 12, 3, 9, 14, 11}, {10, 12, 2, 15, 16, 7}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ChimneyBlock> CHIMNEY = BLOCKS.register("forge_chimney",
            () -> new com.jams.relicforge.block.forge.ChimneyBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
                    .strength(2.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(),
                    new double[][]{{2, 0, 2, 14, 16, 14}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> HAMMER_RACK = BLOCKS.register("hammer_rack",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(1.5f, 3.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{1, 0, 12, 15, 14, 16}, {2, 2, 9, 14, 12, 12}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.BraceBlock> STATION_BRACE = BLOCKS.register("station_brace",
            () -> new com.jams.relicforge.block.forge.BraceBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(2.5f, 6.0f).sound(SoundType.METAL).noOcclusion().lightLevel(state -> 3),
                    new double[][]{{2, 0, 2, 14, 2, 14}, {6, 2, 6, 10, 14, 10}, {3, 14, 3, 13, 16, 13}}));
    // The Attunement Circle rests on Circle Flagstones (the Resonance Altar's body), joined into one floor.
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> CIRCLE_FLOOR = BLOCKS.register("circle_floor",
            () -> new com.jams.relicforge.block.forge.JoinedFloorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(2.5f, 6.0f).sound(SoundType.POLISHED_DEEPSLATE).noOcclusion()));

    /** Expandable stations: the body blocks a station is built out with (workshop.Stations, core.workshop.StationBody). */
    // Plan 01 phase B: its face drops under a blow (block.living).
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> ANVIL_BED = BLOCKS.register("anvil_bed",
            () -> new com.jams.relicforge.block.living.LivingForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(2.0f, 6.0f).sound(SoundType.STONE).noOcclusion(),
                    new double[][]{{0, 0, 1, 16, 9, 15}, {0, 9, 2, 16, 11, 14}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> AXLE_FRAME = BLOCKS.register("axle_frame",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 0, 2, 16, 2, 14}, {6, 2, 7, 10, 10, 9}, {0, 8.5, 7.5, 16, 9.5, 8.5}}));
    // Jams 2026-11-08: the Armourer's Stand stands on its floor; side by side the plates join (JoinedFloorBlock).
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> PLANISHING_FLOOR = BLOCKS.register("planishing_floor",
            () -> new com.jams.relicforge.block.forge.JoinedFloorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(2.5f, 6.0f).sound(SoundType.STONE).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> BEAM_SPAN = BLOCKS.register("beam_span",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{6, 0, 6, 10, 2, 10}, {7, 2, 7, 9, 12, 9}, {0, 12, 6.5, 16, 14, 9.5}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> LATHE_BED = BLOCKS.register("lathe_bed",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 0, 4, 16, 2, 12}, {0, 2, 5, 16, 4, 7}, {0, 2, 9, 16, 4, 11}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> FRAME_RAIL = BLOCKS.register("frame_rail",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 0, 6, 16, 2, 10}, {0, 13, 7, 16, 15, 9}, {7, 2, 7, 9, 13, 9}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> BENCH_SECTION = BLOCKS.register("bench_section",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 9, 1, 16, 11, 15}, {6, 0, 6, 10, 9, 10}, {2, 3, 7, 14, 4, 9}}));
    // Jams 2026-11-08: the Font Dais (id font_rim, kept for placed blocks): the Soul Font rests on a floor or stepped pyramid of them.
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> FONT_RIM = BLOCKS.register("font_rim",
            () -> new com.jams.relicforge.block.forge.JoinedFloorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(2.5f, 6.0f).sound(SoundType.POLISHED_DEEPSLATE).noOcclusion().lightLevel(s -> 3)));

    /** Expandable stations: the body blocks a station is built out with (workshop.Stations, core.workshop.StationBody). */
    /** Expandable stations (E8): the relic benches' body blocks (tools/gen_relic_benches.py writes their models). */
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> LAPIDARY_BOARD = BLOCKS.register("lapidary_board",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 9, 3, 16, 11, 13}, {6, 0, 6, 10, 9, 10}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> DRAW_RUN = BLOCKS.register("draw_run",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 8, 4, 16, 9, 12}, {6.5, 0, 5, 9.5, 8, 11}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.ForgePartBlock> INLAY_DESK = BLOCKS.register("inlay_desk",
            () -> new com.jams.relicforge.block.forge.ForgePartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f).sound(SoundType.WOOD).noOcclusion(),
                    new double[][]{{0, 9, 2, 16, 11.5, 14}, {6, 0, 6, 10, 9, 10}}));

    public static final RegistryObject<com.jams.relicforge.block.forge.PourChannelBlock> POUR_CHANNEL = BLOCKS.register("pour_channel",
            () -> new com.jams.relicforge.block.forge.PourChannelBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(2.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion()));

    /** rf770 (liquids step 2): the kiln's way out (tools/gen_kiln_parts.py writes their models). */
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnDrainBlock> KILN_DRAIN = BLOCKS.register("kiln_drain",
            () -> new com.jams.relicforge.block.forge.KilnDrainBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(3.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(), // its bore is set into it
                    new double[][]{{0, 0, 0, 16, 16, 16}}));
    /** rf771: the kiln's fuel store, its window lit when lava stands in it. */
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnTankBlock> KILN_TANK = BLOCKS.register("kiln_tank",
            () -> new com.jams.relicforge.block.forge.KilnTankBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(3.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion()
                    .lightLevel(st -> st.getValue(com.jams.relicforge.block.forge.KilnTankBlock.LAVA)
                            && st.getValue(com.jams.relicforge.block.forge.KilnTankBlock.FILL) > 0 ? 10 : 0),
                    new double[][]{{0, 0, 0, 16, 16, 16}}));
    /** rf772: joins another hollow to the kiln; the Casting Basin casts a block from the pour. */
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnDuctBlock> KILN_DUCT = BLOCKS.register("kiln_duct",
            () -> new com.jams.relicforge.block.forge.KilnDuctBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(3.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(),
                    new double[][]{{0, 0, 0, 16, 16, 16}}));
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnPartBlock> CASTING_BASIN = BLOCKS.register("casting_basin",
            () -> new com.jams.relicforge.block.forge.KilnPartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(2.5f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(),
                    new double[][]{{1, 0, 1, 15, 3, 15}, {0, 3, 0, 16, 14, 16}}, com.jams.relicforge.block.forge.KilnPartBlock.Role.BASIN));
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnPartBlock> FAUCET = BLOCKS.register("faucet",
            () -> new com.jams.relicforge.block.forge.KilnPartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(2.0f, 6.0f).sound(ModSoundTypes.BRASSWARE).noOcclusion(),
                    new double[][]{{4, 4, 14, 12, 12, 16}, {5, 4, 3, 11, 9, 14}, {5, 12, 7, 11, 13, 12}},
                    com.jams.relicforge.block.forge.KilnPartBlock.Role.FAUCET));
    public static final RegistryObject<com.jams.relicforge.block.forge.KilnPartBlock> OUTPUT_SPOUT = BLOCKS.register("output_spout",
            () -> new com.jams.relicforge.block.forge.KilnPartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
                    .strength(2.0f, 6.0f).sound(ModSoundTypes.SEARED).noOcclusion(),
                    new double[][]{{4, 10, 4, 12, 16, 12}, {6, 4, 6, 10, 10, 10}, {7, 0, 7, 9, 4, 9}},
                    com.jams.relicforge.block.forge.KilnPartBlock.Role.SPOUT));

    private static RegistryObject<WorkshopStationBlock> station(Station station, SoundType sound, float strength, int light, double[][] shape) {
        return BLOCKS.register(station.id(), () -> new WorkshopStationBlock(station, BlockBehaviour.Properties.of()
                .mapColor(sound == SoundType.WOOD ? MapColor.WOOD : MapColor.STONE)
                .strength(strength, 6.0f) // no tool needed to drop it; still tough against explosions
                .sound(sound)
                .noOcclusion()
                .lightLevel(state -> light), shape));
    }

    // The alchemy lab (rf113): the Athanor and its four stations. Shapes face north.
    public static final RegistryObject<com.jams.relicforge.block.AthanorBlock> ATHANOR = BLOCKS.register("athanor",
            () -> new com.jams.relicforge.block.AthanorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(2.0f, 6.0f)
                    .sound(SoundType.STONE)
                    .noOcclusion()
                    .lightLevel(state -> 10),
                    new double[][]{{1.5, 0, 1.5, 14.5, 10, 14.5}, {4, 10, 4, 12, 15.5, 12}}));
    public static final RegistryObject<com.jams.relicforge.block.LabStationBlock> MORTAR = lab(com.jams.relicforge.block.LabStation.MORTAR,
            SoundType.WOOD, 1.5f, 0, new double[][]{{3, 0, 3, 13, 6, 13}, {3.5, 6, 3.5, 12.5, 10.5, 12.5}});
    public static final RegistryObject<com.jams.relicforge.block.LabStationBlock> CRUCIBLE = lab(com.jams.relicforge.block.LabStation.CRUCIBLE,
            SoundType.METAL, 2.0f, 9, new double[][]{{1, 0, 1, 15, 2.5, 15}, {2.5, 2.5, 2.5, 13.5, 12.5, 13.5}});
    public static final RegistryObject<com.jams.relicforge.block.LabStationBlock> ALEMBIC = lab(com.jams.relicforge.block.LabStation.ALEMBIC,
            ModSoundTypes.GLASSWARE, 1.5f, 6, new double[][]{{1, 0, 3, 9, 14, 11}, {9, 0, 5, 15, 9, 11}});
    public static final RegistryObject<com.jams.relicforge.block.LabStationBlock> SEALING_BENCH = lab(com.jams.relicforge.block.LabStation.SEALING_BENCH,
            SoundType.WOOD, 1.5f, 3, new double[][]{{0.5, 0, 1.5, 15.5, 10, 14.5}, {2, 10, 3, 14, 14, 12}});

    private static RegistryObject<com.jams.relicforge.block.LabStationBlock> lab(com.jams.relicforge.block.LabStation station, SoundType sound,
                                                                                float strength, int light, double[][] shape) {
        // Plan 01 phase B: the Mortar's pestle turns and the Alembic drips, drawn by their block entity (block.living).
        boolean living = station == com.jams.relicforge.block.LabStation.MORTAR || station == com.jams.relicforge.block.LabStation.ALEMBIC;
        return BLOCKS.register(station.id(), () -> (living ? new com.jams.relicforge.block.living.LivingLabStationBlock(station, props(sound, strength, light), shape)
                : new com.jams.relicforge.block.LabStationBlock(station, props(sound, strength, light), shape)));
    }

    private static BlockBehaviour.Properties props(SoundType sound, float strength, int light) {
        return BlockBehaviour.Properties.of()
                .mapColor(sound == SoundType.WOOD ? MapColor.WOOD : MapColor.METAL)
                .strength(strength, 6.0f)
                .sound(sound)
                .noOcclusion()
                .lightLevel(state -> light);
    }

    /** Every workshop block, the Hearth first, then the alchemy lab's (they share tiers, tints and item models). */
    public static java.util.List<net.minecraft.world.level.block.Block> workshop() {
        return java.util.List.of(RELIC_FORGE.get(), BELLOWS_FURNACE.get(), FORGE_ANVIL.get(), RESONANCE_ALTAR.get(),
                QUENCH_TROUGH.get(), ATHANOR.get(), MORTAR.get(), CRUCIBLE.get(), ALEMBIC.get(), SEALING_BENCH.get());
    }

    /** The rune a fold realm leaves where its space was taken (rf58): use it to step in. Unbreakable; no item. */
    public static final RegistryObject<com.jams.relicforge.block.FoldThresholdBlock> FOLD_THRESHOLD = BLOCKS.register("fold_threshold",
            () -> new com.jams.relicforge.block.FoldThresholdBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(-1.0f, 3600000.0f)
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .noLootTable()
                    .lightLevel(state -> 9)
                    .pushReaction(PushReaction.BLOCK)));

    /** The overworld dome's wall (rf333): unbreakable building, placed by worldgen at the world's edge; no item. */
    public static final RegistryObject<com.jams.relicforge.block.PremisesWallBlock> PREMISES_WALL = BLOCKS.register("premises_wall",
            () -> new com.jams.relicforge.block.PremisesWallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(-1.0f, 3600000.0f)
                    .sound(SoundType.STONE)
                    .noLootTable()
                    .lightLevel(state -> state.getValue(com.jams.relicforge.block.PremisesWallBlock.PART).light)
                    .isValidSpawn((state, level, pos, type) -> false)
                    .pushReaction(PushReaction.BLOCK)));

    /** An open doorway in the dome's wall (rf334): step in and you are in the Backrooms (rf335: the level it says). Unbreakable; no item. */
    public static final RegistryObject<com.jams.relicforge.block.PremisesPassageBlock> PREMISES_PASSAGE = BLOCKS.register("premises_passage",
            () -> new com.jams.relicforge.block.PremisesPassageBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0f, 3600000.0f)
                    .sound(SoundType.STONE)
                    .noCollission()
                    .lightLevel(state -> switch (state.getValue(com.jams.relicforge.block.PremisesPassageBlock.LEADS)) {
                        case LOBBY -> 0;
                        case BOILER_ROOMS -> 7;
                        default -> 3;
                    })
                    .noLootTable()
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .pushReaction(PushReaction.BLOCK)));

    /** The wall of folded space around a pocket realm (rf58): use it to step out. Unbreakable; no item. */
    public static final RegistryObject<com.jams.relicforge.block.FoldMembraneBlock> FOLD_MEMBRANE = BLOCKS.register("fold_membrane",
            () -> new com.jams.relicforge.block.FoldMembraneBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0f, 3600000.0f)
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .noLootTable()
                    .lightLevel(state -> 5)
                    .isValidSpawn((state, level, pos, type) -> false)
                    .isViewBlocking((state, level, pos) -> false)
                    .pushReaction(PushReaction.BLOCK)));

    /** The air in front of a carved face giving power or light (rf102). Invisible, untouchable, no item. */
    public static final RegistryObject<com.jams.relicforge.block.RuneFieldBlock> RUNE_FIELD = BLOCKS.register("rune_field",
            () -> new com.jams.relicforge.block.RuneFieldBlock(BlockBehaviour.Properties.of()
                    .replaceable()
                    .noCollission()
                    .noOcclusion()
                    .noLootTable()
                    .strength(-1.0f, 3600000.8f)
                    .lightLevel(state -> state.getValue(com.jams.relicforge.block.RuneFieldBlock.LIT) ? 15 : 0)
                    .isValidSpawn((state, level, pos, type) -> false)
                    .pushReaction(PushReaction.DESTROY)));

    /** Conjured spike. No item form and no drops: it only exists because a relic made it. */
    public static final RegistryObject<RelicSpikeBlock> RELIC_SPIKE = BLOCKS.register("relic_spike",
            () -> new RelicSpikeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(0.6f)
                    .sound(SoundType.CHAIN)
                    .noOcclusion()
                    .noLootTable()
                    // A skewering spike stands inside a creature: it must never smother it.
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> false)
                    .pushReaction(PushReaction.DESTROY)));

    /** Ground turned to quicksand (rf97d): drawn as the block it was, sets back into it on its own. */
    /**
     * A Coupling (Create integration): a Runeworks port's frame stone, swapped in by itself where a Create funnel or pipe
     * meets the port (rune/Couplings). It breaks, sounds and drops as the stone it holds; there's no item.
     */
    public static final RegistryObject<com.jams.relicforge.block.coupling.CouplingBlock> COUPLING = BLOCKS.register("coupling",
            () -> new com.jams.relicforge.block.coupling.CouplingBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .pushReaction(PushReaction.BLOCK)));

    public static final RegistryObject<com.jams.relicforge.block.QuicksandBlock> QUICKSAND = BLOCKS.register("quicksand",
            () -> new com.jams.relicforge.block.QuicksandBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .strength(-1f, 3600000f)
                    .sound(SoundType.MUD)
                    .noOcclusion()
                    .noLootTable()
                    .dynamicShape()
                    .isSuffocating((state, level, pos) -> false)
                    .isViewBlocking((state, level, pos) -> true)
                    .pushReaction(PushReaction.BLOCK)));

    /** The light a flare sheds (rf100): invisible, untouchable, full light; takes itself away once no flare holds it. */
    public static final RegistryObject<com.jams.relicforge.block.FlareLightBlock> FLARE_LIGHT = BLOCKS.register("flare_light",
            () -> new com.jams.relicforge.block.FlareLightBlock(BlockBehaviour.Properties.of()
                    .replaceable()
                    .noCollission()
                    .noOcclusion()
                    .noLootTable()
                    .strength(-1f, 3600000f)
                    .lightLevel(s -> 15)
                    .pushReaction(PushReaction.DESTROY)));

    /** Conjured wall segment from the wall delivery. Like spikes: no item, no drops, melts away. */
    public static final RegistryObject<RelicWallBlock> RELIC_WALL = BLOCKS.register("relic_wall",
            () -> new RelicWallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.ICE)
                    .strength(1.5f)
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .noLootTable()
                    .lightLevel(state -> RelicWallBlock.light(state, false))
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)
                    .pushReaction(PushReaction.BLOCK), false));

    /** Opaque conjured masonry from the rampart delivery: blocks sight as well as movement. */
    public static final RegistryObject<RelicWallBlock> RELIC_RAMPART = BLOCKS.register("relic_rampart",
            () -> new RelicWallBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(3.0f)
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .noLootTable()
                    .lightLevel(state -> RelicWallBlock.light(state, true))
                    .pushReaction(PushReaction.BLOCK), true));

    // --- the Backrooms, Level 0 (backrooms/). Unbreakable, no items, no drops: the place itself. ---

    private static BlockBehaviour.Properties backrooms(MapColor color, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(-1.0f, 3600000.0f).sound(sound).noLootTable()
                .isValidSpawn((state, level, pos, type) -> false).pushReaction(PushReaction.BLOCK);
    }

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsCarpetBlock> BACKROOMS_CARPET = BLOCKS.register("backrooms_carpet",
            () -> new com.jams.relicforge.backrooms.BackroomsCarpetBlock(backrooms(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET)));
    public static final RegistryObject<com.jams.relicforge.backrooms.CeilingTileBlock> BACKROOMS_CEILING = BLOCKS.register("backrooms_ceiling",
            () -> new com.jams.relicforge.backrooms.CeilingTileBlock(backrooms(MapColor.SAND, ModSoundTypes.CEILING_TILE)));
    /** A floor hung in mid-air: carpet on top, ceiling tiles underneath. */
    public static final RegistryObject<Block> BACKROOMS_LEDGE = BLOCKS.register("backrooms_ledge",
            () -> new Block(backrooms(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET)));
    public static final RegistryObject<com.jams.relicforge.backrooms.WallpaperBlock> BACKROOMS_WALLPAPER = BLOCKS.register("backrooms_wallpaper",
            () -> new com.jams.relicforge.backrooms.WallpaperBlock(backrooms(MapColor.COLOR_YELLOW, ModSoundTypes.CEILING_TILE)));
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> BACKROOMS_STAIRS = BLOCKS.register("backrooms_stairs",
            () -> new net.minecraft.world.level.block.StairBlock(() -> BACKROOMS_LEDGE.get().defaultBlockState(),
                    backrooms(MapColor.COLOR_BROWN, ModSoundTypes.OFFICE_CARPET)));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> FLUORESCENT_PANEL = BLOCKS.register("fluorescent_panel",
            // rf469: not solid, so light reaches into it; the recessed lens and the frame's inner walls are lit by it instead of
            // by an opaque block's zero (a dead panel showed pitch black with bright slivers at its corners).
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.SNOW, SoundType.GLASS).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> OFFICE_DOOR = BLOCKS.register("office_door",
            () -> new com.jams.relicforge.backrooms.OfficeDoorBlock(backrooms(MapColor.WOOD, SoundType.WOOD)));
    /** rf136: the cubicle farm's partitions and the furniture left on it (and in the flooded room). */
    public static final RegistryObject<com.jams.relicforge.backrooms.CubiclePartitionBlock> CUBICLE_PARTITION = BLOCKS.register("cubicle_partition",
            () -> new com.jams.relicforge.backrooms.CubiclePartitionBlock(backrooms(MapColor.COLOR_LIGHT_GRAY, ModSoundTypes.CEILING_TILE).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDeskBlock> OFFICE_DESK = BLOCKS.register("office_desk",
            () -> new com.jams.relicforge.backrooms.OfficeDeskBlock(backrooms(MapColor.WOOD, SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeFurnitureBlock> OFFICE_CHAIR = BLOCKS.register("office_chair",
            () -> new com.jams.relicforge.backrooms.OfficeFurnitureBlock(com.jams.relicforge.backrooms.OfficeFurnitureBlock.Kind.CHAIR,
                    backrooms(MapColor.COLOR_GRAY, SoundType.WOOL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeFurnitureBlock> OFFICE_MONITOR = BLOCKS.register("office_monitor",
            () -> new com.jams.relicforge.backrooms.OfficeFurnitureBlock(com.jams.relicforge.backrooms.OfficeFurnitureBlock.Kind.MONITOR,
                    backrooms(MapColor.TERRACOTTA_WHITE, SoundType.STONE).noOcclusion()));

    // --- rf150: the deeper levels. The Parkade, the Boiler Rooms, the Pool Rooms; unbreakable, no items, like Level 0. ---

    private static RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> variant(String name, MapColor color, SoundType sound) {
        return BLOCKS.register(name, () -> new com.jams.relicforge.backrooms.BackroomsVariantBlock(backrooms(color, sound)));
    }

    private static RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> fixture(String name,
            com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind kind, MapColor color, SoundType sound) {
        return BLOCKS.register(name, () -> new com.jams.relicforge.backrooms.BackroomsFixtureBlock(kind, backrooms(color, sound).noOcclusion()));
    }

    private static RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> levelDoor(String name, MapColor color, SoundType sound) {
        return BLOCKS.register(name, () -> new com.jams.relicforge.backrooms.OfficeDoorBlock(backrooms(color, sound)));
    }

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> BACKROOMS_CONCRETE =
            variant("backrooms_concrete", MapColor.STONE, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> PARKADE_FLOOR =
            variant("parkade_floor", MapColor.STONE, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> PARKADE_PILLAR =
            variant("parkade_pillar", MapColor.STONE, SoundType.STONE);
    public static final RegistryObject<net.minecraft.world.level.block.SlabBlock> CONCRETE_SLAB = BLOCKS.register("backrooms_concrete_slab",
            () -> new net.minecraft.world.level.block.SlabBlock(backrooms(MapColor.STONE, SoundType.STONE)));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> SODIUM_LAMP = BLOCKS.register("sodium_lamp",
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.COLOR_ORANGE, SoundType.GLASS), 13));
    public static final RegistryObject<com.jams.relicforge.backrooms.ParkedCarBlock> PARKED_CAR = BLOCKS.register("parked_car",
            () -> new com.jams.relicforge.backrooms.ParkedCarBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> STAIRWELL_DOOR =
            levelDoor("stairwell_door", MapColor.COLOR_GRAY, SoundType.METAL);

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> BOILER_BRICK =
            variant("boiler_brick", MapColor.COLOR_RED, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> BOILER_FLOOR =
            variant("boiler_floor", MapColor.STONE, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> WALL_PIPES =
            fixture("wall_pipes", com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind.PIPES, MapColor.METAL, SoundType.METAL);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> VALVE_WHEEL =
            fixture("valve_wheel", com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind.VALVE, MapColor.COLOR_RED, SoundType.METAL);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> RAILING =
            fixture("backrooms_railing", com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind.RAILING, MapColor.COLOR_YELLOW, SoundType.METAL);
    public static final RegistryObject<com.jams.relicforge.backrooms.CatwalkGrateBlock> CATWALK_GRATE = BLOCKS.register("catwalk_grate",
            () -> new com.jams.relicforge.backrooms.CatwalkGrateBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.CagedLampBlock> CAGED_LAMP = BLOCKS.register("caged_lamp",
            () -> new com.jams.relicforge.backrooms.CagedLampBlock(backrooms(MapColor.COLOR_YELLOW, SoundType.LANTERN).noOcclusion().noCollission()));
    public static final RegistryObject<com.jams.relicforge.backrooms.BoilerBlock> BOILER = BLOCKS.register("boiler",
            () -> new com.jams.relicforge.backrooms.BoilerBlock(backrooms(MapColor.COLOR_BLACK, SoundType.METAL)));
    public static final RegistryObject<com.jams.relicforge.backrooms.SteamVentBlock> STEAM_VENT = BLOCKS.register("steam_vent",
            () -> new com.jams.relicforge.backrooms.SteamVentBlock(backrooms(MapColor.METAL, SoundType.METAL)));
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> STEEL_STAIRS = BLOCKS.register("steel_stairs",
            () -> new net.minecraft.world.level.block.StairBlock(() -> BOILER_FLOOR.get().defaultBlockState(),
                    backrooms(MapColor.METAL, SoundType.METAL)));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> BOILER_DOOR =
            levelDoor("boiler_door", MapColor.COLOR_BROWN, SoundType.METAL);

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> POOL_TILE =
            variant("pool_tile", MapColor.SNOW, SoundType.STONE);
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> POOL_TILE_STAIRS = BLOCKS.register("pool_tile_stairs",
            () -> new net.minecraft.world.level.block.StairBlock(() -> POOL_TILE.get().defaultBlockState(),
                    backrooms(MapColor.SNOW, SoundType.STONE)));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> POOL_LIGHT = BLOCKS.register("pool_light",
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.SNOW, SoundType.GLASS), 15));
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> POOL_DOOR =
            levelDoor("pool_door", MapColor.COLOR_LIGHT_BLUE, SoundType.WOOD);

    // --- rf158: the Mall, the Hotel, the School, the Library. ---

    private static RegistryObject<net.minecraft.world.level.block.StairBlock> levelStairs(String name,
            java.util.function.Supplier<? extends Block> base, MapColor color, SoundType sound) {
        return BLOCKS.register(name, () -> new net.minecraft.world.level.block.StairBlock(() -> base.get().defaultBlockState(),
                backrooms(color, sound)));
    }

    private static RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> levelLamp(String name, MapColor color,
            SoundType sound, int light) {
        return BLOCKS.register(name, () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(color, sound), light));
    }

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> MALL_TILE =
            variant("mall_tile", MapColor.TERRACOTTA_WHITE, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> MALL_WALL =
            variant("mall_wall", MapColor.SAND, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.ShopWindowBlock> STOREFRONT = BLOCKS.register("storefront",
            () -> new com.jams.relicforge.backrooms.ShopWindowBlock(backrooms(MapColor.NONE, SoundType.GLASS))); // see-through (the Mall's polish)
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> SHUTTER = BLOCKS.register("shop_shutter",
            () -> new com.jams.relicforge.backrooms.BackroomsVariantBlock(backrooms(MapColor.METAL, SoundType.CHAIN).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> MALL_LIGHT =
            levelLamp("mall_light", MapColor.SNOW, SoundType.GLASS, 14);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> PLANTER =
            variant("mall_planter", MapColor.TERRACOTTA_WHITE, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> GLASS_RAILING =
            fixture("glass_railing", com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind.RAILING, MapColor.NONE, SoundType.GLASS);

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> HOTEL_CARPET =
            variant("hotel_carpet", MapColor.COLOR_RED, ModSoundTypes.OFFICE_CARPET);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> HOTEL_WALL =
            variant("hotel_wall", MapColor.COLOR_RED, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> HOTEL_CEILING = BLOCKS.register("hotel_ceiling",
            () -> new com.jams.relicforge.backrooms.BackroomsVariantBlock(backrooms(MapColor.QUARTZ, ModSoundTypes.CEILING_TILE)
                    .lightLevel(s -> s.getValue(com.jams.relicforge.backrooms.BackroomsVariantBlock.VARIANT) == 3 ? 14 : 0))); // 3: the atrium's laylight (rf172)
    public static final RegistryObject<com.jams.relicforge.backrooms.CagedLampBlock> SCONCE = BLOCKS.register("hotel_sconce",
            () -> new com.jams.relicforge.backrooms.CagedLampBlock(backrooms(MapColor.GOLD, SoundType.LANTERN).noOcclusion().noCollission()));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> CHANDELIER = BLOCKS.register("chandelier",
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.QUARTZ, SoundType.GLASS), 15));
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> HOTEL_STAIRS =
            levelStairs("hotel_stairs", HOTEL_CARPET, MapColor.COLOR_RED, ModSoundTypes.OFFICE_CARPET);
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> HOTEL_DOOR =
            levelDoor("hotel_door", MapColor.COLOR_BROWN, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> ELEVATOR_DOOR =
            levelDoor("elevator_door", MapColor.GOLD, SoundType.METAL);

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> LINOLEUM =
            variant("linoleum", MapColor.SAND, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> SCHOOL_WALL =
            variant("school_wall", MapColor.SAND, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFacingBlock> LOCKER = BLOCKS.register("locker",
            () -> new com.jams.relicforge.backrooms.BackroomsFacingBlock(backrooms(MapColor.COLOR_BLUE, SoundType.METAL)));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFacingBlock> CHALKBOARD = BLOCKS.register("chalkboard",
            () -> new com.jams.relicforge.backrooms.BackroomsFacingBlock(backrooms(MapColor.COLOR_GREEN, SoundType.STONE)));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> GYM_FLOOR =
            variant("gym_floor", MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> SCHOOL_STAIRS =
            levelStairs("school_stairs", LINOLEUM, MapColor.SAND, SoundType.STONE);
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> SCHOOL_DOOR =
            levelDoor("school_door", MapColor.WOOD, SoundType.WOOD);

    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> LIBRARY_BOOKSHELF =
            variant("library_bookshelf", MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> LIBRARY_FLOOR =
            variant("library_floor", MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsVariantBlock> LIBRARY_WALL =
            variant("library_wall", MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.TableLampBlock> READING_LAMP = BLOCKS.register("reading_lamp",
            () -> new com.jams.relicforge.backrooms.TableLampBlock(backrooms(MapColor.COLOR_GREEN, SoundType.LANTERN).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> PENDANT_LAMP = BLOCKS.register("pendant_lamp",
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.WOOD, SoundType.LANTERN), 13));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFixtureBlock> WOOD_RAILING =
            fixture("wood_railing", com.jams.relicforge.backrooms.BackroomsFixtureBlock.Kind.RAILING, MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> LIBRARY_STAIRS =
            levelStairs("library_stairs", LIBRARY_FLOOR, MapColor.WOOD, SoundType.WOOD);
    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeDoorBlock> LIBRARY_DOOR =
            levelDoor("library_door", MapColor.WOOD, SoundType.WOOD);

    // --- rf161: furnished hotel rooms, machine shops, the Mall's odd corners. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.HotelFurnitureBlock> HOTEL_FURNITURE = BLOCKS.register("hotel_furniture",
            () -> new com.jams.relicforge.backrooms.HotelFurnitureBlock(backrooms(MapColor.COLOR_BROWN, SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFurnitureBlock> HOTEL_PAINTING = BLOCKS.register("hotel_painting",
            () -> new com.jams.relicforge.backrooms.BackroomsFurnitureBlock(backrooms(MapColor.GOLD, SoundType.WOOD).noOcclusion().noCollission(),
                    null, painting(), painting(), painting(), painting(), painting(), painting(), painting(), painting(), painting(), painting()));
    public static final RegistryObject<com.jams.relicforge.backrooms.TableLampBlock> HOTEL_LAMP = BLOCKS.register("hotel_lamp",
            () -> new com.jams.relicforge.backrooms.TableLampBlock(backrooms(MapColor.GOLD, SoundType.LANTERN).noOcclusion(), 4));
    public static final RegistryObject<com.jams.relicforge.backrooms.MachineBlock> MACHINE = BLOCKS.register("machine",
            () -> new com.jams.relicforge.backrooms.MachineBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.MallFixtureBlock> MALL_FIXTURE = BLOCKS.register("mall_fixture",
            () -> new com.jams.relicforge.backrooms.MallFixtureBlock(backrooms(MapColor.QUARTZ, SoundType.WOOD).noOcclusion()));

    // --- rf164: the Boiler Rooms' processing plants. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.ProcessingBlock> PROCESS_LINE = BLOCKS.register("process_line",
            () -> new com.jams.relicforge.backrooms.ProcessingBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.ProductBlock> LINE_GOODS = BLOCKS.register("line_goods",
            () -> new com.jams.relicforge.backrooms.ProductBlock(backrooms(MapColor.COLOR_PINK, SoundType.SLIME_BLOCK).noOcclusion()));

    // --- rf165: hotel guest room doors. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.GuestDoorBlock> HOTEL_ROOM_DOOR = BLOCKS.register("hotel_room_door",
            () -> new com.jams.relicforge.backrooms.GuestDoorBlock(backrooms(MapColor.COLOR_BROWN, SoundType.WOOD).noOcclusion()));

    // --- rf281: each floor's Lost Property (backrooms.LostProperty). ---

    public static final RegistryObject<com.jams.relicforge.backrooms.LostPropertyBlock> LOST_PROPERTY = BLOCKS.register("lost_property",
            () -> new com.jams.relicforge.backrooms.LostPropertyBlock(backrooms(MapColor.WOOD, SoundType.WOOD)));

    // --- secrets step 1: the plaque over a doorway between two regions, each face showing its region's code. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.RegionPlaqueBlock> REGION_PLAQUE = BLOCKS.register("region_plaque",
            () -> new com.jams.relicforge.backrooms.RegionPlaqueBlock(backrooms(MapColor.COLOR_YELLOW, SoundType.STONE).noOcclusion()));

    // --- rf667: the Rosetta signage, the building's own signs pairing the House Script with what you can read. ---
    public static final RegistryObject<com.jams.relicforge.secret.HouseSignBlock> HOUSE_SIGN = BLOCKS.register("house_sign",
            () -> new com.jams.relicforge.secret.HouseSignBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion().noLootTable()));

    // --- secrets step 3: the cork board players pin their Casebook cards to. ---

    public static final RegistryObject<com.jams.relicforge.secret.IncidentBoardBlock> INCIDENT_BOARD = BLOCKS.register("incident_board",
            () -> new com.jams.relicforge.secret.IncidentBoardBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BROWN).strength(1.0f).sound(SoundType.WOOD).noOcclusion()));

    // --- secrets step 4: the Staff Lift to the Research Floor, Containment's release valves, the filing cabinets. ---

    public static final RegistryObject<com.jams.relicforge.secret.StaffLiftBlock> STAFF_LIFT = BLOCKS.register("staff_lift",
            () -> new com.jams.relicforge.secret.StaffLiftBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));
    /** Secrets step 5: the service lift down to the Off-Plan floors. */
    public static final RegistryObject<com.jams.relicforge.secret.ServiceLiftBlock> SERVICE_LIFT = BLOCKS.register("service_lift",
            () -> new com.jams.relicforge.secret.ServiceLiftBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));
    /** Secrets: the Staff Lounge's handle-less door and its vending counter. */
    public static final RegistryObject<com.jams.relicforge.secret.LoungeDoorBlock> LOUNGE_DOOR = BLOCKS.register("lounge_door",
            () -> new com.jams.relicforge.secret.LoungeDoorBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD).strength(-1f, 3600000f).sound(SoundType.WOOD).noLootTable()));
    public static final RegistryObject<com.jams.relicforge.secret.LoungeVendorBlock> LOUNGE_VENDOR = BLOCKS.register("lounge_vendor",
            () -> new com.jams.relicforge.secret.LoungeVendorBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).lightLevel(s -> 7).noLootTable()));
    /** The Withheld Index: a Vault's handle-less door (its seal's site) and its Index Cabinet. */
    public static final RegistryObject<com.jams.relicforge.withheld.VaultDoorBlock> VAULT_DOOR = BLOCKS.register("vault_door",
            () -> new com.jams.relicforge.withheld.VaultDoorBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable()));
    public static final RegistryObject<com.jams.relicforge.withheld.IndexCabinetBlock> INDEX_CABINET = BLOCKS.register("index_cabinet",
            () -> new com.jams.relicforge.withheld.IndexCabinetBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));
    /** Secrets: a Department Head's portrait (its weakness seal) and a thin place's wall. */
    public static final RegistryObject<com.jams.relicforge.secret.HeadPortraitBlock> HEAD_PORTRAIT = BLOCKS.register("head_portrait",
            () -> new com.jams.relicforge.secret.HeadPortraitBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD).strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noCollission().noLootTable()));
    public static final RegistryObject<com.jams.relicforge.secret.ThinWallBlock> THIN_WALL = BLOCKS.register("thin_wall",
            () -> new com.jams.relicforge.secret.ThinWallBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND).strength(-1f, 3600000f).sound(SoundType.WOOL).noLootTable()));
    /** Secrets step 6: clue carriers, a House Script notice plate (on a wall) and a brass desk bell (on a floor). */
    public static final RegistryObject<com.jams.relicforge.secret.ClueBlock> HOUSE_NOTICE = BLOCKS.register("house_notice",
            () -> new com.jams.relicforge.secret.ClueBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noCollission().noLootTable(), com.jams.relicforge.secret.ClueBlock.Look.NOTICE));
    public static final RegistryObject<com.jams.relicforge.secret.ClueBlock> HOUSE_BELL = BLOCKS.register("house_bell",
            () -> new com.jams.relicforge.secret.ClueBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable(), com.jams.relicforge.secret.ClueBlock.Look.BELL));
    /** S20 (rf657): a steel shutter rolled down over a dealt lair's doorway. */
    public static final RegistryObject<Block> LAIR_SHUTTER = BLOCKS.register("lair_shutter",
            () -> new Block(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));
    /** The carriers pass (rf653): a split-flap board, a cut stone and a stencil lamp. */
    public static final RegistryObject<com.jams.relicforge.secret.ClueBlock> HOUSE_FLAPS = BLOCKS.register("house_flaps",
            () -> new com.jams.relicforge.secret.ClueBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noCollission().noLootTable(), com.jams.relicforge.secret.ClueBlock.Look.FLAPS));
    public static final RegistryObject<com.jams.relicforge.secret.ClueBlock> CUT_STONE = BLOCKS.register("cut_stone",
            () -> new com.jams.relicforge.secret.ClueBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE).strength(-1f, 3600000f).sound(SoundType.STONE).noLootTable(), com.jams.relicforge.secret.ClueBlock.Look.STONE));
    public static final RegistryObject<com.jams.relicforge.secret.StencilLampBlock> STENCIL_LAMP = BLOCKS.register("stencil_lamp",
            () -> new com.jams.relicforge.secret.StencilLampBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD).strength(-1f, 3600000f).sound(SoundType.LANTERN).noOcclusion().noCollission().noLootTable()
                    .lightLevel(st -> st.getValue(com.jams.relicforge.secret.StencilLampBlock.LIT) ? 9 : 0)));
    public static final RegistryObject<com.jams.relicforge.secret.ContainmentValveBlock> CONTAINMENT_VALVE = BLOCKS.register("containment_valve",
            () -> new com.jams.relicforge.secret.ContainmentValveBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED).strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable()));
    public static final RegistryObject<com.jams.relicforge.secret.RecordsCabinetBlock> RECORDS_CABINET = BLOCKS.register("records_cabinet",
            () -> new com.jams.relicforge.secret.RecordsCabinetBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));

    // --- rf172: the Hotel's lobbies, lounges, atriums and dumbwaiters. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.FluorescentPanelBlock> HUNG_CHANDELIER = BLOCKS.register("hung_chandelier",
            () -> new com.jams.relicforge.backrooms.FluorescentPanelBlock(backrooms(MapColor.GOLD, SoundType.GLASS).noOcclusion().noCollission(), 15));
    public static final RegistryObject<com.jams.relicforge.backrooms.HotelFixtureBlock> HOTEL_FIXTURE = BLOCKS.register("hotel_fixture",
            () -> new com.jams.relicforge.backrooms.HotelFixtureBlock(backrooms(MapColor.COLOR_BROWN, SoundType.WOOD).noOcclusion()));

    // --- The Mall's polish: concourse furniture, shop signs, escalators. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.MallDecorBlock> MALL_DECOR = BLOCKS.register("mall_decor",
            () -> new com.jams.relicforge.backrooms.MallDecorBlock(backrooms(MapColor.QUARTZ, SoundType.METAL).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFacingBlock> MALL_SIGN = BLOCKS.register("mall_sign",
            () -> new com.jams.relicforge.backrooms.BackroomsFacingBlock(backrooms(MapColor.SAND, SoundType.STONE)));
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFacingBlock> MALL_SIGN_LIT = BLOCKS.register("mall_sign_lit",
            () -> new com.jams.relicforge.backrooms.BackroomsFacingBlock(backrooms(MapColor.SAND, SoundType.STONE).lightLevel(s -> 9)));
    public static final RegistryObject<com.jams.relicforge.backrooms.EscalatorBlock> MALL_ESCALATOR = BLOCKS.register("mall_escalator",
            () -> new com.jams.relicforge.backrooms.EscalatorBlock(() -> MALL_TILE.get().defaultBlockState(),
                    backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));

    // --- the Abyss (Abyss step 1): air bladders, the Pool Rooms' deep-end drain, the Abyss's props. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.AirBladderBlock> AIR_BLADDER = BLOCKS.register("air_bladder",
            () -> new com.jams.relicforge.backrooms.AirBladderBlock(backrooms(MapColor.TERRACOTTA_WHITE, SoundType.SLIME_BLOCK).noOcclusion()
                    .lightLevel(com.jams.relicforge.backrooms.AirBladderBlock::light).randomTicks()));
    public static final RegistryObject<com.jams.relicforge.backrooms.DeepEndDrainBlock> DEEP_END_DRAIN = BLOCKS.register("deep_end_drain",
            () -> new com.jams.relicforge.backrooms.DeepEndDrainBlock(backrooms(MapColor.COLOR_GRAY, SoundType.METAL)));
    public static final RegistryObject<com.jams.relicforge.backrooms.AbyssPropBlock> ABYSS_PROP = BLOCKS.register("abyss_prop",
            () -> new com.jams.relicforge.backrooms.AbyssPropBlock(backrooms(MapColor.METAL, SoundType.CHAIN)
                    .lightLevel(com.jams.relicforge.backrooms.AbyssPropBlock::light)));

    // --- rf176: the Pool Rooms' halls. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.PoolFixtureBlock> POOL_FIXTURE = BLOCKS.register("pool_fixture",
            () -> new com.jams.relicforge.backrooms.PoolFixtureBlock(backrooms(MapColor.SNOW, SoundType.STONE)));
    /** A pool lounger (rf180): its foot, and its head with the back reclined. */
    public static final RegistryObject<com.jams.relicforge.backrooms.BackroomsFurnitureBlock> POOL_LOUNGER = BLOCKS.register("pool_lounger",
            () -> new com.jams.relicforge.backrooms.BackroomsFurnitureBlock(backrooms(MapColor.SNOW, SoundType.METAL).noOcclusion(), null,
                    Block.box(1, 0, 0, 15, 7, 16), Block.box(1, 0, 0, 15, 12, 16)));
    /** Pool tile under a film of water (rf282, the Wet Floor motif lends it a moment): slippery, and never kept. */
    public static final RegistryObject<Block> WET_TILE = BLOCKS.register("wet_tile",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1.5f, 6f).sound(SoundType.STONE)
                    .friction(0.98f).noLootTable()));
    /** P7b: the Parkade's Oil Slick, lent under what it hits: black, sheened and as slippery as wet tile. */
    public static final RegistryObject<Block> OIL_SLICK = BLOCKS.register("oil_slick",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6f).sound(SoundType.MUD)
                    .friction(0.98f).noLootTable()));

    // --- Polish pass: the School's, the Library's and the Parkade's own furniture. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.SchoolFixtureBlock> SCHOOL_FIXTURE = BLOCKS.register("school_fixture",
            () -> new com.jams.relicforge.backrooms.SchoolFixtureBlock(backrooms(MapColor.WOOD, SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.LibraryFixtureBlock> LIBRARY_FIXTURE = BLOCKS.register("library_fixture",
            () -> new com.jams.relicforge.backrooms.LibraryFixtureBlock(backrooms(MapColor.WOOD, SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.ParkadeFixtureBlock> PARKADE_FIXTURE = BLOCKS.register("parkade_fixture",
            () -> new com.jams.relicforge.backrooms.ParkadeFixtureBlock(backrooms(MapColor.STONE, SoundType.METAL).noOcclusion()));

    // --- Backrooms generation steps 1 and 2 (2026-10-25): what hangs on the Lobby's walls and stands in its rooms. ---

    public static final RegistryObject<com.jams.relicforge.backrooms.OfficeFixtureBlock> OFFICE_FIXTURE = BLOCKS.register("office_fixture",
            () -> new com.jams.relicforge.backrooms.OfficeFixtureBlock(backrooms(MapColor.SAND, SoundType.WOOD).noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.backrooms.LobbyFurnitureBlock> LOBBY_FURNITURE = BLOCKS.register("lobby_furniture",
            () -> new com.jams.relicforge.backrooms.LobbyFurnitureBlock(backrooms(MapColor.METAL, SoundType.METAL).noOcclusion()));

    // --- The Blight, step 4: Hives. ---

    /** A Hive's Heart: break it and the Hive collapses. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightHeartBlock> BLIGHT_HEART = BLOCKS.register("blight_heart",
            () -> new com.jams.relicforge.blight.block.BlightHeartBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(30f, 1200f).sound(SoundType.SCULK_CATALYST).lightLevel(s -> 12).pushReaction(PushReaction.BLOCK)
                    .noLootTable()));
    /** Black chitin, the Heart's chamber walls. */
    public static final RegistryObject<Block> BLIGHT_CHITIN = BLOCKS.register("blight_chitin",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(3f, 6f)
                    .sound(ModSoundTypes.CHITIN).requiresCorrectToolForDrops()));
    /** Comb: chitin cells with the Hive's light in them. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLitBlock> BLIGHT_COMB = BLOCKS.register("blight_comb",
            () -> new com.jams.relicforge.blight.block.BlightLitBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(2f, 4f).sound(ModSoundTypes.CHITIN).lightLevel(s -> 5)));
    /** Veins creeping over a territory; they grow into air and take nothing. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightVeinBlock> BLIGHT_VEIN = BLOCKS.register("blight_vein",
            () -> new com.jams.relicforge.blight.block.BlightVeinBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .noCollission().strength(0.2f).sound(SoundType.SCULK_VEIN).lightLevel(s -> 2).replaceable()
                    .pushReaction(PushReaction.DESTROY).noLootTable()));
    /** A victim wrapped in threads, re-emerging blighted. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightCocoonBlock> BLIGHT_COCOON = BLOCKS.register("blight_cocoon",
            () -> new com.jams.relicforge.blight.block.BlightCocoonBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
                    .strength(0.8f).sound(SoundType.WOOL).noOcclusion().lightLevel(s -> 4).pushReaction(PushReaction.DESTROY)
                    .noLootTable()));

    /** A Summons (tone-down T6A): where a Crew last broke a Heart; strike it and the Hive Mind answers. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightSummonsBlock> BLIGHT_SUMMONS = BLOCKS.register("blight_summons",
            () -> new com.jams.relicforge.blight.block.BlightSummonsBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(18f, 1200f).sound(SoundType.SCULK_SHRIEKER).lightLevel(s -> 12).pushReaction(PushReaction.BLOCK)
                    .noOcclusion().noLootTable()));
    /** A planted Heart Seed (tone-down T3A): a Hive roots here after a night. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightHeartSeedBlock> BLIGHT_HEART_SEED = BLOCKS.register("blight_heart_seed",
            () -> new com.jams.relicforge.blight.block.BlightHeartSeedBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(1.5f, 6f).sound(SoundType.SCULK_CATALYST).lightLevel(s -> 6).pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    // --- The Blight, part 2: Holds. ---

    /** Burning resin: a Gut's floor, and the walls you cut through. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightResinBlock> BLIGHT_RESIN = BLOCKS.register("blight_resin",
            () -> new com.jams.relicforge.blight.block.BlightResinBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE)
                    .strength(1.5f, 3f).sound(SoundType.HONEY_BLOCK).speedFactor(0.45f).lightLevel(s -> 6)));
    /** A Hold's resin seal: the way down, the way up, an Ossuary's door. Its Knot opens it. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightSealBlock> BLIGHT_SEAL = BLOCKS.register("blight_seal",
            () -> new com.jams.relicforge.blight.block.BlightSealBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1f, 3_600_000f).sound(SoundType.SCULK_CATALYST).lightLevel(s -> 7).pushReaction(PushReaction.BLOCK)
                    .noLootTable().noOcclusion()));
    /** A Breach Gate (part 5, the Annex): a key opens it onto a fresh region of the Annex. */
    public static final RegistryObject<com.jams.relicforge.blight.annex.BreachGateBlock> BREACH_GATE = BLOCKS.register("breach_gate",
            () -> new com.jams.relicforge.blight.annex.BreachGateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(30f, 1200f).requiresCorrectToolForDrops().sound(SoundType.SCULK_CATALYST).lightLevel(s -> s.getValue(com.jams.relicforge.blight.annex.BreachGateBlock.OPEN) ? 12 : 4)
                    .pushReaction(PushReaction.BLOCK).noOcclusion()));
    /** A death cache in the Annex (part 5, step 2): a fallen player's own things, waiting for their party. */
    public static final RegistryObject<com.jams.relicforge.blight.annex.AnnexCacheBlock> ANNEX_CACHE = BLOCKS.register("annex_cache",
            () -> new com.jams.relicforge.blight.annex.AnnexCacheBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1f, 3_600_000f).sound(SoundType.SCULK_CATALYST).lightLevel(s -> 9).pushReaction(PushReaction.BLOCK)
                    .noLootTable().noOcclusion()));
    /** A Ward Lantern (part 5, step 2): in the Annex, a bubble the Annex ignores for two minutes; burns out and is gone. */
    public static final RegistryObject<com.jams.relicforge.blight.annex.WardLanternBlock> WARD_LANTERN = BLOCKS.register("ward_lantern",
            () -> new com.jams.relicforge.blight.annex.WardLanternBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .forceSolidOn().strength(3.5f).sound(SoundType.LANTERN).lightLevel(s -> 15).noOcclusion()
                    .pushReaction(PushReaction.DESTROY)));
    /** A Hold floor's Knot: cut it to open the floor's seals. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightKnotBlock> BLIGHT_KNOT = BLOCKS.register("blight_knot",
            () -> new com.jams.relicforge.blight.block.BlightKnotBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(18f, 1200f).sound(SoundType.SCULK_SHRIEKER).lightLevel(s -> 11).pushReaction(PushReaction.BLOCK)
                    .noLootTable()));

    /** A Hold window's pane (E2): in the Knot chamber's wall, the Annex through it. Unbreakable; nothing drops. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightWindowBlock> BLIGHT_WINDOW = BLOCKS.register("blight_window",
            () -> new com.jams.relicforge.blight.block.BlightWindowBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1f, 3_600_000f).sound(SoundType.GLASS).lightLevel(s -> 6).pushReaction(PushReaction.BLOCK)
                    .noLootTable()));

    /** A Ledger board (rf228): Blight contracts, and a village Warden's job site. */
    public static final RegistryObject<com.jams.relicforge.blight.block.LedgerBoardBlock> LEDGER_BOARD = BLOCKS.register("ledger_board",
            () -> new com.jams.relicforge.blight.block.LedgerBoardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(2f, 3f).sound(SoundType.WOOD).noOcclusion().ignitedByLava()));

    // --- The Blight, part 3: Hegemons. ---

    /** The Model (rf230): a Hegemon's trophy, drawn from its genome over a plinth. */
    public static final RegistryObject<com.jams.relicforge.blight.block.HegemonModelBlock> BLIGHT_MODEL = BLOCKS.register("blight_model",
            () -> new com.jams.relicforge.blight.block.HegemonModelBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
                    .strength(1.5f, 6f).sound(SoundType.WOOD).noOcclusion().lightLevel(s -> 6)));

    /** Lattice: what a Hegemon builds in its Crucible (and the hall's scaffolds). Unbreakable; it takes its own down. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLatticeBlock> BLIGHT_LATTICE = BLOCKS.register("blight_lattice",
            () -> new com.jams.relicforge.blight.block.BlightLatticeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1f, 3_600_000f).sound(SoundType.BASALT).lightLevel(s -> 2).pushReaction(PushReaction.BLOCK)
                    .noLootTable().noOcclusion()));
    /** A Crucible's conduit: while lit, the part it feeds regrows plates and cages. As tough as a Knot. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightConduitBlock> BLIGHT_CONDUIT = BLOCKS.register("blight_conduit",
            () -> new com.jams.relicforge.blight.block.BlightConduitBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(12f, 1200f).sound(SoundType.SCULK_SHRIEKER).lightLevel(s -> s.getValue(com.jams.relicforge.blight.block.BlightConduitBlock.LIT) ? 9 : 0)
                    .pushReaction(PushReaction.BLOCK).noLootTable().noOcclusion()));

    // --- The Blight, part 4: the Works' block set (rf205). ---

    private static BlockBehaviour.Properties blightWork(SoundType sound, float strength) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(strength, strength * 2)
                .sound(sound).requiresCorrectToolForDrops();
    }

    /** Plating: machined panels, one to every 2x2 blocks, a lit boss at the middle (TiledModel picks the quarter). */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLitBlock> BLIGHT_PLATING = BLOCKS.register("blight_plating",
            () -> new com.jams.relicforge.blight.block.BlightLitBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).lightLevel(s -> 2)));
    /** Chitin stairs, slabs and walls, in the small plates. */
    public static final RegistryObject<net.minecraft.world.level.block.StairBlock> BLIGHT_CHITIN_STAIRS = BLOCKS.register("blight_chitin_stairs",
            () -> new net.minecraft.world.level.block.StairBlock(() -> BLIGHT_CHITIN.get().defaultBlockState(), blightWork(ModSoundTypes.CHITIN, 3f)));
    public static final RegistryObject<net.minecraft.world.level.block.SlabBlock> BLIGHT_CHITIN_SLAB = BLOCKS.register("blight_chitin_slab",
            () -> new net.minecraft.world.level.block.SlabBlock(blightWork(ModSoundTypes.CHITIN, 3f)));
    public static final RegistryObject<net.minecraft.world.level.block.WallBlock> BLIGHT_CHITIN_WALL = BLOCKS.register("blight_chitin_wall",
            () -> new net.minecraft.world.level.block.WallBlock(blightWork(ModSoundTypes.CHITIN, 3f).forceSolidOn()));
    /** A ribbed pillar, on any axis. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightPillarBlock> BLIGHT_PILLAR = BLOCKS.register("blight_pillar",
            () -> new com.jams.relicforge.blight.block.BlightPillarBlock(blightWork(SoundType.BASALT, 4f).lightLevel(s -> 2)));
    /** Truss: an open X-braced frame. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLitBlock> BLIGHT_TRUSS = BLOCKS.register("blight_truss",
            () -> new com.jams.relicforge.blight.block.BlightLitBlock(blightWork(SoundType.BASALT, 2.5f).noOcclusion().forceSolidOn().lightLevel(s -> 1)));
    /** A strut: a thin post. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightStrutBlock> BLIGHT_STRUT = BLOCKS.register("blight_strut",
            () -> new com.jams.relicforge.blight.block.BlightStrutBlock(blightWork(SoundType.BASALT, 2.5f).noOcclusion().forceSolidOn()));
    /** A gantry: a walkable grate. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightGantryBlock> BLIGHT_GANTRY = BLOCKS.register("blight_gantry",
            () -> new com.jams.relicforge.blight.block.BlightGantryBlock(blightWork(SoundType.NETHERITE_BLOCK, 2.5f).noOcclusion().forceSolidOn()));
    /** A conduit pipe, joining its neighbours, light pulsing along it. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightPipeBlock> BLIGHT_PIPE = BLOCKS.register("blight_pipe",
            () -> new com.jams.relicforge.blight.block.BlightPipeBlock(blightWork(SoundType.NETHERITE_BLOCK, 2.5f).noOcclusion().forceSolidOn()
                    .lightLevel(s -> s.getValue(com.jams.relicforge.blight.block.BlightPipeBlock.DARK) ? 0 : 3)));
    /** A membrane: a translucent pane of the Hive's light. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightMembraneBlock> BLIGHT_MEMBRANE = BLOCKS.register("blight_membrane",
            () -> new com.jams.relicforge.blight.block.BlightMembraneBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(1f, 2f).sound(SoundType.HONEY_BLOCK).noOcclusion().isViewBlocking((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).lightLevel(s -> 4)));
    /** A glyph plate: one glyph of its Hive's writing, picked from its position (TiledModel). */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLitBlock> BLIGHT_GLYPH = BLOCKS.register("blight_glyph",
            () -> new com.jams.relicforge.blight.block.BlightLitBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).lightLevel(s -> 2)));
    /** A grille: a vent breathing light. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLitBlock> BLIGHT_GRILLE = BLOCKS.register("blight_grille",
            () -> new com.jams.relicforge.blight.block.BlightLitBlock(blightWork(SoundType.NETHERITE_BLOCK, 3f).lightLevel(s -> 6)));
    /** A lens: a crystal of the Hive's light in a cradle. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightLensBlock> BLIGHT_LENS = BLOCKS.register("blight_lens",
            () -> new com.jams.relicforge.blight.block.BlightLensBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(2f, 6f).sound(SoundType.AMETHYST).noOcclusion().forceSolidOn().lightLevel(s -> 12)));
    /** A rotor: a ring that turns round its axle. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightRotorBlock> BLIGHT_ROTOR = BLOCKS.register("blight_rotor",
            () -> new com.jams.relicforge.blight.block.BlightRotorBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).noOcclusion().forceSolidOn().lightLevel(s -> 4)));
    /** A sleeping Tender (rf211): a plating panel with its seams lit as a star; broken out of the wall it dies, and drops nothing. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightSleeperBlock> BLIGHT_SLEEPER = BLOCKS.register("blight_sleeper",
            () -> new com.jams.relicforge.blight.block.BlightSleeperBlock(blightWork(SoundType.NETHERITE_BLOCK, 3f).lightLevel(s -> 2)));

    // --- The Blight, part 4 step 4: the defences (rf214). None drops anything: they are the Hive's, and grow back. ---

    /** A Ward pylon's core: while it and its neighbour stand, a beam and a shield membrane run between them. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightWardBlock> BLIGHT_WARD = BLOCKS.register("blight_ward",
            () -> new com.jams.relicforge.blight.block.BlightWardBlock(blightWork(SoundType.NETHERITE_BLOCK, 6f).lightLevel(s -> 10)));
    /** A lens turret: locks on, an aiming line brightening, then a beam. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightTurretBlock> BLIGHT_TURRET = BLOCKS.register("blight_turret",
            () -> new com.jams.relicforge.blight.block.BlightTurretBlock(blightWork(SoundType.AMETHYST, 3f).noOcclusion().forceSolidOn().lightLevel(s -> 9)));
    /** A gallery mortar: lobs shards that burst in a ring. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightMortarBlock> BLIGHT_MORTAR = BLOCKS.register("blight_mortar",
            () -> new com.jams.relicforge.blight.block.BlightMortarBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).noOcclusion().forceSolidOn().lightLevel(s -> 6)));
    /** A sentry port: the gallery's cradle for its sentries. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightPortBlock> BLIGHT_PORT = BLOCKS.register("blight_port",
            () -> new com.jams.relicforge.blight.block.BlightPortBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).noOcclusion().forceSolidOn().lightLevel(s -> 6)));
    /** A thorn cell: lit comb that flares and spikes under a noticed intruder. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightThornBlock> BLIGHT_THORN = BLOCKS.register("blight_thorn",
            () -> new com.jams.relicforge.blight.block.BlightThornBlock(blightWork(SoundType.SCULK, 3f).noOcclusion()
                    .lightLevel(s -> switch (s.getValue(com.jams.relicforge.blight.block.BlightThornBlock.PHASE)) { case 1 -> 12; case 2 -> 9; case 3 -> 1; default -> 5; })));
    /** A tether post: spins up and roots you with a filament. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightTetherBlock> BLIGHT_TETHER = BLOCKS.register("blight_tether",
            () -> new com.jams.relicforge.blight.block.BlightTetherBlock(blightWork(SoundType.NETHERITE_BLOCK, 3f).noOcclusion().forceSolidOn()
                    .lightLevel(s -> s.getValue(com.jams.relicforge.blight.block.BlightTetherBlock.SPIN) ? 11 : 4)));
    /** A shield membrane: the Ward's wall, unbreakable while its pylons stand. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightShieldBlock> BLIGHT_SHIELD = BLOCKS.register("blight_shield",
            () -> new com.jams.relicforge.blight.block.BlightShieldBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(-1f, 3_600_000f).sound(SoundType.HONEY_BLOCK).noOcclusion().isViewBlocking((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isValidSpawn((s, l, p, t) -> false).lightLevel(s -> 6)
                    .pushReaction(PushReaction.BLOCK).noLootTable()));

    /** A specimen case (rf217): membrane round one of everything the Hive has eaten, in the Index. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightSpecimenBlock> BLIGHT_SPECIMEN = BLOCKS.register("blight_specimen",
            () -> new com.jams.relicforge.blight.block.BlightSpecimenBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(1f, 2f).sound(SoundType.HONEY_BLOCK).noOcclusion().isViewBlocking((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).lightLevel(s -> 5)));

    /** Plating with a body fused into its face (rf219): one of what the Hive ate, plated over, breathing on the beat. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightBodyBlock> BLIGHT_BODY = BLOCKS.register("blight_body",
            () -> new com.jams.relicforge.blight.block.BlightBodyBlock(blightWork(SoundType.NETHERITE_BLOCK, 4f).lightLevel(s -> 2)));

    /** A vent through a Work's wall (rf222): Tenders pass through it, nothing else does. */
    public static final RegistryObject<com.jams.relicforge.blight.block.BlightVentBlock> BLIGHT_VENT = BLOCKS.register("blight_vent",
            () -> new com.jams.relicforge.blight.block.BlightVentBlock(blightWork(SoundType.NETHERITE_BLOCK, 3f).lightLevel(s -> 2)
                    .isSuffocating((s, l, p) -> false).noOcclusion()));   // a 3D mouth with a strip curtain (photo booth 2026-12-07)

    /** Every block of the Works' set that carries the Hive's aspect (for the colour handler). */
    public static java.util.List<Block> blightAspected() {
        return java.util.List.of(BLIGHT_PLATING.get(), BLIGHT_PILLAR.get(), BLIGHT_TRUSS.get(), BLIGHT_PIPE.get(), BLIGHT_MEMBRANE.get(),
                BLIGHT_GLYPH.get(), BLIGHT_GRILLE.get(), BLIGHT_LENS.get(), BLIGHT_ROTOR.get(), BLIGHT_SLEEPER.get(),
                BLIGHT_WARD.get(), BLIGHT_TURRET.get(), BLIGHT_MORTAR.get(), BLIGHT_PORT.get(), BLIGHT_THORN.get(), BLIGHT_TETHER.get(),
                BLIGHT_SHIELD.get(), BLIGHT_SPECIMEN.get(), BLIGHT_BODY.get(), BLIGHT_VENT.get());
    }

    /**
     * The Conservator (Vault dungeons step 2): a protected block's ghost while it regrows (passable, unbreakable, drops
     * nothing), and the House's own Conservator, the Font that feeds it without end and the conduit between them. None
     * can be had in survival; the House blocks drop nothing.
     */
    public static final RegistryObject<com.jams.relicforge.rune.conserve.PreservedGhostBlock> PRESERVED_GHOST = BLOCKS.register("preserved_ghost",
            () -> new com.jams.relicforge.rune.conserve.PreservedGhostBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE)
                    .strength(-1f, 3600000f).noCollission().noOcclusion().forceSolidOn().pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.AMETHYST).noLootTable().isValidSpawn((s, l, p, e) -> false).isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)));
    public static final RegistryObject<com.jams.relicforge.rune.conserve.HouseConservatorBlock> HOUSE_CONSERVATOR = BLOCKS.register("house_conservator",
            () -> new com.jams.relicforge.rune.conserve.HouseConservatorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
                    .strength(6f, 12f).sound(SoundType.DEEPSLATE_BRICKS).lightLevel(s -> 4).noLootTable().noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.rune.conserve.HouseFontBlock> HOUSE_FONT = BLOCKS.register("house_font",
            () -> new com.jams.relicforge.rune.conserve.HouseFontBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(5f, 12f).sound(SoundType.AMETHYST).lightLevel(s -> 11).noLootTable()));
    public static final RegistryObject<Block> HOUSE_CONDUIT = BLOCKS.register("house_conduit",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(3f, 8f)
                    .sound(SoundType.COPPER).noLootTable()));
    /** Vault dungeons step 4: a wing's locked gate (opened only by its numbered key; unbreakable). */
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.StacksGateBlock> STACKS_GATE = BLOCKS.register("stacks_gate",
            () -> new com.jams.relicforge.withheld.stacks.StacksGateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(-1f, 3600000f).sound(SoundType.CHAIN).noOcclusion().noLootTable().isValidSpawn((st, l, p, e) -> false)));
    /** Vault dungeons step 5, the Fly Loft's puzzle pieces: sandbags, pin rails, the arbor and its flown doors, flown decks and hand lines. */
    /** Thread D (D6 A): planks nailed across a doorway; Ground Zero hordes must break them to pass. */
    public static final RegistryObject<com.jams.relicforge.city.goods.BarricadeBoardsBlock> BARRICADE_BOARDS = BLOCKS.register("barricade_boards",
            () -> new com.jams.relicforge.city.goods.BarricadeBoardsBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 3f)
                    .sound(SoundType.WOOD).noOcclusion().ignitedByLava()));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.SandbagBlock> SANDBAG = BLOCKS.register("sandbag",
            () -> new com.jams.relicforge.withheld.rigging.loft.SandbagBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(1.5f, 6f)
                    .sound(SoundType.WOOL).noLootTable()));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.PinRailBlock> PIN_RAIL = BLOCKS.register("pin_rail",
            () -> new com.jams.relicforge.withheld.rigging.loft.PinRailBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f, 6f)
                    .sound(SoundType.WOOD).noOcclusion().noLootTable()));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.ArborBlock> ARBOR = BLOCKS.register("arbor",
            () -> new com.jams.relicforge.withheld.rigging.loft.ArborBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noLootTable().noOcclusion()));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.FlyDoorBlock> FLY_DOOR = BLOCKS.register("fly_door",
            () -> new com.jams.relicforge.withheld.rigging.loft.FlyDoorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 3600000f)
                    .sound(SoundType.WOOD).noLootTable().isValidSpawn((st, l, p, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.FlyDeckBlock> FLY_DECK = BLOCKS.register("fly_deck",
            () -> new com.jams.relicforge.withheld.rigging.loft.FlyDeckBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 3600000f)
                    .sound(SoundType.WOOD).noLootTable()));
    public static final RegistryObject<com.jams.relicforge.withheld.rigging.loft.HandLineBlock> HAND_LINE = BLOCKS.register("hand_line",
            () -> new com.jams.relicforge.withheld.rigging.loft.HandLineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(-1f, 3600000f)
                    .sound(SoundType.WOOL).noOcclusion().noCollission().noLootTable()));
    /** Vault dungeons step 6: the other wings' shutters and puzzle pieces (all unbreakable; operator tab). */
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.ShutterBlock> SHEETING = BLOCKS.register("sheeting",
            () -> new com.jams.relicforge.withheld.stacks.ShutterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(-1f, 3600000f)
                    .sound(SoundType.WOOL).noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.ShutterBlock> PIPE_GRATE = BLOCKS.register("pipe_grate",
            () -> new com.jams.relicforge.withheld.stacks.ShutterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.ShutterBlock> WOVEN_SCREEN = BLOCKS.register("woven_screen",
            () -> new com.jams.relicforge.withheld.stacks.ShutterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(-1f, 3600000f)
                    .sound(SoundType.WOOL).noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.ShutterBlock> FILING_SHUTTER = BLOCKS.register("filing_shutter",
            () -> new com.jams.relicforge.withheld.stacks.ShutterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.SignoffSheetBlock> SIGNOFF_SHEET = BLOCKS.register("signoff_sheet",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.SignoffSheetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(-1f, 3600000f)
                    .sound(SoundType.WOOL).noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.ValveBlock> VALVE = BLOCKS.register("valve",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.ValveBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.StrandPegBlock> STRAND_PEG = BLOCKS.register("strand_peg",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.StrandPegBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(-1f, 3600000f)
                    .sound(SoundType.WOOD).noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.BallastCockBlock> BALLAST_COCK = BLOCKS.register("ballast_cock",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.BallastCockBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.ConveyorBlock> CONVEYOR = BLOCKS.register("conveyor",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.ConveyorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.PressBlock> PRESS = BLOCKS.register("press",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.PressBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<Block> PRESS_HEAD = BLOCKS.register("press_head",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.CellPlateBlock> CELL_PLATE = BLOCKS.register("cell_plate",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.CellPlateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.DrawerBlock> DRAWER = BLOCKS.register("drawer",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.DrawerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(-1f, 3600000f)
                    .sound(SoundType.WOOD).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.puzzle.DrawerHandleBlock> DRAWER_HANDLE = BLOCKS.register("drawer_handle",
            () -> new com.jams.relicforge.withheld.stacks.puzzle.DrawerHandleBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f)
                    .sound(SoundType.METAL).noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));

    // --- rf797: what every wing's rooms can hold (lamp rings, false tiles, dart slots, the watch, kettles, dust sheets). ---
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.HouseLampBlock> HOUSE_LAMP = BLOCKS.register("wing_lamp",
            () -> new com.jams.relicforge.withheld.stacks.element.HouseLampBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(-1f, 3600000f)
                    .sound(SoundType.LANTERN).noOcclusion().noCollission().lightLevel(st -> st.getValue(com.jams.relicforge.withheld.stacks.element.HouseLampBlock.LIT) ? 12 : 0).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<Block> HOUSE_TILE = BLOCKS.register("house_tile",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(-1f, 3600000f).sound(SoundType.DEEPSLATE_TILES).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.FalseTileBlock> FALSE_TILE = BLOCKS.register("false_tile",
            () -> new com.jams.relicforge.withheld.stacks.element.FalseTileBlock(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(-1f, 3600000f).sound(SoundType.DEEPSLATE_TILES)
                    .dynamicShape().noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.DartSlotBlock> DART_SLOT = BLOCKS.register("dart_slot",
            () -> new com.jams.relicforge.withheld.stacks.element.DartSlotBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(-1f, 3600000f).sound(SoundType.STONE).noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.MusterPlateBlock> MUSTER_PLATE = BLOCKS.register("muster_plate",
            () -> new com.jams.relicforge.withheld.stacks.element.MusterPlateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(-1f, 3600000f).sound(SoundType.METAL)
                    .noOcclusion().noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.KettleBlock> STAFF_KETTLE = BLOCKS.register("staff_kettle",
            () -> new com.jams.relicforge.withheld.stacks.element.KettleBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1f, 3600000f).sound(SoundType.LANTERN).noOcclusion().noLootTable().isValidSpawn((st, l, q, e) -> false)));
    public static final RegistryObject<com.jams.relicforge.withheld.stacks.element.DustSheetBlock> DUST_SHEET = BLOCKS.register("dust_sheet",
            () -> new com.jams.relicforge.withheld.stacks.element.DustSheetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(-1f, 3600000f).sound(SoundType.WOOL)
                    .noCollission().noLootTable().isValidSpawn((st, l, q, e) -> false)));

    private static net.minecraft.world.phys.shapes.VoxelShape painting() {
        return Block.box(0, 0, 14.5, 16, 16, 16);
    }

    static {
        StationPartBlocks.blocks(); // rf765: every station part's own block
        DecorBlocks.blocks(); // plan 05: the decor palette
        com.jams.relicforge.bloom.dress.BloomBlocks.blocks(); // outbreak thread G: the Bloom's growth
    }
}
