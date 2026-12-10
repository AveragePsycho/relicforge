package com.jams.relicforge.core.guide;

import com.jams.relicforge.core.guide.visual.WorksPlans;
import com.jams.relicforge.core.guide.visual.AnnexDeath;
import com.jams.relicforge.core.guide.visual.AttentionRing;
import com.jams.relicforge.core.guide.visual.BreachDemo;
import com.jams.relicforge.core.guide.visual.HaulDemo;
import com.jams.relicforge.core.guide.visual.HiveMap;
import com.jams.relicforge.core.guide.visual.HoldSection;
import com.jams.relicforge.core.guide.visual.RenownLadder;
import com.jams.relicforge.core.guide.visual.SigilDemo;
import com.jams.relicforge.core.guide.visual.UtilityDemo;
import com.jams.relicforge.core.guide.visual.BlightTurn;
import com.jams.relicforge.core.guide.visual.AttributeSheet;
import com.jams.relicforge.core.guide.visual.BargainCards;
import com.jams.relicforge.core.guide.visual.EntryGrid;
import com.jams.relicforge.core.guide.visual.RelicAnatomy;
import com.jams.relicforge.core.guide.visual.RoleDemo;
import com.jams.relicforge.core.guide.visual.TwinDemo;
import com.jams.relicforge.core.guide.visual.UnleashDemo;
import com.jams.relicforge.core.guide.visual.AidsDemo;
import com.jams.relicforge.core.guide.visual.AthanorDemo;
import com.jams.relicforge.core.guide.visual.LabMap;
import com.jams.relicforge.core.guide.visual.GrindDemo;
import com.jams.relicforge.core.guide.visual.SteepDemo;
import com.jams.relicforge.core.guide.visual.DistilDemo;
import com.jams.relicforge.core.guide.visual.SealBenchDemo;
import com.jams.relicforge.core.guide.visual.FormsDemo;
import com.jams.relicforge.core.guide.visual.ToxicityDemo;
import com.jams.relicforge.core.guide.visual.SealRunesDemo;
import com.jams.relicforge.core.guide.visual.ArmourClasses;
import com.jams.relicforge.core.guide.visual.AltarDemo;
import com.jams.relicforge.core.guide.visual.ArrayDemo;
import com.jams.relicforge.core.guide.visual.BodyDemo;
import com.jams.relicforge.core.guide.visual.MachineDemo;
import com.jams.relicforge.core.guide.visual.RuneTable;
import com.jams.relicforge.core.guide.visual.SlateDemo;
import com.jams.relicforge.core.guide.visual.ShapeModels;
import com.jams.relicforge.core.guide.visual.CastWays;
import com.jams.relicforge.core.guide.visual.CoreHudDemo;
import com.jams.relicforge.core.guide.visual.ResourceStrips;
import com.jams.relicforge.core.guide.visual.ReviveDemo;
import com.jams.relicforge.core.guide.visual.Cover;
import com.jams.relicforge.core.guide.visual.CraftGrid;
import com.jams.relicforge.core.guide.visual.CreatureShowcase;
import com.jams.relicforge.core.guide.visual.DeathSplit;
import com.jams.relicforge.core.guide.visual.DropGrid;
import com.jams.relicforge.core.guide.visual.HeatDemo;
import com.jams.relicforge.core.guide.visual.HeatHudDemo;
import com.jams.relicforge.core.guide.visual.MartialDemo;
import com.jams.relicforge.core.guide.visual.MediaCompare;
import com.jams.relicforge.core.guide.visual.QualityDemo;
import com.jams.relicforge.core.guide.visual.QuenchDemo;
import com.jams.relicforge.core.guide.visual.RadialDemo;
import com.jams.relicforge.core.guide.visual.RankLadder;
import com.jams.relicforge.core.guide.visual.RecipeDemo;
import com.jams.relicforge.core.guide.visual.RepairDemo;
import com.jams.relicforge.core.guide.visual.RuneDemo;
import com.jams.relicforge.core.guide.visual.SacrificeDemo;
import com.jams.relicforge.core.guide.visual.ShardFuseDemo;
import com.jams.relicforge.core.guide.visual.SignatureDemo;
import com.jams.relicforge.core.guide.visual.SignatureDepth;
import com.jams.relicforge.core.guide.visual.ThreatList;
import com.jams.relicforge.core.guide.visual.TornPage;
import com.jams.relicforge.core.guide.visual.VoidRescue;

import java.util.List;

import static com.jams.relicforge.core.guide.visual.RecipeDemo.step;

/**
 * The Smith's Guide as written: every chapter and page, in reading order. Captions are lang keys
 * {@code guide.relicforge.page.<chapter>.<page>}: a sentence or two each, since the picture
 * does the explaining. Every change to how something works updates its page here, in the same push.
 */
final class GuideContent {
    private GuideContent() {}

    private static String cap(String chapter, String page) {
        return "guide.relicforge.page." + chapter + "." + page;
    }

    // rf393: the advancements that write a waiting page into the reader's book (see gen_advancements.py).
    private static final String BACKROOMS = adv("backrooms"), DEPARTMENT_HEAD = adv("department_head"), ABYSS = adv("abyss"),
            WORKS = adv("works"), GRAND_WORKS = adv("grand_works"), HOLD = adv("hold"), KERNEL = adv("kernel_shard"), ANNEX = adv("annex"),
            MAINS = adv("mains"), OUT_OF_TUNE = "relicforge:workshop/out_of_tune";
    // Guide pass (2026-10-27, Q1 A): each chapter keeps a teaser page open and writes the rest in on first contact.
    private static final String RUNEWORKS = adv("runeworks"), ATHANOR = adv("athanor"), FINDING = "relicforge:ledger/finding",
            BLIGHT_MOB = "relicforge:ledger/blight_mob", LEVEL_50 = "relicforge:relics/level_50", MARTIAL = "relicforge:relics/martial",
            INTERSTICE = "relicforge:interstice/root", NEW_LEAF = "relicforge:relics/new_leaf", HOUSE = "relicforge:incidents/root";

    private static String adv(String id) {
        return "relicforge:main/" + id;
    }

    /**
     * rf393 reorganization: the book follows how a player meets the mod (first steps, relics, the workshop, ... the
     * endgame), and leaves out what's better found by playing: lists of what rolls, boss tactics, loot tables and
     * where things are. The later Blight and Annex pages, the Requisition and the loose pages wait on advancements.
     */
    static void write(GuideBook book) {
        book.addChapter("first_steps", Icon.of("smiths_guide"))
                .page(Cover::new, cap("welcome", "cover"))
                .page(RadialDemo::new, cap("relics", "cast"))
                .page(CoreHudDemo::new, cap("relics", "hud"))
                .page(ShardFuseDemo::new, cap("relics", "fuse"))
                .page(SacrificeDemo::new, cap("relics", "level"))
                .page(AttributeSheet::new, cap("character", "level"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("assimilation_tonic"), "item.relicforge.assimilation_tonic",
                        "minecraft:glass_bottle", "minecraft:amethyst_shard", "minecraft:amethyst_shard",
                        "minecraft:ghast_tear", "minecraft:golden_carrot", "",
                        "", "", ""))), cap("character", "tonic"))
                .page(RankLadder::new, cap("welcome", "ranks"));

        book.addChapter("relics", Icon.relic("mythic"))
                .section("guide.relicforge.section.relics.reading")
                .page(RelicAnatomy::new, cap("relics", "anatomy"))
                .page(RoleDemo::new, cap("relics", "roles"))
                .page(CastWays::new, cap("relics", "ways"))
                .page(ResourceStrips::new, cap("relics", "resources"))
                .page(com.jams.relicforge.core.guide.visual.CastCheck::new, cap("relics", "cast_check"))
                .section("guide.relicforge.section.relics.signatures")
                .page(SignatureDemo::new, cap("signatures", "stacks"))
                .page(SignatureDepth::new, cap("signatures", "depth"))
                .section("guide.relicforge.section.relics.ranks")
                .page(UnleashDemo::new, cap("ranks", "unleash"))
                .page(BargainCards::new, cap("ranks", "bargains"))
                .page(TwinDemo::new, cap("ranks", "awakening"));

        cornerstones(book.addChapter("cornerstones", Icon.relic("fabled")));

        // rf767 (smeltery pass): the chapter opens on the whole path, the kiln to build, and the blocks to make; the old
        // Hearth's ring of stations, its tour and the diamond/netherite tier pages are gone with it.
        book.addChapter("workshop", Icon.block("relic_forge", ""))
                .section("guide.relicforge.section.workshop.setup")
                .page(com.jams.relicforge.core.guide.visual.ForgePath::new, cap("workshop", "path"))
                .page(() -> new com.jams.relicforge.core.guide.visual.StationViewer().showing("relic_forge", 0), cap("workshop", "kiln"))
                .page(com.jams.relicforge.core.guide.visual.FoundryBuild::new, cap("workshop", "foundry"))
                // rf788 (Jams 2026-11-08): the Ponder scenes, played on the page: the kiln built, then the whole foundry.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("build_relic_forge", "foundry"), cap("workshop", "watch"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("relic_forge"), "block.relicforge.relic_forge",
                                "minecraft:bricks", "minecraft:bricks", "minecraft:bricks",
                                "minecraft:bricks", "minecraft:furnace", "minecraft:bricks",
                                "minecraft:bricks", "minecraft:copper_block", "minecraft:bricks"),
                        CraftGrid.shaped(Icon.of("forge_shelf"), "block.relicforge.forge_shelf",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks",
                                "minecraft:stick", "", "minecraft:stick",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"),
                        CraftGrid.shaped(Icon.of("pattern_bench"), "block.relicforge.pattern_bench",
                                "minecraft:clay_ball", "minecraft:iron_ingot", "minecraft:clay_ball",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks",
                                "minecraft:oak_planks", "", "minecraft:oak_planks"),
                        CraftGrid.shaped(Icon.of("casting_table"), "block.relicforge.casting_table",
                                "minecraft:smooth_stone_slab", "minecraft:smooth_stone_slab", "minecraft:smooth_stone_slab",
                                "minecraft:bricks", "", "minecraft:bricks",
                                "minecraft:bricks", "", "minecraft:bricks"),
                        CraftGrid.shaped(Icon.of("forge_anvil"), "block.relicforge.forge_anvil",
                                "minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:iron_ingot",
                                "", "minecraft:anvil", "",
                                "minecraft:oak_log", "minecraft:oak_log", "minecraft:oak_log"),
                        CraftGrid.shaped(Icon.of("quench_trough"), "block.relicforge.quench_trough",
                                "minecraft:iron_ingot", "", "minecraft:iron_ingot",
                                "minecraft:oak_planks", "minecraft:water_bucket", "minecraft:oak_planks",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"))),
                        cap("workshop", "recipes"))
                .section("guide.relicforge.section.workshop.combining")
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("casting_table"), Icon.relic("rare"), "guide.relicforge.ui.fuse.top",
                                List.of(Icon.relic("rare"), Icon.relic("uncommon"), Icon.relic("common"))),
                        step(Icon.of("casting_table"), Icon.relic("fabled"), "guide.relicforge.ui.fuse.shared",
                                List.of(Icon.relic("rare"), Icon.relic("rare"), Icon.relic("uncommon"))))), cap("hearth", "fusion"))
                .page(com.jams.relicforge.core.guide.visual.FusionBench::new, cap("hearth", "bench"))
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("casting_table"), Icon.relic("uncommon"), "guide.relicforge.ui.ten_shards",
                                List.of(Icon.shard("uncommon", 10))),
                        step(Icon.of("casting_table"), Icon.relic("rare"), "guide.relicforge.ui.ten_shards",
                                List.of(Icon.shard("rare", 10))))), cap("hearth", "shards"))
                .page(com.jams.relicforge.core.guide.visual.ShardLedger::new, cap("hearth", "shard_ledger"))
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("casting_table"), Icon.artifact("blade", "iron", "common"), "", List.of(
                                Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:iron_ingot"))),
                        step(Icon.of("casting_table"), Icon.artifact("ring", "gold", "common"), "", List.of(
                                Icon.of("minecraft:gold_ingot"), Icon.of("minecraft:gold_ingot"), Icon.of("minecraft:gold_ingot"))),
                        step(Icon.of("casting_table"), Icon.artifact("helmet", "facsimile_plate", "common"), "", List.of(
                                Icon.of("facsimile_plate"), Icon.of("facsimile_plate"), Icon.of("facsimile_plate"), Icon.of("facsimile_plate"))),
                        step(Icon.of("casting_table"), Icon.artifact("pickaxe", "copper", "common"), "", List.of(
                                Icon.of("minecraft:copper_ingot"), Icon.of("minecraft:copper_ingot"), Icon.of("minecraft:copper_ingot")))))
                        .strip("guide.relicforge.ui.materials", materials()), cap("hearth", "artifacts"))
                .section("guide.relicforge.section.workshop.stages")
                .page(HeatDemo::new, cap("stages", "furnace"))
                .page(AltarDemo::new, cap("stages", "altar"))
                // rf531: the element ring (who sings, who clashes) waits until the reader has lost or botched a seal at the altar.
                .page(com.jams.relicforge.core.guide.visual.ElementWheel::new, cap("relics", "elements"), OUT_OF_TUNE)
                .page(RuneDemo::new, cap("stages", "table"))
                .page(QuenchDemo::new, cap("stages", "trough"))
                .page(MediaCompare::new, cap("stages", "media"))
                .section("guide.relicforge.section.workshop.quality")
                .page(HeatHudDemo::new, cap("heat", "cooling"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("forge_tongs"), "item.relicforge.forge_tongs",
                        "", "minecraft:iron_ingot", "",
                        "", "minecraft:iron_ingot", "minecraft:iron_nugget",
                        "", "minecraft:stick", ""))), cap("heat", "tongs"))
                .page(QualityDemo::new, cap("quality", "grades"))
                .page(AidsDemo::new, cap("quality", "aids"))
                .page(RepairDemo::new, cap("repair", "anvil"))
                // rf754 (forging rework polish): the cast forge's stations, each written in the first time the reader uses it.
                .section("guide.relicforge.section.workshop.forge")
                .page(com.jams.relicforge.core.guide.visual.SkimDemo::new, cap("forge", "skim"), "relicforge:workshop/station/casting_table")
                .page(com.jams.relicforge.core.guide.visual.ForgePourDemo::new, cap("forge", "pour"), "relicforge:workshop/station/casting_table")
                .page(com.jams.relicforge.core.guide.visual.ForgeShapeDemo::new, cap("forge", "anvil"), "relicforge:workshop/station/forge_anvil")
                .page(com.jams.relicforge.core.guide.visual.GrindDemo::new, cap("forge", "grind"), "relicforge:workshop/station/grindstone_mill")
                .page(com.jams.relicforge.core.guide.visual.PlanishDemo::new, cap("forge", "planish"), "relicforge:workshop/station/armourers_stand")
                .page(com.jams.relicforge.core.guide.visual.BalanceDemo::new, cap("forge", "balance"), "relicforge:workshop/station/balance_beam")
                .page(com.jams.relicforge.core.guide.visual.LatheDemo::new, cap("forge", "lathe"), "relicforge:workshop/station/lathe")
                .page(com.jams.relicforge.core.guide.visual.StitchDemo::new, cap("forge", "stitch"), "relicforge:workshop/station/stitching_frame")
                .page(com.jams.relicforge.core.guide.visual.WireDemo::new, cap("forge", "wire"), "relicforge:workshop/station/wire_bench")
                .page(com.jams.relicforge.core.guide.visual.FacetDemo::new, cap("forge", "facet"), "relicforge:workshop/station/jewellers_bench")
                .page(com.jams.relicforge.core.guide.visual.FittingsDemo::new, cap("forge", "fitter"), "relicforge:workshop/station/fitters_bench")
                // Assemblies step 7: each page written in the first time the reader does what it shows.
                .page(com.jams.relicforge.core.guide.visual.AssemblyPages.Tree::new, cap("forge", "assembly_tree"), "relicforge:workshop/station/fitters_bench")
                .page(com.jams.relicforge.core.guide.visual.AssemblyPages.Lockwork::new, cap("forge", "lockwork"), "relicforge:workshop/assembly/lockwork")
                .page(com.jams.relicforge.core.guide.visual.AssemblyPages.Bellows::new, cap("forge", "bellows"), "relicforge:workshop/assembly/bellows")
                .page(com.jams.relicforge.core.guide.visual.AssemblyPages.Drive::new, cap("forge", "drive"), "relicforge:workshop/assembly/drive")
                .page(com.jams.relicforge.core.guide.visual.AssemblyPages.Seat::new, cap("forge", "seat"), "relicforge:workshop/assembly/seat")
                // rf758/rf759 (expandable stations): how a station is built out, then any station's example builds in 3D.
                .section("guide.relicforge.section.workshop.build")
                .page(com.jams.relicforge.core.guide.visual.BuildOutDemo::new, cap("forge", "build"), "relicforge:workshop/station/forge_anvil")
                .page(com.jams.relicforge.core.guide.visual.StationViewer::new, cap("forge", "builds"), "relicforge:workshop/station/forge_anvil")
                .page(() -> com.jams.relicforge.core.guide.visual.ScenePlayer.builds("build_forge_anvil"), cap("forge", "watch"), "relicforge:workshop/station/forge_anvil")
                // Kiln stones (Jams 2026-11-07, K5 A): what each wall stone does to a kiln.
                .page(com.jams.relicforge.core.guide.visual.KilnStoneChart::new, cap("forge", "stones"), "relicforge:workshop/station/casting_table");

        book.addChapter("artifacts", Icon.artifact("blade", "iron", "fabled"))
                .section("guide.relicforge.section.artifacts.pieces")
                // rf325: the material sets the rank; shards no longer raise it, and only Lattice Ingots make Fabled.
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "iron", "common"), "rarity.relicforge.common", iron(3)),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "diamond", "uncommon"), "rarity.relicforge.uncommon",
                                java.util.Collections.nCopies(3, Icon.of("minecraft:diamond"))),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "netherite", "rare"), "rarity.relicforge.rare",
                                java.util.Collections.nCopies(3, Icon.of("minecraft:netherite_ingot"))),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "annex_lattice", "fabled"), "rarity.relicforge.fabled",
                                java.util.Collections.nCopies(3, Icon.of("lattice_ingot"))))), cap("artifacts", "shards"))
                .page(com.jams.relicforge.core.guide.visual.MaterialShelf::new, cap("artifacts", "shelf"))
                .page(ArmourClasses::new, cap("artifacts", "classes"))
                .page(SigilDemo::new, cap("artifacts", "sigils"))
                // rf324: utility artifacts (rf322; the Rebreather since Abyss step 3). Where the Staff Key's door goes is not written down.
                .page(UtilityDemo::new, cap("artifacts", "utility"))
                .page(MartialDemo::new, cap("martial", "arts"))
                .page(com.jams.relicforge.core.guide.visual.MartialList::new, cap("martial", "rack"), MARTIAL)
                // Sundries (design v2.1): what makes them, and the bodies a rolled power takes. What each does is learnt by use.
                .section("guide.relicforge.section.artifacts.sundries")
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.of("sundry_stone", 3), "guide.relicforge.ui.sundry.batch",
                                java.util.Collections.nCopies(3, Icon.shard("common", 1))),
                        step(Icon.of("relic_forge"), Icon.of("sundry_charge", 3), "guide.relicforge.ui.sundry.press", List.of(Icon.relic("uncommon"))),
                        step(Icon.of("relic_forge"), Icon.of("sundry_lens"), "guide.relicforge.ui.sundry.wound",
                                List.of(Icon.of("mainspring"), Icon.relic("rare"))))), cap("sundries", "making"))
                .page(() -> entries("guide.relicforge.ui.sundries", 2, 0xFFC8A050, "item.relicforge.sundry_",
                        java.util.Arrays.stream(com.jams.relicforge.core.sundry.Chassis.values()).map(c -> c.id()).toList()), cap("sundries", "bodies"))
                .page(() -> entries("guide.relicforge.ui.sundry_ranks", 1, 0xFFC8A050, "rarity.relicforge.",
                        List.of("common", "uncommon", "rare", "fabled", "mythic")), cap("sundries", "ranks"));
        alloys(book.chapter("artifacts"));

        // rf377: three sections (carving arrays, the Runeworks modules by role, example works with power first).
        book.addChapter("runes", Icon.artifact("awl", "iron", "rare"))
                .section("guide.relicforge.section.runes.carving")
                .page(SlateDemo::new, cap("runes", "slate"))
                .page(ArrayDemo::new, cap("runes", "arrays"))
                // rf790 (Jams 2026-11-09): the carving and the array at work, as Ponder scenes on the page.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_carve", "awl_array"), cap("runes", "watch"))
                .page(MachineDemo::new, cap("runes", "machines"))
                .page(BodyDemo::new, cap("runes", "bodies"))
                .page(RuneTable::new, cap("runes", "list"))
                .section("guide.relicforge.section.runes.works")
                // Jams (2026-10-25): what a module needs before it runs, step by step; the writ pages after the shapes are drawn on
                // the dots a writ is cut on, named part by part.
                .page(() -> new com.jams.relicforge.core.guide.visual.WritDemo(com.jams.relicforge.core.guide.visual.WritDemo.STEPS), cap("runes", "writ_steps"))
                // rf791 (Jams 2026-11-09): a first machine built and run, and a writ gone wrong put right, as Ponder scenes.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_machine", "awl_writ_wrong", "awl_sorter"), cap("runes", "watch_machine"))
                // rf798: a writ that counts the stacks waiting and works in batches.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_counter"), cap("runes", "watch_count"))
                // rf801: writs that keep a count between runs, read a lever, and condense Mana in a coil.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_memory", "awl_signal"), cap("runes", "watch_logic"))
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_coil"), cap("runes", "watch_coil"))
                // rf792: machines joined: Channels between them, Mana from a Kiln by Conduit.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_channels", "awl_conduits"), cap("runes", "watch_links"))
                // rf794: ports that gather drops, and Filter and Overflow Intakes sorting what Channels carry.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_gather", "awl_filter"), cap("runes", "watch_ports"))
                // rf796: Split sharing items between Intakes, and a Cistern storing a Mana Kiln's Mana.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer("awl_split", "awl_cistern"), cap("runes", "watch_stores"))
                // Jams (2026-10-27): the module runes and the first shapes stay open, so a reader can carve the keystone that writes the rest in.
                .page(() -> new RuneTable(RuneTable.WORKS), cap("runes", "works"))
                .page(() -> new ShapeModels(ShapeModels.FIRST), cap("runes", "shapes_first"))
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.FIRST), cap("runes", "quill_first"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.SECOND), cap("runes", "shapes_second"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.THIRD), cap("runes", "shapes_third"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.FOURTH), cap("runes", "shapes_fourth"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.FIFTH), cap("runes", "shapes_fifth"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.SIXTH), cap("runes", "shapes_sixth"), RUNEWORKS)
                // rf800: every machine frame built step by step, as Ponder scenes.
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer(com.jams.relicforge.core.guide.demo.FrameDemo.ids(com.jams.relicforge.core.guide.demo.AwlDemo.FRAMES_ORE)), cap("runes", "watch_frames_ore"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.ScenePlayer(com.jams.relicforge.core.guide.demo.FrameDemo.ids(com.jams.relicforge.core.guide.demo.AwlDemo.FRAMES_CRAFT)), cap("runes", "watch_frames_craft"), RUNEWORKS)
                // rf393: Rubbings (rf354) had no page.
                // Writs in the writ language (design automation/writ-language): the glyphs, a run read beat by beat, each module's own.
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.GLYPHS), cap("runes", "quill_glyphs"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.RUN), cap("runes", "quill_run"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.MODULES), cap("runes", "quill_modules"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.JOINS), cap("runes", "quill_joins"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.COMPOUND), cap("runes", "quill_compound"), RUNEWORKS)
                // Numbers, memory and signals (design automation/writ-language, "Writ language, deeper").
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.NUMBERS), cap("runes", "quill_numbers"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.COUNT), cap("runes", "quill_count"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.MEMORY), cap("runes", "quill_memory"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.SIGNALS), cap("runes", "quill_signals"), RUNEWORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.COIL), cap("runes", "quill_coil"), RUNEWORKS)
                // Jams (2026-10-27): every stone a writ can be cut on, and what it does.
                .page(com.jams.relicforge.core.guide.visual.StoneChart::new, cap("runes", "stones"), RUNEWORKS)
                .page(() -> new ThreatList(java.util.Arrays.stream(com.jams.relicforge.core.rune.works.WritTemper.values()).map(t -> "temper_" + t.id).toList()),
                        cap("runes", "temperament"), RUNEWORKS)
                .page(com.jams.relicforge.core.guide.visual.ScoreCharts::new, cap("runes", "scores"), RUNEWORKS)
                .page(() -> new RuneTable(RuneTable.TENDER), cap("runes", "tender_rune"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.TENDER), cap("runes", "tender"), RUNEWORKS)
                .page(() -> new RuneTable(RuneTable.TICKER), cap("runes", "ticker_rune"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.TICKER), cap("runes", "ticker"), RUNEWORKS)
                // Vault dungeons step 2: the Conservator.
                .page(() -> new RuneTable(RuneTable.CONSERVATOR), cap("runes", "conservator_rune"), RUNEWORKS)
                .page(() -> new ShapeModels(ShapeModels.CONSERVATOR), cap("runes", "conservator"), RUNEWORKS)
                // Create integration (C9 A): the Mana Governor, written in only where Create is installed.
                .page(() -> new RuneTable(RuneTable.GOVERNOR), cap("runes", "governor_rune"), GuidePage.mod("create", RUNEWORKS))
                .page(() -> new ShapeModels(ShapeModels.GOVERNOR), cap("runes", "governor"), GuidePage.mod("create", RUNEWORKS))
                // Step C: the three machines that work while a contraption carries them.
                .page(() -> new ShapeModels(ShapeModels.SIXTH), cap("runes", "moving_works"), GuidePage.mod("create", RUNEWORKS))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("mana_brazier"), "block.relicforge.mana_brazier",
                        "create:brass_ingot", "minecraft:iron_bars", "create:brass_ingot",
                        "create:brass_ingot", "relicforge:relic_shard", "create:brass_ingot",
                        "create:brass_ingot", "minecraft:blackstone", "create:brass_ingot"))), cap("runes", "mana_brazier"), GuidePage.mod("create", RUNEWORKS))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("rubbing", 2), "item.relicforge.rubbing",
                        "minecraft:paper", "minecraft:charcoal", "",
                        "", "", "",
                        "", "", ""))), cap("runes", "rubbings"), RUNEWORKS)
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("writ_stencil"), "item.relicforge.writ_stencil",
                        "minecraft:paper", "minecraft:charcoal", "relicforge:relic_shard",
                        "", "", "",
                        "", "", ""))), cap("runes", "writ_stencil"), RUNEWORKS)
                .section("guide.relicforge.section.runes.plans")
                .page(() -> new WorksPlans(WorksPlans.Plan.POWER), cap("runes", "plan_power"))
                .page(() -> new WorksPlans(WorksPlans.Plan.ORE), cap("runes", "plan_ore"))
                // Nether expansion step 1: the Plenum Tap, written in once the reader has stood on a Main.
                .section("guide.relicforge.section.runes.plenum")
                .page(() -> new RuneTable(RuneTable.TAP), cap("runes", "tap_rune"), MAINS)
                .page(() -> new ShapeModels(ShapeModels.PLENUM), cap("runes", "tap"), MAINS)
                // "A working lab" step 5 (Jams 2026-11-04): the House's works, as the smith saw them. Drawn, not explained;
                // written in once the building has started a file on the reader.
                .section("guide.relicforge.section.runes.house")
                .page(() -> new com.jams.relicforge.core.guide.visual.HouseWorks(com.jams.relicforge.core.guide.visual.HouseWorks.TAP), cap("runes", "house_tap"), HOUSE)
                .page(() -> new com.jams.relicforge.core.guide.visual.HouseWorks(com.jams.relicforge.core.guide.visual.HouseWorks.WRIT), cap("runes", "house_writ"), HOUSE)
                .page(() -> new com.jams.relicforge.core.guide.visual.HouseWorks(com.jams.relicforge.core.guide.visual.HouseWorks.LENS), cap("runes", "house_lens"), HOUSE)
                // rf401 (Jams): the grand works are written in only once the reader has built half the ordinary modules.
                .section("guide.relicforge.section.runes.grand")
                .page(() -> new RuneTable(RuneTable.GRAND), cap("runes", "grand_runes"), GRAND_WORKS)
                // Grand writs: a crown calls its folios and comes back; the words it must speak, and the guttering.
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.GRAND), cap("runes", "quill_grand"), GRAND_WORKS)
                .page(() -> new com.jams.relicforge.core.guide.visual.QuillDemo(com.jams.relicforge.core.guide.visual.QuillDemo.CONDENSER), cap("runes", "quill_condenser"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_FIRST), cap("runes", "grand_gatehouse"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_SECOND), cap("runes", "grand_lodestar"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_THIRD), cap("runes", "grand_orrery"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_FOURTH), cap("runes", "grand_wellspring"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_FIFTH), cap("runes", "grand_reactor"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_SIXTH), cap("runes", "grand_spire"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_SEVENTH), cap("runes", "grand_aegis"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_EIGHTH), cap("runes", "grand_quickening"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_NINTH), cap("runes", "grand_garden"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_TENTH), cap("runes", "grand_demesne"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_ELEVENTH), cap("runes", "grand_choir"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_TWELFTH), cap("runes", "grand_breach"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_THIRTEENTH), cap("runes", "grand_apotheosis"), GRAND_WORKS)
                .page(() -> new ShapeModels(ShapeModels.GRAND_FOURTEENTH), cap("runes", "grand_witness"), GRAND_WORKS)
                .page(() -> new WorksPlans(WorksPlans.Plan.GRAND), cap("runes", "plan_grand"), GRAND_WORKS);

        // Emblems step 5: what they are, binding one at a Concord, picking from one, and what they give.
        book.addChapter("emblems", Icon.of("emblem"))
                .page(com.jams.relicforge.core.guide.visual.EmblemPurposes::new, cap("emblems", "what"))
                .page(com.jams.relicforge.core.guide.visual.ConcordDemo::new, cap("emblems", "concord"), RUNEWORKS)
                .page(com.jams.relicforge.core.guide.visual.AttunementDemo::new, cap("emblems", "attunement"), RUNEWORKS)
                .page(com.jams.relicforge.core.guide.visual.EmblemFanDemo::new, cap("emblems", "fan"), RUNEWORKS)
                .page(com.jams.relicforge.core.guide.visual.ResonanceTable::new, cap("emblems", "resonance"), RUNEWORKS);

        book.addChapter("alchemy", Icon.brew(0, false))
                .section("guide.relicforge.section.alchemy.setup")
                .page(LabMap::new, cap("alchemy", "lab"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("athanor"), "block.relicforge.athanor",
                                "minecraft:copper_ingot", "minecraft:brewing_stand", "minecraft:copper_ingot",
                                "minecraft:stone_bricks", "minecraft:furnace", "minecraft:stone_bricks",
                                "minecraft:stone_bricks", "minecraft:stone_bricks", "minecraft:stone_bricks"),
                        CraftGrid.shaped(Icon.of("mortar"), "block.relicforge.mortar",
                                "minecraft:calcite", "", "minecraft:stick",
                                "minecraft:calcite", "minecraft:calcite", "minecraft:calcite",
                                "", "minecraft:oak_log", ""),
                        CraftGrid.shaped(Icon.of("crucible"), "block.relicforge.crucible",
                                "minecraft:copper_ingot", "", "minecraft:copper_ingot",
                                "minecraft:copper_ingot", "minecraft:copper_ingot", "minecraft:copper_ingot",
                                "minecraft:iron_ingot", "minecraft:campfire", "minecraft:iron_ingot"),
                        CraftGrid.shaped(Icon.of("alembic"), "block.relicforge.alembic",
                                "minecraft:copper_ingot", "minecraft:copper_ingot", "minecraft:glass",
                                "minecraft:copper_ingot", "", "minecraft:glass",
                                "minecraft:campfire", "minecraft:glass", "minecraft:glass"),
                        CraftGrid.shaped(Icon.of("sealing_bench"), "block.relicforge.sealing_bench",
                                "minecraft:candle", "minecraft:honeycomb", "minecraft:candle",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks",
                                "minecraft:oak_planks", "", "minecraft:oak_planks"))),
                        cap("alchemy", "recipes"))
                .page(AthanorDemo::new, cap("alchemy", "athanor"))
                .section("guide.relicforge.section.alchemy.stations")
                .page(GrindDemo::new, cap("alchemy", "grind"), ATHANOR)
                .page(SteepDemo::new, cap("alchemy", "steep"), ATHANOR)
                .page(DistilDemo::new, cap("alchemy", "distil"), ATHANOR)
                .page(SealBenchDemo::new, cap("alchemy", "seal"), ATHANOR)
                .section("guide.relicforge.section.alchemy.brews")
                .page(FormsDemo::new, cap("alchemy", "forms"), ATHANOR)
                .page(ToxicityDemo::new, cap("alchemy", "toxicity"), ATHANOR)
                .page(SealRunesDemo::new, cap("alchemy", "seals"), ATHANOR);

        book.addChapter("creatures", Icon.of("facsimile_eye"))
                .page(() -> new CreatureShowcase("facsimile"), cap("facsimiles", "intro"))
                .page(() -> new ThreatList(List.of("blade", "hands", "lunge", "spit", "brood", "maw", "blisters", "cord")),
                        cap("facsimiles", "threats"))
                .page(() -> new DropGrid(List.of(
                        new DropGrid.Row("guide.relicforge.ui.drops.parts", List.of("facsimile_membrane", "facsimile_gill", "facsimile_fin",
                                "facsimile_rib", "facsimile_bile", "facsimile_cord")),
                        new DropGrid.Row("guide.relicforge.ui.drops.sunken", List.of("facsimile_fang", "facsimile_scale", "facsimile_fluke",
                                "facsimile_lure", "facsimile_barbel", "megalodon_jaw")))), cap("facsimiles", "drops"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("mutant_effigy"), "item.relicforge.mutant_effigy",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains",
                        "facsimile_remains", "relic_shard", "facsimile_remains",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains"))), cap("facsimiles", "mutant"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("requisition_lobby"), "item.relicforge.requisition_lobby",
                        "facsimile_remains", "ceiling_tile_scrap", "facsimile_remains",
                        "facsimile_remains", "relic_shard", "facsimile_remains",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains"))), cap("facsimiles", "requisition"), DEPARTMENT_HEAD);

        book.addChapter("death", Icon.of("minecraft:totem_of_undying"))
                .page(DeathSplit::new, cap("death", "split"))
                .page(ReviveDemo::new, cap("death", "revive"))
                // rf558: Crew downed and picked up (rf493) had no page; it decides whether you die.
                .page(com.jams.relicforge.core.guide.visual.DownedDemo::new, cap("death", "downed"))
                .page(VoidRescue::new, cap("death", "keepsakes"));

        // rf320: the endgame. The Blight in the overworld, the Ledger's contracts, and the Annex beyond the Breach.
        // rf393: past the Hives, each page waits until you've been there.
        book.addChapter("blight", Icon.of("blight_heart"))
                .page(BlightTurn::new, cap("blight", "corruption"))
                .page(HiveMap::new, cap("blight", "hives"))
                .page(com.jams.relicforge.core.guide.visual.StrainCrowns::new, cap("blight", "crowns"), BLIGHT_MOB)
                .page(() -> entries("guide.relicforge.ui.works", 2, 0xFF4FE0C8, "guide.relicforge.ui.works.",
                        List.of("apex", "siphon", "foundry", "refinery", "mast", "turret", "mortar", "thorn", "tether", "shield")),
                        cap("blight", "works"), WORKS)
                .page(HoldSection::new, cap("blight", "holds"), HOLD)
                // Q2 A: at the calm pace a Hegemon only comes when a Crew calls it, so the two ways are written down.
                .page(com.jams.relicforge.core.guide.visual.HegemonOrigins::new, cap("blight", "hegemon"), HOLD)
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("hegemon_kernel"), "item.relicforge.hegemon_kernel",
                        "hegemon_kernel_shard", "hegemon_kernel_shard", "hegemon_kernel_shard",
                        "hegemon_kernel_shard", "hegemon_kernel_shard", "",
                        "", "", ""))), cap("blight", "kernel"), KERNEL);

        // The Ledger keeps its own tab (Jams, 2026-10-16); Research and Titles joined it in rf398.
        book.addChapter("ledger", Icon.of("ledger_board"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("ledger_board"), "block.relicforge.ledger_board",
                        "minecraft:oak_planks", "minecraft:paper", "minecraft:oak_planks",
                        "minecraft:paper", "facsimile_remains", "minecraft:paper",
                        "minecraft:stick", "", "minecraft:stick"))), cap("ledger", "board"))
                // Errands that point into the Backrooms stay off the page: it's meant to be found, not read about.
                .page(() -> entries("guide.relicforge.ui.ledger.contracts", 2, 0xFF4FE0C8, "ledger.relicforge.kind.",
                        List.of("survey", "purge", "cut", "dethrone", "sever", "witness", "unmake", "rescue", "recover", "hunt", "hold_line", "seal")),
                        cap("ledger", "contracts"))
                .page(RenownLadder::new, cap("ledger", "renown"))
                // rf398: research (deeds of note paid from a fund by level) and titles.
                .page(() -> entries("guide.relicforge.ui.research", 1, 0xFF6FA3D8, "research.relicforge.grade.",
                        List.of("note", "finding", "discovery", "breakthrough", "legend")), cap("ledger", "research"), FINDING)
                .page(com.jams.relicforge.core.guide.visual.SatchelDemo::new, cap("ledger", "satchels"), FINDING)
                .page(() -> entries("guide.relicforge.ui.titles", 2, 0xFFF0B640, "guide.relicforge.ui.titles.",
                        List.of("boon", "quirk", "conduct", "grows", "first", "slots")), cap("ledger", "titles"), FINDING)
                // New Leaf: at level 60, at a board, a fresh page. Hover each Path for the rule it changes.
                .page(() -> entries("guide.relicforge.ui.leaf", 2, 0xFFB57BEA, "leaf.relicforge.path.",
                        List.of("unbound", "bloodcaster", "bare_soul", "few_relics", "iron_hands", "feral", "warden_of_beasts", "smith_born", "alchemist", "hunted", "lost", "blightborn", "afterimage", "tidebound", "duelist", "hollow")), cap("ledger", "new_leaf"), LEVEL_50)
                .page(() -> entries("guide.relicforge.ui.leaf", 2, 0xFFB57BEA, "leaf.relicforge.path.",
                        List.of("hearthbound", "phantom_arms", "glasswork", "skyborn", "revenant", "staff", "oathbound", "contractor", "bonded",
                                "scrivener")), cap("ledger", "new_leaf_more"), LEVEL_50)
                // New Leaf depth pass step 7: the Margin, written in once a page has been turned.
                .section("guide.relicforge.section.ledger.margin")
                .page(com.jams.relicforge.core.guide.visual.MarginSketch::new, cap("ledger", "margin"), NEW_LEAF)
                .page(() -> entries("guide.relicforge.ui.margin_kinds", 2, 0xFFB0303A, "margin.relicforge.kind.",
                        List.of("stroke", "gloss", "hand", "rubric", "seal", "well", "binding", "incipit")), cap("ledger", "margin_kinds"), NEW_LEAF)
                .page(() -> entries("guide.relicforge.ui.illumination", 1, 0xFFE8C77A, "guide.relicforge.ui.illumination.",
                        List.of("crowns", "marks", "trials", "crew", "per_run")), cap("ledger", "illumination"), NEW_LEAF)
                .page(com.jams.relicforge.core.guide.visual.QuireSketch::new, cap("ledger", "quires"), NEW_LEAF);

        book.addChapter("annex", Icon.of("breach_key"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("breach_gate"), "block.relicforge.breach_gate",
                                "minecraft:crying_obsidian", "blight_ichor", "minecraft:crying_obsidian",
                                "blight_ichor", "minecraft:ender_eye", "blight_ichor",
                                "minecraft:crying_obsidian", "blight_ichor", "minecraft:crying_obsidian"),
                        CraftGrid.shaped(Icon.of("breach_key"), "item.relicforge.breach_key",
                                "hegemon_kernel", "blight_ichor", "blight_ichor",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""))), cap("annex", "recipes"), KERNEL)
                .page(BreachDemo::new, cap("annex", "breach"))
                .page(HaulDemo::new, cap("annex", "haul"), KERNEL)
                .page(AnnexDeath::new, cap("annex", "death"), KERNEL)
                .page(AttentionRing::new, cap("annex", "attention"), ANNEX)
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("recall_flare"), "item.relicforge.recall_flare",
                                "minecraft:firework_rocket", "minecraft:ender_pearl", "minecraft:echo_shard",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""),
                        CraftGrid.shaped(Icon.of("ward_lantern"), "block.relicforge.ward_lantern",
                                "minecraft:soul_lantern", "minecraft:amethyst_shard", "",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""))), cap("annex", "tools"), ANNEX)
                .page(com.jams.relicforge.core.guide.visual.KeyRisks::new, cap("annex", "risks"), ANNEX);

        // Q5 A: the Plenum's rules have stakes, so they're written in on arrival.
        book.addChapter("plenum", Icon.of("main_gauge"))
                .page(com.jams.relicforge.core.guide.visual.PlenumPressure::new, cap("plenum", "pressure"), MAINS)
                .page(com.jams.relicforge.core.guide.visual.ValveWall::new, cap("plenum", "valves"), MAINS)
                .page(com.jams.relicforge.core.guide.visual.BlowdownDemo::new, cap("plenum", "blowdown"), MAINS);

        // The Interstice (Nether/End expansion 4.2): the Stitch page, written in once you've unpicked one.
        book.addChapter("interstice", Icon.of("strand_fibre"))
                .page(com.jams.relicforge.core.guide.visual.StrandDemo::new, cap("interstice", "strands"), INTERSTICE)
                .page(com.jams.relicforge.core.guide.visual.PlatingDemo::new, cap("interstice", "plating"), INTERSTICE)
                .page(com.jams.relicforge.core.guide.visual.CourierDemo::new, cap("interstice", "couriers"), INTERSTICE)
                .page(com.jams.relicforge.core.guide.visual.SeamStitchDemo::new, cap("interstice", "stitch"), adv("stitch"));

        // Q5 A: the Backrooms keeps its secrets, but getting out is a control.
        book.addChapter("backrooms", Icon.of("name_badge"))
                .page(com.jams.relicforge.core.guide.visual.DoorsDemo::new, cap("backrooms", "doors"), BACKROOMS);

        // Pages someone tore out and tucked back in (rf134b: no chapter says where Facsimiles come from). The first is
        // always here, with nothing on it saying where it's from; the rest turn up once you've been where they were written.
        book.addChapter("loose", Icon.of("minecraft:paper"))
                .page(TornPage::new, cap("facsimiles", "torn"))
                .page(TornPage::deeper, cap("facsimiles", "torn_deeper"), BACKROOMS)
                .page(TornPage::shops, cap("facsimiles", "torn_shops"), BACKROOMS)
                .page(TornPage::copies, cap("facsimiles", "torn_copies"), BACKROOMS)
                // rf473: the Backrooms' Overtime, as someone who stayed past theirs saw it.
                .page(TornPage::overtime, cap("facsimiles", "torn_overtime"), BACKROOMS)
                // Backrooms PvP: the other staff, as someone who met them saw it.
                .page(TornPage::colleagues, cap("facsimiles", "torn_colleagues"), BACKROOMS)
                // Final review 4: the building's script is worth reading, said by someone who read it; the second page
                // once a first clue is in the Casebook.
                .page(TornPage::signs, cap("facsimiles", "torn_signs"), BACKROOMS)
                .page(TornPage::halves, cap("facsimiles", "torn_halves"), "relicforge:incidents/root")
                // Withheld Index (Q12 A): each suite's index card, once the world has filed it.
                .page(() -> TornPage.filed("rigging"), cap("facsimiles", "filed_rigging"), "relicforge:incidents/filed_rigging")
                .page(() -> TornPage.filed("confiscation"), cap("facsimiles", "filed_confiscation"), "relicforge:incidents/filed_confiscation")
                .page(() -> TornPage.filed("pipework"), cap("facsimiles", "filed_pipework"), "relicforge:incidents/filed_pipework")
                .page(() -> TornPage.filed("cradle"), cap("facsimiles", "filed_cradle"), "relicforge:incidents/filed_cradle")
                .page(() -> TornPage.filed("ballast"), cap("facsimiles", "filed_ballast"), "relicforge:incidents/filed_ballast")
                .page(() -> TornPage.filed("ablative"), cap("facsimiles", "filed_ablative"), "relicforge:incidents/filed_ablative")
                .page(() -> TornPage.filed("refiling"), cap("facsimiles", "filed_refiling"), "relicforge:incidents/filed_refiling")
                .page(() -> TornPage.filed("extrude"), cap("facsimiles", "filed_extrude"), "relicforge:incidents/filed_extrude")
                // rf292 (Backrooms bosses, step 5): a staff notice from in there, then what the Smith learned of its staff.
                .page(TornPage::staff, cap("facsimiles", "torn_staff"), DEPARTMENT_HEAD)
                .page(TornPage::staffMore, cap("facsimiles", "torn_staff_more"), DEPARTMENT_HEAD)
                // rf373 (Abyss step 6): someone who went down the drain in the deep end.
                .page(TornPage::abyss, cap("facsimiles", "torn_abyss"), ABYSS)
                .page(TornPage::reservoir, cap("facsimiles", "torn_reservoir"), ABYSS)
                // Mid-game E1: the Encroachment set, found in Holds and Spire sites, each written in once it's read.
                .page(() -> TornPage.encroachment(1), cap("facsimiles", "torn_encroach_1"), com.jams.relicforge.core.blight.TornPageSet.unlock(1))
                .page(() -> TornPage.encroachment(2), cap("facsimiles", "torn_encroach_2"), com.jams.relicforge.core.blight.TornPageSet.unlock(2))
                .page(() -> TornPage.encroachment(3), cap("facsimiles", "torn_encroach_3"), com.jams.relicforge.core.blight.TornPageSet.unlock(3))
                .page(() -> TornPage.encroachment(4), cap("facsimiles", "torn_encroach_4"), com.jams.relicforge.core.blight.TornPageSet.unlock(4))
                .page(() -> TornPage.encroachment(5), cap("facsimiles", "torn_encroach_5"), com.jams.relicforge.core.blight.TornPageSet.unlock(5));

        // Backrooms audit D: staff memos found searching the floors' fixtures, each filed here once it's read.
        var memos = book.addChapter("memos", Icon.of("staff_memo"));
        for (String m : com.jams.relicforge.core.backrooms.Scavenging.memos())
            memos.page(() -> TornPage.memo(m), cap("memos", m), com.jams.relicforge.core.backrooms.Scavenging.unlock(m));

        // The Sub-space Pocket: why it is there, the search, and the two seams that widen it.
        book.addChapter("pocket", Icon.of("pocket_seam"), "workshop")
                .page(com.jams.relicforge.core.guide.visual.PocketDemo::new, cap("pocket", "piles"))
                .page(() -> new com.jams.relicforge.core.guide.visual.PocketDemo(true), cap("pocket", "search"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("pocket_seam"), "item.relicforge.pocket_seam",
                                "relicforge:relic_shard", "relicforge:relic_shard", "relicforge:facsimile_sinew",
                                "relicforge:relic_shard", "relicforge:facsimile_eye", "relicforge:facsimile_sinew",
                                "relicforge:relic_shard", "relicforge:facsimile_membrane", "relicforge:facsimile_membrane"),
                        CraftGrid.shaped(Icon.of("resonant_pocket_seam"), "item.relicforge.resonant_pocket_seam",
                                "", "relicforge:relic_shard", "",
                                "relicforge:relic_shard", "relicforge:hegemon_kernel_shard", "relicforge:relic_shard",
                                "", "relicforge:relic_shard", ""))), cap("pocket", "seams"));
    }

    /**
     * rf558: a page per cornerstone, each written in the first time the reader uses that rite (its cornerstones/
     * advancement), so the chapter only shows once you have used one and never lists the ones you haven't met. Rite id,
     * advancement, token, and "passive" for a rite that isn't pressed.
     */
    private static final String[][] CORNERSTONES = {
            {"necromancy", "necromancy", "minecraft:bone"}, {"pocket_realm", "fold", "minecraft:paper"},
            {"mimicry", "mimicry", "minecraft:echo_shard"}, {"puppetry", "puppetry", "minecraft:string"},
            {"nullspace", "nullspace", "minecraft:black_concrete"}, {"manifest", "manifest", "minecraft:totem_of_undying"},
            {"covenant", "covenant", "minecraft:lead"}, {"patron", "patron", "minecraft:gold_nugget"},
            {"exosuit", "exosuit", "relicforge:exo_module"}, {"grove", "grove", "minecraft:oak_sapling"},
            {"contagion", "contagion", "minecraft:fermented_spider_eye"}, {"umbral", "umbral", "minecraft:black_dye"},
            {"fortune", "fortune", "minecraft:rabbit_foot"}, {"hemomancy", "hemomancy", "minecraft:redstone"},
            {"release", "release", "minecraft:iron_sword"}, {"arcana", "arcana", "minecraft:paper"},
            {"swarm", "swarm", "minecraft:honeycomb"}, {"looking_glass", "looking_glass", "relicforge:trapped_reflection"},
            {"transmutation", "transmutation", "minecraft:gold_ingot"}, {"sonance", "sonance", "minecraft:note_block"},
            {"atlas", "atlas", "minecraft:filled_map"}, {"dreamwalker", "dreamwalker", "minecraft:white_bed"},
            {"seals", "seals", "relicforge:seal_talisman"}, {"magnetism", "magnetism", "minecraft:lodestone"},
            {"prism", "prism", "minecraft:amethyst_shard"}, {"flash_marks", "flash_marks", "minecraft:iron_sword"},
            {"hexcraft", "hexcraft", "minecraft:wither_rose"}, {"fateweaver", "fateweaver", "minecraft:cobweb"},
            {"clay_art", "clay_art", "minecraft:clay_ball"}, {"cultivation", "cultivation", "minecraft:bamboo"},
            // rf559 (P10): the rf525 seven, now that they have their cornerstones/ advancements.
            {"ritualist", "ritualist", "minecraft:candle"}, {"warband", "warband", "minecraft:white_banner"},
            {"ravenous", "ravenous", "minecraft:netherite_sword", "passive"}, {"phoenix", "phoenix", "minecraft:blaze_powder", "passive"},
            {"starchart", "starchart", "minecraft:spyglass"}, {"mindlink", "mindlink", "minecraft:ender_eye"}, {"barrier", "barrier", "minecraft:glass"}};

    private static void cornerstones(GuideChapter ch) {
        for (String[] r : CORNERSTONES) {
            Icon token = Icon.of(r[2]);
            boolean cast = r.length < 4;
            ch.page(() -> new com.jams.relicforge.core.guide.visual.CornerstonePage(r[0], token, cast), cap("cornerstones", r[0]),
                    "relicforge:cornerstones/" + r[1]);
        }
    }

    /** A grid of named things: {@code namePrefix + id}, each hinted by {@code guide.relicforge.ui.hint.<header's last part>.<id>}. */
    private static EntryGrid entries(String header, int cols, int colour, String namePrefix, List<String> ids) {
        String hints = "guide.relicforge.ui.hint." + header.substring(header.lastIndexOf('.') + 1) + ".";
        List<EntryGrid.Entry> out = new java.util.ArrayList<>();
        for (String id : ids) out.add(new EntryGrid.Entry(namePrefix + id, hints + id));
        return new EntryGrid(header, out, cols, colour);
    }

    /**
     * rf490: how alloying goes, then a page for every named alloy, each written in once the reader has made it (Jams 8A).
     * The shipped alloys: a datapack's own aren't in the book.
     */
    private static void alloys(GuideChapter ch) {
        com.jams.relicforge.core.artifact.ArtifactPool pool = com.jams.relicforge.core.artifact.DefaultArtifactPool.create();
        ch.section("guide.relicforge.section.artifacts.alloys").page(com.jams.relicforge.core.guide.visual.AlloyDemo::new, cap("artifacts", "alloying"));
        java.util.Map<String, com.jams.relicforge.core.artifact.ArtifactMaterial> materials = pool.materialMap();
        List<com.jams.relicforge.core.artifact.ArtifactAlloy> all = new java.util.ArrayList<>(pool.alloys());
        all.sort(java.util.Comparator.comparing(com.jams.relicforge.core.artifact.ArtifactAlloy::name));
        for (com.jams.relicforge.core.artifact.ArtifactAlloy a : all) {
            ch.page(() -> new com.jams.relicforge.core.guide.visual.AlloyPage(a, materials), cap("alloys", a.id()), GuidePage.ALLOY_UNLOCK + a.id());
        }
    }

    /** Every artifact material, for hovering. */
    private static List<Icon> materials() {
        return List.of(Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:gold_ingot"), Icon.of("minecraft:copper_ingot"),
                Icon.of("minecraft:diamond"), Icon.of("minecraft:netherite_ingot"), Icon.of("minecraft:emerald"), Icon.of("minecraft:quartz"),
                Icon.of("minecraft:amethyst_shard"), Icon.of("facsimile_plate"), Icon.of("facsimile_sinew"), Icon.of("facsimile_tooth"),
                Icon.of("facsimile_eye"), Icon.of("facsimile_membrane"), Icon.of("facsimile_rib"), Icon.of("mutant_carapace"),
                Icon.of("mutant_heart"), Icon.of("facsimile_scale"), Icon.of("megalodon_jaw"));
    }

    private static List<Icon> iron(int n) {
        return java.util.Collections.nCopies(n, Icon.of("minecraft:iron_ingot"));
    }

}
