package com.jams.relicforge.core.guide;

import com.jams.relicforge.core.guide.visual.AssimilationDemo;
import com.jams.relicforge.core.guide.visual.WorksPlans;
import com.jams.relicforge.core.guide.visual.AnnexDeath;
import com.jams.relicforge.core.guide.visual.AttentionRing;
import com.jams.relicforge.core.guide.visual.BreachDemo;
import com.jams.relicforge.core.guide.visual.CrucibleDemo;
import com.jams.relicforge.core.guide.visual.HaulDemo;
import com.jams.relicforge.core.guide.visual.HegemonOrigins;
import com.jams.relicforge.core.guide.visual.HiveMap;
import com.jams.relicforge.core.guide.visual.HoldSection;
import com.jams.relicforge.core.guide.visual.IndoorSkyArt;
import com.jams.relicforge.core.guide.visual.RenownLadder;
import com.jams.relicforge.core.guide.visual.RiskCards;
import com.jams.relicforge.core.guide.visual.SigilDemo;
import com.jams.relicforge.core.guide.visual.SovereignParts;
import com.jams.relicforge.core.guide.visual.UnderbellyShaft;
import com.jams.relicforge.core.guide.visual.WayDemo;
import com.jams.relicforge.core.guide.visual.UtilityDemo;
import com.jams.relicforge.core.guide.visual.BlightTurn;
import com.jams.relicforge.core.guide.visual.AttributeSheet;
import com.jams.relicforge.core.guide.visual.AuraDemo;
import com.jams.relicforge.core.guide.visual.BargainCards;
import com.jams.relicforge.core.guide.visual.ElementWheel;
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
import com.jams.relicforge.core.guide.visual.DoseDemo;
import com.jams.relicforge.core.guide.visual.ArmourClasses;
import com.jams.relicforge.core.guide.visual.WeaponRack;
import com.jams.relicforge.core.guide.visual.AltarDemo;
import com.jams.relicforge.core.guide.visual.AnvilDemo;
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
import com.jams.relicforge.core.guide.visual.SkyDemo;
import com.jams.relicforge.core.guide.visual.Cover;
import com.jams.relicforge.core.guide.visual.CraftGrid;
import com.jams.relicforge.core.guide.visual.CreatureShowcase;
import com.jams.relicforge.core.guide.visual.DeathSplit;
import com.jams.relicforge.core.guide.visual.DragDemo;
import com.jams.relicforge.core.guide.visual.DropGrid;
import com.jams.relicforge.core.guide.visual.FlightDemo;
import com.jams.relicforge.core.guide.visual.HeatDemo;
import com.jams.relicforge.core.guide.visual.HeatHudDemo;
import com.jams.relicforge.core.guide.visual.MartialDemo;
import com.jams.relicforge.core.guide.visual.MartialList;
import com.jams.relicforge.core.guide.visual.MediaCompare;
import com.jams.relicforge.core.guide.visual.MetamorphDemo;
import com.jams.relicforge.core.guide.visual.QualityDemo;
import com.jams.relicforge.core.guide.visual.QuenchDemo;
import com.jams.relicforge.core.guide.visual.RadialDemo;
import com.jams.relicforge.core.guide.visual.RankFloors;
import com.jams.relicforge.core.guide.visual.RankLadder;
import com.jams.relicforge.core.guide.visual.RecipeDemo;
import com.jams.relicforge.core.guide.visual.RepairDemo;
import com.jams.relicforge.core.guide.visual.RuneDemo;
import com.jams.relicforge.core.guide.visual.SacrificeDemo;
import com.jams.relicforge.core.guide.visual.ShardFuseDemo;
import com.jams.relicforge.core.guide.visual.SignatureDemo;
import com.jams.relicforge.core.guide.visual.SignatureDepth;
import com.jams.relicforge.core.guide.visual.SignatureKinds;
import com.jams.relicforge.core.guide.visual.ImprintDemo;
import com.jams.relicforge.core.guide.visual.StackHudDemo;
import com.jams.relicforge.core.guide.visual.SignatureParts;
import com.jams.relicforge.core.guide.visual.SizeChart;
import com.jams.relicforge.core.guide.visual.StationTour;
import com.jams.relicforge.core.guide.visual.ThreatList;
import com.jams.relicforge.core.guide.visual.TornPage;
import com.jams.relicforge.core.guide.visual.TierTable;
import com.jams.relicforge.core.guide.visual.VoidRescue;
import com.jams.relicforge.core.guide.visual.WorkshopMap;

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

    static void write(GuideBook book) {
        book.addChapter("welcome", Icon.of("smiths_guide"))
                .page(Cover::new, cap("welcome", "cover"))
                .page(RankLadder::new, cap("welcome", "ranks"))
                // rf320: the overworld's sky is a ceiling; the page says it's only for looks and how to turn it off.
                .page(IndoorSkyArt::new, cap("welcome", "sky"));

        book.addChapter("workshop", Icon.block("relic_forge", ""))
                .page(WorkshopMap::new, cap("workshop", "layout"))
                .page(StationTour::new, cap("workshop", "stations"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("relic_forge"), "block.relicforge.relic_forge",
                                "minecraft:amethyst_shard", "minecraft:diamond", "minecraft:amethyst_shard",
                                "minecraft:obsidian", "minecraft:gold_block", "minecraft:obsidian",
                                "minecraft:obsidian", "minecraft:obsidian", "minecraft:obsidian"),
                        CraftGrid.shaped(Icon.of("bellows_furnace"), "block.relicforge.bellows_furnace",
                                "minecraft:iron_ingot", "minecraft:iron_bars", "minecraft:iron_ingot",
                                "minecraft:leather", "minecraft:blast_furnace", "minecraft:leather",
                                "minecraft:stone_bricks", "minecraft:stone_bricks", "minecraft:stone_bricks"),
                        CraftGrid.shaped(Icon.of("forge_anvil"), "block.relicforge.forge_anvil",
                                "minecraft:iron_ingot", "minecraft:iron_ingot", "minecraft:iron_ingot",
                                "", "minecraft:anvil", "",
                                "minecraft:oak_log", "minecraft:oak_log", "minecraft:oak_log"),
                        CraftGrid.shaped(Icon.of("resonance_altar"), "block.relicforge.resonance_altar",
                                "minecraft:amethyst_shard", "minecraft:amethyst_block", "minecraft:amethyst_shard",
                                "minecraft:iron_ingot", "", "minecraft:iron_ingot",
                                "minecraft:polished_deepslate", "minecraft:polished_deepslate", "minecraft:polished_deepslate"),
                        CraftGrid.shaped(Icon.of("inscription_table"), "block.relicforge.inscription_table",
                                "minecraft:feather", "minecraft:book", "minecraft:ink_sac",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks",
                                "minecraft:oak_log", "", "minecraft:oak_log"),
                        CraftGrid.shaped(Icon.of("quench_trough"), "block.relicforge.quench_trough",
                                "minecraft:iron_ingot", "", "minecraft:iron_ingot",
                                "minecraft:oak_planks", "minecraft:water_bucket", "minecraft:oak_planks",
                                "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"))),
                        cap("workshop", "recipes"));

        book.addChapter("hearth", Icon.relic("rare"))
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.relic("rare"), "guide.relicforge.ui.fuse.top",
                                List.of(Icon.relic("rare"), Icon.relic("uncommon"), Icon.relic("common"))),
                        step(Icon.of("relic_forge"), Icon.relic("fabled"), "guide.relicforge.ui.fuse.shared",
                                List.of(Icon.relic("rare"), Icon.relic("rare"), Icon.relic("uncommon"))))), cap("hearth", "fusion"))
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.relic("uncommon"), "guide.relicforge.ui.ten_shards",
                                List.of(Icon.shard("uncommon", 10))),
                        step(Icon.of("relic_forge"), Icon.relic("rare"), "guide.relicforge.ui.ten_shards",
                                List.of(Icon.shard("rare", 10))))), cap("hearth", "shards"))
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "iron", "common"), "", List.of(
                                Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:iron_ingot"))),
                        step(Icon.of("relic_forge"), Icon.artifact("ring", "gold", "common"), "", List.of(
                                Icon.of("minecraft:gold_ingot"), Icon.of("minecraft:gold_ingot"), Icon.of("minecraft:gold_ingot"))),
                        step(Icon.of("relic_forge"), Icon.artifact("helmet", "facsimile_plate", "common"), "", List.of(
                                Icon.of("facsimile_plate"), Icon.of("facsimile_plate"), Icon.of("facsimile_plate"), Icon.of("facsimile_plate"))),
                        step(Icon.of("relic_forge"), Icon.artifact("pickaxe", "copper", "common"), "", List.of(
                                Icon.of("minecraft:copper_ingot"), Icon.of("minecraft:copper_ingot"), Icon.of("minecraft:copper_ingot")))))
                        .strip("guide.relicforge.ui.materials", materials()), cap("hearth", "artifacts"));

        book.addChapter("artifacts", Icon.artifact("blade", "iron", "fabled"))
                // rf325: the material sets the rank; shards no longer raise it, and only Lattice Ingots make Fabled.
                .page(() -> new RecipeDemo(List.of(
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "iron", "common"), "rarity.relicforge.common", iron(3)),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "diamond", "uncommon"), "rarity.relicforge.uncommon",
                                java.util.Collections.nCopies(3, Icon.of("minecraft:diamond"))),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "netherite", "rare"), "rarity.relicforge.rare",
                                java.util.Collections.nCopies(3, Icon.of("minecraft:netherite_ingot"))),
                        step(Icon.of("relic_forge"), Icon.artifact("blade", "annex_lattice", "fabled"), "rarity.relicforge.fabled",
                                java.util.Collections.nCopies(3, Icon.of("lattice_ingot"))))), cap("artifacts", "shards"))
                .page(TierTable::new, cap("artifacts", "tiers"))
                .page(RankFloors::new, cap("artifacts", "floors"))
                .page(ArmourClasses::new, cap("artifacts", "classes"))
                .page(WeaponRack::new, cap("artifacts", "weapons"))
                // rf320: sigil stones, set at an anvil, and the ones the Invoke Sigil key fires.
                .page(SigilDemo::new, cap("artifacts", "sigils"))
                .page(() -> entries("guide.relicforge.ui.sigils", 3, 0xFF4FE0C8, "guide.relicforge.ui.sigil.",
                        List.of("colossus", "rift", "faultline", "well", "hourglass", "stormcaller", "rampart", "displacement", "tessellation")),
                        cap("artifacts", "sigil_list"))
                // rf324: utility artifacts (rf322; the Rebreather since Abyss step 3). Where the Staff Key's door goes is not written down.
                .page(UtilityDemo::new, cap("artifacts", "utility"));

        book.addChapter("stages", Icon.workpiece(0.9))
                .page(HeatDemo::new, cap("stages", "furnace"))
                .page(AnvilDemo::new, cap("stages", "anvil"))
                .page(AltarDemo::new, cap("stages", "altar"))
                .page(RuneDemo::new, cap("stages", "table"))
                .page(QuenchDemo::new, cap("stages", "trough"))
                .page(MediaCompare::new, cap("stages", "media"))
                .page(HeatHudDemo::new, cap("heat", "cooling"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("forge_tongs"), "item.relicforge.forge_tongs",
                        "", "minecraft:iron_ingot", "",
                        "", "minecraft:iron_ingot", "minecraft:iron_nugget",
                        "", "minecraft:stick", ""))), cap("heat", "tongs"))
                // Quality was its own chapter until rf320; folded in here to make room in the tab list.
                .page(QualityDemo::new, cap("quality", "grades"))
                .page(AidsDemo::new, cap("quality", "aids"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("forge_flux", 4), "item.relicforge.forge_flux",
                        "minecraft:bone_meal", "minecraft:sand", "",
                        "minecraft:clay_ball", "minecraft:redstone", "",
                        "", "", ""))), cap("quality", "flux"));

        book.addChapter("upgrades", Icon.block("forge_anvil", "resonant"))
                .page(() -> new RecipeDemo(List.of(
                        step(null, Icon.block("forge_anvil", "tempered"), "workshop.relicforge.tier.tempered",
                                List.of(Icon.block("forge_anvil", "crude"), Icon.of("minecraft:diamond"), Icon.shard("common", 2))),
                        step(null, Icon.block("forge_anvil", "resonant"), "workshop.relicforge.tier.resonant",
                                List.of(Icon.block("forge_anvil", "tempered"), Icon.of("minecraft:netherite_ingot"), Icon.shard("rare", 3))))),
                        cap("upgrades", "how"))
                .page(TierTable::new, cap("upgrades", "tiers"))
                .page(RepairDemo::new, cap("repair", "anvil"));

        book.addChapter("relics", Icon.relic("mythic"))
                .page(RadialDemo::new, cap("relics", "cast"))
                .page(RelicAnatomy::new, cap("relics", "anatomy"))
                .page(RoleDemo::new, cap("relics", "roles"))
                .page(CastWays::new, cap("relics", "ways"))
                .page(ElementWheel::new, cap("relics", "elements"))
                .page(com.jams.relicforge.core.guide.visual.ElementHits::new, cap("relics", "element_hits"))
                .page(CoreHudDemo::new, cap("relics", "hud"))
                .page(ResourceStrips::new, cap("relics", "resources"))
                .page(SkyDemo::new, cap("relics", "sky"))
                .page(WayDemo::new, cap("relics", "way"))
                .page(com.jams.relicforge.core.guide.visual.MinimapDemo::new, cap("relics", "minimap"))
                .page(ShardFuseDemo::new, cap("relics", "fuse"))
                .page(SacrificeDemo::new, cap("relics", "level"))
                .page(MetamorphDemo::new, cap("relics", "metamorph"));

        book.addChapter("signatures", Icon.relic("fabled"))
                .page(SignatureDemo::new, cap("signatures", "stacks"))
                .page(SignatureParts::new, cap("signatures", "parts"))
                .page(SignatureDepth::new, cap("signatures", "depth"))
                .page(StackHudDemo::new, cap("signatures", "hud"))
                .page(SignatureKinds::new, cap("signatures", "kinds"))
                .page(ImprintDemo::new, cap("signatures", "imprint"))
                .page(AuraDemo::new, cap("signatures", "aura"));

        book.addChapter("ranks", Icon.relic("mythic"))
                .page(() -> grid("guide.relicforge.ui.ranks.set_pieces", 3, Draw.rank(3),
                        "relicforge.delivery.", List.of("stasis_field", "inversion", "fault_line", "tidal_wall", "doppelganger", "familiar",
                                "possession", "siege_engine", "slip_stream"),
                        List.of("relicforge.motif.conduit", "relicforge.payload.usurp", "guide.relicforge.ui.set.foresight")),
                        cap("ranks", "set_pieces"))
                .page(UnleashDemo::new, cap("ranks", "unleash"))
                .page(() -> grid("guide.relicforge.ui.ranks.calamities", 2, Draw.rank(4), "calamity.relicforge.",
                        List.of("world_stop", "starfall", "armoury", "singularity", "unbound", "pantheon", "blight", "second_sky",
                                "undoing", "behemoth"), List.of()), cap("ranks", "calamities"))
                .page(BargainCards::new, cap("ranks", "bargains"))
                .page(TwinDemo::new, cap("ranks", "awakening"));

        book.addChapter("martial", Icon.artifact("katana", "iron", "rare"))
                .page(MartialDemo::new, cap("martial", "arts"))
                .page(MartialList::new, cap("martial", "list"));

        // rf377: three sections (carving arrays, the Runeworks modules by role, example works with power first).
        book.addChapter("runes", Icon.artifact("awl", "iron", "rare"))
                .section("guide.relicforge.section.runes.carving")
                .page(SlateDemo::new, cap("runes", "slate"))
                .page(ArrayDemo::new, cap("runes", "arrays"))
                .page(MachineDemo::new, cap("runes", "machines"))
                .page(BodyDemo::new, cap("runes", "bodies"))
                .page(RuneTable::new, cap("runes", "list"))
                .section("guide.relicforge.section.runes.works")
                .page(() -> new RuneTable(RuneTable.WORKS), cap("runes", "works"))
                .page(() -> new ShapeModels(ShapeModels.FIRST), cap("runes", "shapes_first"))
                .page(() -> new ShapeModels(ShapeModels.SECOND), cap("runes", "shapes_second"))
                .page(() -> new ShapeModels(ShapeModels.THIRD), cap("runes", "shapes_third"))
                .page(() -> new ShapeModels(ShapeModels.FOURTH), cap("runes", "shapes_fourth"))
                .page(() -> new ShapeModels(ShapeModels.FIFTH), cap("runes", "shapes_fifth"))
                .page(() -> new ShapeModels(ShapeModels.SIXTH), cap("runes", "shapes_sixth"))
                .section("guide.relicforge.section.runes.plans")
                .page(() -> new WorksPlans(WorksPlans.Plan.POWER), cap("runes", "plan_power"))
                .page(() -> new WorksPlans(WorksPlans.Plan.ORE), cap("runes", "plan_ore"))
                .page(() -> new WorksPlans(WorksPlans.Plan.FIELD), cap("runes", "plan_field"))
                .page(() -> new WorksPlans(WorksPlans.Plan.BREW), cap("runes", "plan_brew"))
                .page(() -> new WorksPlans(WorksPlans.Plan.REROLL), cap("runes", "plan_reroll"));

        book.addChapter("alchemy", Icon.brew(0, false))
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
                .page(GrindDemo::new, cap("alchemy", "grind"))
                .page(SteepDemo::new, cap("alchemy", "steep"))
                .page(DistilDemo::new, cap("alchemy", "distil"))
                .page(SealBenchDemo::new, cap("alchemy", "seal"))
                .page(FormsDemo::new, cap("alchemy", "forms"))
                .page(ToxicityDemo::new, cap("alchemy", "toxicity"))
                .page(SealRunesDemo::new, cap("alchemy", "seals"))
                .page(DoseDemo::new, cap("alchemy", "doses"));

        book.addChapter("character", Icon.of("minecraft:experience_bottle"))
                .page(AssimilationDemo::new, cap("character", "level"))
                .page(AttributeSheet::new, cap("character", "attributes"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("assimilation_tonic"), "item.relicforge.assimilation_tonic",
                        "minecraft:glass_bottle", "minecraft:amethyst_shard", "minecraft:amethyst_shard",
                        "minecraft:ghast_tear", "minecraft:golden_carrot", "",
                        "", "", ""))), cap("character", "tonic"));

        book.addChapter("facsimiles", Icon.of("facsimile_eye"))
                .page(() -> new CreatureShowcase("facsimile"), cap("facsimiles", "intro"))
                .page(() -> new ThreatList(List.of("blade", "hands", "lunge", "spit", "brood", "maw", "blisters", "cord")),
                        cap("facsimiles", "threats"))
                .page(FlightDemo::new, cap("facsimiles", "winged"))
                .page(() -> new ThreatList(List.of("gills", "fin", "ram", "thrash", "flop"), new DragDemo()), cap("facsimiles", "swimmers"))
                .page(SizeChart::new, cap("facsimiles", "sunken"))
                .page(() -> new DropGrid(List.of(
                        new DropGrid.Row("guide.relicforge.ui.drops.parts", List.of("facsimile_membrane", "facsimile_gill", "facsimile_fin",
                                "facsimile_rib", "facsimile_bile", "facsimile_cord")),
                        new DropGrid.Row("guide.relicforge.ui.drops.sunken", List.of("facsimile_fang", "facsimile_scale", "facsimile_fluke",
                                "facsimile_lure", "facsimile_barbel", "megalodon_jaw")))), cap("facsimiles", "drops"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("mutant_effigy"), "item.relicforge.mutant_effigy",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains",
                        "facsimile_remains", "relic_shard", "facsimile_remains",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains"))), cap("facsimiles", "mutant"))
                // No chapter for where they come from: it's meant to be found, not read about. Just a page someone
                // tore out and tucked back in.
                .page(TornPage::new, cap("facsimiles", "torn"))
                .page(TornPage::deeper, cap("facsimiles", "torn_deeper"))
                .page(TornPage::shops, cap("facsimiles", "torn_shops"))
                .page(TornPage::copies, cap("facsimiles", "torn_copies"))
                // rf373 (Abyss step 6): someone who went down the drain in the deep end.
                .page(TornPage::abyss, cap("facsimiles", "torn_abyss"))
                // rf292 (Backrooms bosses, step 5): a staff notice from in there, then what the Smith learned of its staff.
                .page(TornPage::staff, cap("facsimiles", "torn_staff"))
                .page(TornPage::staffMore, cap("facsimiles", "torn_staff_more"))
                .page(TornPage::reservoir, cap("facsimiles", "torn_reservoir"))
                .page(() -> grid("guide.relicforge.ui.heads", 2, 0xFFE8D44D, "guide.relicforge.ui.head.",
                        List.of("custodian", "attendant", "foreman", "lifeguard", "floorwalker", "night_manager", "principal", "archivist",
                                "leviathan"), List.of()), cap("facsimiles", "heads"))
                .page(() -> new DropGrid(List.of(
                        new DropGrid.Row("guide.relicforge.ui.drops.heads", List.of("name_badge", "relic_shard")),
                        new DropGrid.Row("guide.relicforge.ui.drops.fixtures", List.of("ceiling_tile_scrap", "headlight_lens", "pressure_gauge",
                                "lane_rope_float", "mannequin_hand", "hotel_room_key", "locker_key", "library_card")),
                        new DropGrid.Row("guide.relicforge.ui.drops.abyss", List.of("leviathan_baleen", "leviathan_jaw")))), cap("facsimiles", "heads_loot"))
                // rf324: the Fixtures set (rf321), a perk for each level's fixture worn.
                .page(() -> entries("guide.relicforge.ui.fixtures", 2, 0xFFE8D44D, "item.relicforge.",
                        List.of("ceiling_tile_scrap", "headlight_lens", "pressure_gauge", "lane_rope_float", "mannequin_hand",
                                "hotel_room_key", "locker_key", "library_card", "leviathan_baleen")), cap("facsimiles", "fixtures"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("requisition_lobby"), "item.relicforge.requisition_lobby",
                        "facsimile_remains", "ceiling_tile_scrap", "facsimile_remains",
                        "facsimile_remains", "relic_shard", "facsimile_remains",
                        "facsimile_remains", "facsimile_remains", "facsimile_remains"))), cap("facsimiles", "requisition"));

        book.addChapter("death", Icon.of("minecraft:totem_of_undying"))
                .page(DeathSplit::new, cap("death", "split"))
                .page(ReviveDemo::new, cap("death", "revive"))
                .page(VoidRescue::new, cap("death", "keepsakes"));

        // rf320: the endgame. The Blight in the overworld, the Ledger's contracts, and the Annex beyond the Breach.
        book.addChapter("blight", Icon.of("blight_heart"))
                .page(BlightTurn::new, cap("blight", "corruption"))
                .page(HiveMap::new, cap("blight", "hives"))
                .page(() -> entries("guide.relicforge.ui.works", 2, 0xFF4FE0C8, "guide.relicforge.ui.works.",
                        List.of("apex", "siphon", "foundry", "refinery", "mast", "turret", "mortar", "thorn", "tether", "shield")),
                        cap("blight", "works"))
                .page(HoldSection::new, cap("blight", "holds"))
                .page(SovereignParts::new, cap("blight", "sovereign"))
                .page(HegemonOrigins::new, cap("blight", "hegemons"))
                .page(CrucibleDemo::new, cap("blight", "crucible"))
                .page(() -> new DropGrid(List.of(
                        new DropGrid.Row("guide.relicforge.ui.drops.blight", List.of("blight_ichor")),
                        new DropGrid.Row("guide.relicforge.ui.drops.hegemon", List.of("hegemon_kernel_shard", "hegemon_kernel", "blight_model",
                                "sigil_stone")))), cap("blight", "spoils"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("hegemon_kernel"), "item.relicforge.hegemon_kernel",
                        "hegemon_kernel_shard", "hegemon_kernel_shard", "hegemon_kernel_shard",
                        "hegemon_kernel_shard", "hegemon_kernel_shard", "",
                        "", "", ""))), cap("blight", "kernel"));

        book.addChapter("ledger", Icon.of("ledger_board"))
                .page(() -> new CraftGrid(List.of(CraftGrid.shaped(Icon.of("ledger_board"), "block.relicforge.ledger_board",
                        "minecraft:oak_planks", "minecraft:paper", "minecraft:oak_planks",
                        "minecraft:paper", "blight_ichor", "minecraft:paper",
                        "minecraft:stick", "", "minecraft:stick"))), cap("ledger", "board"))
                .page(() -> entries("guide.relicforge.ui.ledger.contracts", 2, 0xFF4FE0C8, "ledger.relicforge.kind.",
                        List.of("survey", "purge", "cut", "dethrone", "sever", "witness", "unmake", "rescue", "recover", "hunt", "hold_line", "seal")),
                        cap("ledger", "contracts"))
                // Errands that point into the Backrooms stay off the page: it's meant to be found, not read about.
                .page(() -> entries("guide.relicforge.ui.ledger.errands", 3, Draw.EMBER, "ledger.relicforge.kind.",
                        List.of("commission", "temper", "forge", "armourer", "requisition", "brew", "disarm", "delve", "bounty")),
                        cap("ledger", "errands"))
                .page(RiskCards::new, cap("ledger", "risks"))
                .page(RenownLadder::new, cap("ledger", "renown"))
                // rf324: the Warden's shop (rf321), opened by sneak-use.
                .page(() -> entries("guide.relicforge.ui.warden_shop", 1, Draw.GOOD, "guide.relicforge.ui.warden.",
                        List.of("novice", "apprentice", "journeyman", "expert", "master")), cap("ledger", "warden"));

        book.addChapter("annex", Icon.of("breach_key"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("breach_gate"), "block.relicforge.breach_gate",
                                "minecraft:crying_obsidian", "blight_ichor", "minecraft:crying_obsidian",
                                "blight_ichor", "minecraft:ender_eye", "blight_ichor",
                                "minecraft:crying_obsidian", "blight_ichor", "minecraft:crying_obsidian"),
                        CraftGrid.shaped(Icon.of("breach_key"), "item.relicforge.breach_key",
                                "hegemon_kernel", "blight_ichor", "blight_ichor",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""))), cap("annex", "recipes"))
                .page(BreachDemo::new, cap("annex", "breach"))
                .page(() -> entries("guide.relicforge.ui.annex.risks", 2, Draw.BAD, "annex.relicforge.risk.",
                        List.of("no_healing", "one_life", "hunted", "lightless", "swift", "sealed", "choir", "second_mind")),
                        cap("annex", "risks"))
                .page(HaulDemo::new, cap("annex", "haul"))
                .page(AnnexDeath::new, cap("annex", "death"))
                .page(AttentionRing::new, cap("annex", "attention"))
                .page(() -> new CraftGrid(List.of(
                        CraftGrid.shaped(Icon.of("recall_flare"), "item.relicforge.recall_flare",
                                "minecraft:firework_rocket", "minecraft:ender_pearl", "minecraft:echo_shard",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""),
                        CraftGrid.shaped(Icon.of("ward_lantern"), "block.relicforge.ward_lantern",
                                "minecraft:soul_lantern", "minecraft:amethyst_shard", "",
                                "blight_ichor", "blight_ichor", "",
                                "", "", ""))), cap("annex", "tools"))
                .page(() -> entries("guide.relicforge.ui.annex.districts", 2, 0xFF4FE0C8, "annex.relicforge.district.",
                        List.of("foundry_yards", "refinery_flats", "mast_forest", "index_cloisters", "siphon_fields", "convergence")),
                        cap("annex", "districts"))
                .page(UnderbellyShaft::new, cap("annex", "underbelly"))
                .page(() -> new DropGrid(List.of(
                        new DropGrid.Row("guide.relicforge.ui.drops.annex", List.of("lattice_ingot", "sigil_stone", "breach_key",
                                "hegemon_kernel_shard", "minecraft:white_banner")))), cap("annex", "rewards"));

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

    /** A grid of named things: {@code namePrefix + id}, each hinted by {@code guide.relicforge.ui.hint.<header's last part>.<id>}. */
    private static EntryGrid entries(String header, int cols, int colour, String namePrefix, List<String> ids) {
        String hints = "guide.relicforge.ui.hint." + header.substring(header.lastIndexOf('.') + 1) + ".";
        List<EntryGrid.Entry> out = new java.util.ArrayList<>();
        for (String id : ids) out.add(new EntryGrid.Entry(namePrefix + id, hints + id));
        return new EntryGrid(header, out, cols, colour);
    }

    /**
     * A grid of named things: {@code ids} named {@code prefix + id} with the hint {@code guide.relicforge.ui.hint.<id>},
     * then {@code extra} keys (named by themselves, hinted by {@code <key>.hint} under {@code guide.relicforge.ui.hint.}).
     */
    private static EntryGrid grid(String header, int cols, int colour, String prefix, List<String> ids, List<String> extra) {
        List<EntryGrid.Entry> entries = new java.util.ArrayList<>();
        for (String id : ids) entries.add(new EntryGrid.Entry(prefix + id, "guide.relicforge.ui.hint." + id));
        for (String key : extra) entries.add(new EntryGrid.Entry(key, "guide.relicforge.ui.hint." + key.substring(key.lastIndexOf('.') + 1)));
        return new EntryGrid(header, entries, cols, colour);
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
