package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, RelicForge.MODID);

    @SuppressWarnings("DataFlowIssue") // the type argument to build() is only used by datafixers; null is standard
    public static final RegistryObject<BlockEntityType<RelicForgeBlockEntity>> RELIC_FORGE = BLOCK_ENTITIES.register("relic_forge",
            () -> BlockEntityType.Builder.of(RelicForgeBlockEntity::new, ModBlocks.RELIC_FORGE.get()).build(null));

    /** Quicksand (rf97d): remembers the block it was and when it sets. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.QuicksandBlockEntity>> QUICKSAND =
            BLOCK_ENTITIES.register("quicksand", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.QuicksandBlockEntity::new,
                    ModBlocks.QUICKSAND.get()).build(null));

    /** A Coupling (Create integration): the stone it holds and its coupled faces' buffers. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.coupling.CouplingBlockEntity>> COUPLING =
            BLOCK_ENTITIES.register("coupling", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.coupling.CouplingBlockEntity::new,
                    ModBlocks.COUPLING.get()).build(null));

    /** The five workshop stations: an empty block entity so the client can draw an upgraded one's gems. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.StationBlockEntity>> WORKSHOP_STATION =
            BLOCK_ENTITIES.register("workshop_station", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.StationBlockEntity::new,
                    ModBlocks.BELLOWS_FURNACE.get(), ModBlocks.FORGE_ANVIL.get(), ModBlocks.RESONANCE_ALTAR.get(),
                    ModBlocks.QUENCH_TROUGH.get(), ModBlocks.GRINDSTONE_MILL.get(),
                    ModBlocks.ARMOURERS_STAND.get(), ModBlocks.BALANCE_BEAM.get(), ModBlocks.LATHE.get(),
                    ModBlocks.STITCHING_FRAME.get(), ModBlocks.FITTERS_BENCH.get(),
                    ModBlocks.JEWELLERS_BENCH.get(), ModBlocks.INLAY_BENCH.get(), ModBlocks.WIRE_BENCH.get()).build(null));

    // rf750 (forging rework): stations and parts that hold items.
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.PartsRackBlockEntity>> PARTS_RACK =
            BLOCK_ENTITIES.register("parts_rack", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.PartsRackBlockEntity::new,
                    StationPartBlocks.BLOCKS.get("parts_rack").get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.ShelfBlockEntity>> SHELF =
            BLOCK_ENTITIES.register("forge_shelf", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.ShelfBlockEntity::new,
                    ModBlocks.SHELF.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.CastingTableBlockEntity>> CASTING_TABLE =
            BLOCK_ENTITIES.register("casting_table", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.CastingTableBlockEntity::new,
                    ModBlocks.CASTING_TABLE.get()).build(null));
    /** rf779d: joined Kiln Tanks draw their fuel as one column (client.workshop.KilnTankRenderer). */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.KilnTankBlockEntity>> KILN_TANK =
            BLOCK_ENTITIES.register("kiln_tank", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.KilnTankBlockEntity::new,
                    ModBlocks.KILN_TANK.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.SoulFontBlockEntity>> SOUL_FONT =
            BLOCK_ENTITIES.register("soul_font", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.SoulFontBlockEntity::new,
                    ModBlocks.SOUL_FONT.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.forge.PatternBenchBlockEntity>> PATTERN_BENCH =
            BLOCK_ENTITIES.register("pattern_bench", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.forge.PatternBenchBlockEntity::new,
                    ModBlocks.PATTERN_BENCH.get()).build(null));

    /** The Athanor, the alchemy lab's hub (rf113). */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.AthanorBlockEntity>> ATHANOR =
            BLOCK_ENTITIES.register("athanor", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.AthanorBlockEntity::new,
                    ModBlocks.ATHANOR.get()).build(null));

    /** A Blight cocoon: its victim and when it hatches. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightCocoonBlockEntity>> BLIGHT_COCOON =
            BLOCK_ENTITIES.register("blight_cocoon", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightCocoonBlockEntity::new,
                    ModBlocks.BLIGHT_COCOON.get()).build(null));

    /** A Blight rotor (rf205): its ring is drawn turning. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightWardBlockEntity>> BLIGHT_WARD =
            BLOCK_ENTITIES.register("blight_ward", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightWardBlockEntity::new,
                    ModBlocks.BLIGHT_WARD.get()).build(null));
    /** A Hold window's pane (E2): its view is drawn. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightWindowBlockEntity>> BLIGHT_WINDOW =
            BLOCK_ENTITIES.register("blight_window", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightWindowBlockEntity::new,
                    ModBlocks.BLIGHT_WINDOW.get()).build(null));
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightSpecimenBlockEntity>> BLIGHT_SPECIMEN =
            BLOCK_ENTITIES.register("blight_specimen", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightSpecimenBlockEntity::new,
                    ModBlocks.BLIGHT_SPECIMEN.get(), ModBlocks.BLIGHT_BODY.get()).build(null));
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightTurretBlockEntity>> BLIGHT_TURRET =
            BLOCK_ENTITIES.register("blight_turret", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightTurretBlockEntity::new,
                    ModBlocks.BLIGHT_TURRET.get()).build(null));
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.BlightRotorBlockEntity>> BLIGHT_ROTOR =
            BLOCK_ENTITIES.register("blight_rotor", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.BlightRotorBlockEntity::new,
                    ModBlocks.BLIGHT_ROTOR.get()).build(null));
    /** A region plaque over a Backrooms border doorway (secrets step 1): the wall it stands in for and both codes. */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.backrooms.RegionPlaqueBlockEntity>> REGION_PLAQUE =
            BLOCK_ENTITIES.register("region_plaque", () -> BlockEntityType.Builder.of(com.jams.relicforge.backrooms.RegionPlaqueBlockEntity::new,
                    ModBlocks.REGION_PLAQUE.get()).build(null));
    /** rf667: a House Sign (the Rosetta signage). */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.secret.HouseSignBlockEntity>> HOUSE_SIGN =
            BLOCK_ENTITIES.register("house_sign", () -> BlockEntityType.Builder.of(com.jams.relicforge.secret.HouseSignBlockEntity::new,
                    ModBlocks.HOUSE_SIGN.get()).build(null));
    /** An Incident Board (secrets step 3): its pins, threads, drawer and Key. */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.secret.IncidentBoardBlockEntity>> INCIDENT_BOARD =
            BLOCK_ENTITIES.register("incident_board", () -> BlockEntityType.Builder.of(com.jams.relicforge.secret.IncidentBoardBlockEntity::new,
                    ModBlocks.INCIDENT_BOARD.get()).build(null));
    /** Secrets step 4: a Staff Lift (a marker, so Backrooms rebuilds step round it) and a cell's release valve. */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.secret.StaffLiftBlockEntity>> STAFF_LIFT =
            BLOCK_ENTITIES.register("staff_lift", () -> BlockEntityType.Builder.of(com.jams.relicforge.secret.StaffLiftBlockEntity::new,
                    ModBlocks.STAFF_LIFT.get(), ModBlocks.SERVICE_LIFT.get(), ModBlocks.LOUNGE_DOOR.get()).build(null));
    /** Secrets step 6: a clue carrier (notice or bell). */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.secret.ClueBlockEntity>> CLUE =
            BLOCK_ENTITIES.register("clue", () -> BlockEntityType.Builder.of(com.jams.relicforge.secret.ClueBlockEntity::new,
                    ModBlocks.HOUSE_NOTICE.get(), ModBlocks.HOUSE_BELL.get(),
                    ModBlocks.HOUSE_FLAPS.get(), ModBlocks.CUT_STONE.get(), ModBlocks.STENCIL_LAMP.get()).build(null));
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.secret.ContainmentValveBlockEntity>> CONTAINMENT_VALVE =
            BLOCK_ENTITIES.register("containment_valve", () -> BlockEntityType.Builder.of(com.jams.relicforge.secret.ContainmentValveBlockEntity::new,
                    ModBlocks.CONTAINMENT_VALVE.get()).build(null));
    /** A death cache in the Annex (part 5, step 2): a fallen player's things. */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.annex.AnnexCacheBlockEntity>> ANNEX_CACHE =
            BLOCK_ENTITIES.register("annex_cache", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.annex.AnnexCacheBlockEntity::new,
                    ModBlocks.ANNEX_CACHE.get()).build(null));
    /** The Model trophy (rf230): the Hegemon genome it draws. */
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.blight.block.HegemonModelBlockEntity>> HEGEMON_MODEL =
            BLOCK_ENTITIES.register("blight_model", () -> BlockEntityType.Builder.of(com.jams.relicforge.blight.block.HegemonModelBlockEntity::new,
                    ModBlocks.BLIGHT_MODEL.get()).build(null));
    /** Vault dungeons step 2: a protected block's ghost (what it was, its block entity, when it regrows) and a House Conservator. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.rune.conserve.PreservedGhostBlockEntity>> PRESERVED_GHOST =
            BLOCK_ENTITIES.register("preserved_ghost", () -> BlockEntityType.Builder.of(com.jams.relicforge.rune.conserve.PreservedGhostBlockEntity::new,
                    ModBlocks.PRESERVED_GHOST.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity>> HOUSE_CONSERVATOR =
            BLOCK_ENTITIES.register("house_conservator", () -> BlockEntityType.Builder.of(com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity::new,
                    ModBlocks.HOUSE_CONSERVATOR.get()).build(null));
    /** The fold membrane's window into the void (FoldMembraneRenderer); holds nothing, never ticks. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.FoldMembraneBlockEntity>> FOLD_MEMBRANE =
            BLOCK_ENTITIES.register("fold_membrane", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.FoldMembraneBlockEntity::new,
                    ModBlocks.FOLD_MEMBRANE.get()).build(null));
    /** Plan 01 (living blocks): a block whose parts move (registry.StationPartBlocks marks which); holds nothing, never ticks. */
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<com.jams.relicforge.block.living.LivingBlockEntity>> LIVING =
            BLOCK_ENTITIES.register("living", () -> BlockEntityType.Builder.of(com.jams.relicforge.block.living.LivingBlockEntity::new,
                    net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValues().stream()
                            .filter(b -> b instanceof com.jams.relicforge.block.living.LivingBlock)
                            .toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
}
