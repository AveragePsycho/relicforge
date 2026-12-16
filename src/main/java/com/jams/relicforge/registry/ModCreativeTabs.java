package com.jams.relicforge.registry;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.Set;

public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RelicForge.MODID);

    /** Facsimile and Mutant parts, in the order they were added (also the Artifacts tab's materials). */
    static final java.util.List<RegistryObject<? extends net.minecraft.world.item.Item>> FACSIMILE_PARTS = java.util.List.of(
            ModItems.FACSIMILE_PLATE, ModItems.FACSIMILE_SINEW, ModItems.FACSIMILE_TOOTH, ModItems.FACSIMILE_EYE, ModItems.FACSIMILE_MEMBRANE,
            ModItems.FACSIMILE_GILL, ModItems.FACSIMILE_FIN, ModItems.FACSIMILE_RIB, ModItems.FACSIMILE_BILE, ModItems.FACSIMILE_CORD,
            ModItems.FACSIMILE_FANG, ModItems.FACSIMILE_SCALE, ModItems.FACSIMILE_FLUKE, ModItems.FACSIMILE_LURE, ModItems.FACSIMILE_BARBEL,
            ModItems.MEGALODON_JAW, ModItems.MUTANT_CARAPACE, ModItems.MUTANT_HEART);

    /** The mod's spawn eggs: in its own tab and in vanilla's Spawn Eggs tab (ModTabContents). */
    public static final java.util.List<RegistryObject<? extends net.minecraft.world.item.Item>> SPAWN_EGGS = java.util.List.of(
            ModItems.FACSIMILE_SPAWN_EGG, ModItems.SUNKEN_FACSIMILE_SPAWN_EGG, ModItems.WINGED_FACSIMILE_SPAWN_EGG,
            ModItems.MIMIC_FACSIMILE_SPAWN_EGG, ModItems.BLOOMED_SPAWN_EGG, ModItems.MUTANT_FACSIMILE_SPAWN_EGG, ModItems.DEPARTMENT_HEAD_SPAWN_EGG,
            ModItems.BLIGHT_TENDER_SPAWN_EGG, ModItems.BLIGHT_CONSTRUCT_SPAWN_EGG, ModItems.BLIGHT_SENTRY_SPAWN_EGG,
            ModItems.BLIGHT_SOVEREIGN_SPAWN_EGG, ModItems.BLIGHT_HEGEMON_SPAWN_EGG, ModItems.ANNEX_CONSTRUCT_SPAWN_EGG,
            ModItems.BARGAINER_SPAWN_EGG, ModItems.DOPPELGANGER_SPAWN_EGG);

    /**
     * The mod's items for players (polish package 18), grouped: the guide and the workshop, the alchemy lab, shards,
     * what Facsimiles and Mutants leave, the Backrooms' badges and Requisitions, then the mod's spawn eggs. The Blight
     * and the Annex have their own tab ({@link #BLIGHT}). Sample relics from fixed seeds come last, for operators only
     * (the Operator Items Tab option), so a server's creative players and JEI/EMI don't list made-up relics.
     */
    public static final RegistryObject<CreativeModeTab> RELICS = TABS.register("relics", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge"))
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> RelicNbt.toStack(RelicContent.generator().generate(Rarity.FABLED, 1L, Set.of())))
            .displayItems((parameters, output) -> {
                workshop(output);
                // What Facsimiles and Mutants leave, and the effigy that calls a Mutant.
                output.accept(ModItems.FACSIMILE_REMAINS.get());
                for (var part : FACSIMILE_PARTS) output.accept(part.get());
                output.accept(ModItems.MUTANT_EFFIGY.get());
                // Backrooms bosses (rf279-rf291; rf292 step 5): the name badge, then each level's Requisition and material, in the levels' order.
                output.accept(ModItems.NAME_BADGE.get());
                output.accept(ModItems.FORMAL_COMPLAINT.get());   // rf485
                for (var pr : ModItems.PROVISIONS.values()) output.accept(pr.get());   // audit D
                for (var g : ModItems.CITY_GOODS.values()) output.accept(g.get());   // outbreak thread D
                output.accept(ModItems.EMPTY_BOTTLE.get());   // sneaking past the Bloom (N7)
                output.accept(ModItems.LOOSE_BRICK.get());
                output.accept(ModItems.BARRICADE_BOARDS.get());
                for (var b : com.jams.relicforge.bloom.dress.BloomBlocks.ITEMS.values()) output.accept(b.get());   // outbreak thread G
                output.accept(ModItems.STAFF_MEMO.get());
                output.accept(ModItems.CASEBOOK.get());        // secrets step 3
                output.accept(ModItems.INCIDENT_BOARD.get());
                output.accept(ModItems.REQUISITION_LOBBY.get());
                output.accept(ModItems.CEILING_TILE_SCRAP.get());
                output.accept(ModItems.REQUISITION_PARKADE.get());
                output.accept(ModItems.HEADLIGHT_LENS.get());
                output.accept(ModItems.REQUISITION_BOILER_ROOMS.get());
                output.accept(ModItems.PRESSURE_GAUGE.get());
                output.accept(ModItems.REQUISITION_POOL_ROOMS.get());
                output.accept(ModItems.LANE_ROPE_FLOAT.get());
                output.accept(ModItems.REQUISITION_MALL.get());
                output.accept(ModItems.MANNEQUIN_HAND.get());
                output.accept(ModItems.REQUISITION_HOTEL.get());
                output.accept(ModItems.HOTEL_ROOM_KEY.get());
                output.accept(ModItems.REQUISITION_SCHOOL.get());
                output.accept(ModItems.LOCKER_KEY.get());
                output.accept(ModItems.REQUISITION_LIBRARY.get());
                output.accept(ModItems.LIBRARY_CARD.get());
                output.accept(ModItems.SECURITY_KEYCARD.get());
                output.accept(ModItems.ARCHIVIST_PAGE.get());
                output.accept(ModItems.REQUISITION_ABYSS.get());
                output.accept(ModItems.LEVIATHAN_BALEEN.get());
                output.accept(ModItems.LEVIATHAN_JAW.get());
                for (var egg : SPAWN_EGGS) output.accept(egg.get());
                if (!parameters.hasPermissions()) return;
                for (Rarity rarity : Rarity.values()) {
                    for (int i = 0; i < 4; i++) {
                        long seed = Seeds.combine(rarity.ordinal(), i);
                        output.accept(RelicNbt.toStack(RelicContent.generator().generate(rarity, seed, Set.of())));
                    }
                }
            })
            .build());

    /**
     * The Blight and the Annex (polish package 18): the Ledger and the Annex's gear, the Hegemons' prizes, Hive ichor,
     * then the Blight's building blocks and the Works' machines and defences, for builders and server staff.
     */
    public static final RegistryObject<CreativeModeTab> BLIGHT = TABS.register("blight", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.blight"))
            .withTabsBefore(RELICS.getId())
            .icon(() -> new net.minecraft.world.item.ItemStack(ModItems.HEGEMON_KERNEL.get()))
            .displayItems((parameters, output) -> {
                output.accept(ModItems.LEDGER_BOARD.get());
                for (com.jams.relicforge.core.research.Grade g : com.jams.relicforge.core.research.Grade.values()) {
                    net.minecraft.world.item.ItemStack satchel = new net.minecraft.world.item.ItemStack(ModItems.RESEARCH_SATCHEL.get());
                    satchel.getOrCreateTag().putString(com.jams.relicforge.research.ResearchSatchelItem.GRADE, g.id());
                    output.accept(satchel);
                }
                output.accept(com.jams.relicforge.research.ResearchSlipItem.create(com.jams.relicforge.core.research.Grade.FINDING));
                for (com.jams.relicforge.core.relic.Rarity r : com.jams.relicforge.core.relic.Rarity.values())
                    output.accept(com.jams.relicforge.leaf.margin.InkstoneItem.of(com.jams.relicforge.core.leaf.margin.Inkstone.plain(r,
                            new com.jams.relicforge.core.random.SeededRandom(r.ordinal() + 7))));
                output.accept(ModItems.ERASURE_SLIP.get());
                for (int size = 1; size <= 3; size++)
                    output.accept(com.jams.relicforge.leaf.margin.QuireItem.of(com.jams.relicforge.core.leaf.margin.Quire.of(
                            com.jams.relicforge.core.relic.Rarity.values()[size + 1], size, "storm", new com.jams.relicforge.core.random.SeededRandom(size))));
                output.accept(ModItems.BREACH_GATE.get());
                output.accept(ModItems.BREACH_KEY.get());
                output.accept(com.jams.relicforge.blight.annex.KeyImprintItem.of(com.jams.relicforge.blight.annex.KeyImprintItem.ADD));
                output.accept(com.jams.relicforge.blight.annex.KeyImprintItem.of(com.jams.relicforge.blight.annex.KeyImprintItem.REROLL));
                output.accept(ModItems.WARD_LANTERN.get());
                output.accept(ModItems.RECALL_FLARE.get());
                output.accept(ModItems.LATTICE_INGOT.get());
                for (var regalia : ModItems.REGALIA.values()) output.accept(regalia.get());
                for (int n = 1; n <= com.jams.relicforge.core.blight.TornPageSet.PAGES; n++) output.accept(com.jams.relicforge.item.TornPageItem.of(n));
                output.accept(ModItems.HEGEMON_KERNEL_SHARD.get());
                output.accept(ModItems.BOSS_TROPHY.get());
                output.accept(ModItems.HEART_SEED.get());
                output.accept(ModItems.THRONE_SLIVER.get());
                output.accept(ModItems.HEGEMON_KERNEL.get());
                output.accept(ModItems.HEGEMON_MODEL.get());
                output.accept(ModItems.BLIGHT_ICHOR.get());
                for (var block : java.util.List.of(ModItems.BLIGHT_CHITIN, ModItems.BLIGHT_COMB, ModItems.BLIGHT_RESIN, ModItems.BLIGHT_PLATING,
                        ModItems.BLIGHT_CHITIN_STAIRS, ModItems.BLIGHT_CHITIN_SLAB, ModItems.BLIGHT_CHITIN_WALL, ModItems.BLIGHT_PILLAR,
                        ModItems.BLIGHT_TRUSS, ModItems.BLIGHT_STRUT, ModItems.BLIGHT_GANTRY, ModItems.BLIGHT_PIPE, ModItems.BLIGHT_MEMBRANE,
                        ModItems.BLIGHT_GLYPH, ModItems.BLIGHT_GRILLE,
                        // The Works' machines and defences, the Heart last.
                        ModItems.BLIGHT_VENT, ModItems.BLIGHT_LENS, ModItems.BLIGHT_ROTOR, ModItems.BLIGHT_BODY, ModItems.BLIGHT_SPECIMEN,
                        ModItems.BLIGHT_SLEEPER, ModItems.BLIGHT_PORT, ModItems.BLIGHT_WARD, ModItems.BLIGHT_SHIELD, ModItems.BLIGHT_TURRET,
                        ModItems.BLIGHT_MORTAR, ModItems.BLIGHT_THORN, ModItems.BLIGHT_TETHER, ModItems.BLIGHT_HEART)) {
                    output.accept(block.get());
                }
            })
            .build());

    /**
     * The test suite: one hand-built relic per delivery, payoff, motif and key modifier, each with
     * a "Test:" note saying what to do and what should happen. Shift on any relic explains it. Operators only (the
     * Operator Items Tab option): an empty tab isn't shown, so a server's creative players never see it.
     */
    public static final RegistryObject<CreativeModeTab> DEMO = TABS.register("demo", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.demo"))
            .withTabsBefore(ModCreativeTabs.ARTIFACTS.getId())
            .icon(() -> RelicNbt.toStack(com.jams.relicforge.core.explain.DemoRelics.all(RelicContent.pool()).get(0).genome()))
            .displayItems((parameters, output) -> {
                if (!parameters.hasPermissions()) return;
                for (var demo : com.jams.relicforge.core.explain.DemoRelics.all(RelicContent.pool())) {
                    var stack = RelicNbt.demoStack(demo.genome(), demo.id());
                    if (demo.id().equals(com.jams.relicforge.core.explain.DemoRelics.TWINS)) { // rf128: and its twin, tied to it
                        var twin = com.jams.relicforge.rank.TwinBond.pairFor(demo.genome(), stack);
                        twin.getOrCreateTag().putString(RelicNbt.DEMO, demo.id());
                        output.accept(stack);
                        output.accept(twin);
                        continue;
                    }
                    output.accept(stack);
                }
                // Emblems step 5: a made-up emblem of each purpose, four Rare relics bound at A (as /relicforge emblem demo).
                var purposes = RelicContent.purposes();
                for (var purpose : purposes.all()) {
                    var picked = com.jams.relicforge.core.emblem.DemoEmblems.pick(RelicContent.generator(), purposes, RelicContent.pool(),
                            purpose.id(), 4, Rarity.RARE, Seeds.combine(0xE3B1E3L, purpose.order()));
                    if (picked.size() < com.jams.relicforge.core.emblem.EmblemRules.MIN_MEMBERS) continue;
                    java.util.List<net.minecraft.world.item.ItemStack> members = new java.util.ArrayList<>();
                    for (var g : picked) members.add(RelicNbt.toStack(g));
                    output.accept(com.jams.relicforge.item.EmblemNbt.toStack(purpose.id(), com.jams.relicforge.core.emblem.EmblemRules.Grade.A, members,
                            "minecraft:gold_ingot"));
                }
            })
            .build());

    /**
     * Artifacts (depth pass, step 3), for testing: every kind at every rank from fixed seeds, then a
     * chestplate or ring in each material, then the parts they're made of.
     */
    public static final RegistryObject<CreativeModeTab> ARTIFACTS = TABS.register("artifacts", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.artifacts"))
            .withTabsBefore(BLIGHT.getId())
            .icon(() -> new net.minecraft.world.item.ItemStack(ModItems.artifact(com.jams.relicforge.core.artifact.ArtifactKind.BLADE)))
            .displayItems((parameters, output) -> {
                var gen = RelicContent.artifactGenerator();
                // Test pieces (Jams 2026-12-10): forged pieces with workmanship for the Assembly Bench, frames, ready builds.
                com.jams.relicforge.artifact.ForgedSamples.accept(output::accept);
                for (var part : FACSIMILE_PARTS) output.accept(part.get());
                output.accept(ModItems.BLIGHT_ICHOR.get());
                // rf270: one stone of every sigil, at Rare (a twist) and Mythic (two), plain ones then Blighted.
                for (var sigil : RelicContent.artifacts().sigils()) {
                    for (Rarity r : java.util.List.of(Rarity.RARE, Rarity.MYTHIC)) {
                        if (!r.atLeast(sigil.minRarity()) || sigil.blighted() && r != Rarity.MYTHIC) continue;
                        output.accept(com.jams.relicforge.sigil.SigilNbt.toStack(com.jams.relicforge.core.artifact.Sigils.roll(sigil,
                                Seeds.ofString(sigil.id() + r.id()), r)));
                    }
                }
                for (com.jams.relicforge.core.artifact.ArtifactKind kind : com.jams.relicforge.core.artifact.ArtifactKind.values()) {
                    for (Rarity rarity : Rarity.values()) {
                        long seed = Seeds.combine(kind.ordinal() * 31L + rarity.ordinal(), 7);
                        gen.generate(seed, com.jams.relicforge.core.artifact.ArtifactGenerator.Request.of(rarity,
                                        com.jams.relicforge.core.artifact.ArtifactGenerator.Source.FORGE).kind(kind))
                                .ifPresent(g -> output.accept(com.jams.relicforge.artifact.ArtifactNbt.toStack(g)));
                    }
                }
                // One of every armour class, so cloth to heavy plate can be tried on side by side.
                for (var base : RelicContent.artifacts().bases()) {
                    if (com.jams.relicforge.core.artifact.ArmorClass.of(base) == null) continue;
                    gen.generate(Seeds.ofString(base.id()), com.jams.relicforge.core.artifact.ArtifactGenerator.Request.of(Rarity.RARE,
                                    com.jams.relicforge.core.artifact.ArtifactGenerator.Source.FORGE).base(base.id()).material("iron")
                                    .quality(com.jams.relicforge.core.artifact.Quality.FINE))
                            .ifPresent(g -> output.accept(com.jams.relicforge.artifact.ArtifactNbt.toStack(g)));
                }
                for (var m : RelicContent.artifacts().materials()) {
                    var kind = m.fits(com.jams.relicforge.core.artifact.ArtifactKind.CHESTPLATE)
                            ? com.jams.relicforge.core.artifact.ArtifactKind.CHESTPLATE : com.jams.relicforge.core.artifact.ArtifactKind.RING;
                    gen.generate(Seeds.ofString(m.id()), com.jams.relicforge.core.artifact.ArtifactGenerator.Request.of(Rarity.RARE,
                                    com.jams.relicforge.core.artifact.ArtifactGenerator.Source.FORGE).kind(kind).material(m.id())
                                    .quality(com.jams.relicforge.core.artifact.Quality.FINE))
                            .ifPresent(g -> output.accept(com.jams.relicforge.artifact.ArtifactNbt.toStack(g)));
                }
            })
            .build());

    /**
     * Decor (create-tier plan 05): the building blocks from the places a player has been, each place's Swatch first,
     * then its blocks with their stairs, slabs and walls.
     */
    public static final RegistryObject<CreativeModeTab> DECOR = TABS.register("decor", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.decor"))
            .withTabsBefore(ARTIFACTS.getId())
            .icon(() -> new net.minecraft.world.item.ItemStack(DecorBlocks.ITEMS.get("decor_yellowed_wallpaper").get()))
            .displayItems((parameters, output) -> {
                DecorBlocks.SWATCHES.values().forEach(i -> output.accept(i.get()));
                DecorBlocks.ITEMS.values().forEach(i -> output.accept(i.get()));
            })
            .build());

    /**
     * The workshop's items in the Relics tab: the guide, every station and part, the smith's tools, molds, matrices,
     * Blueprints, the alchemy lab and its sample brews, ore states, Emblem blanks and shards. Also what the testbench
     * stocks its workshop chests with (testbench.Testbench), so they never fall behind the tab.
     */
    public static void workshop(CreativeModeTab.Output output) {
        // The workshop: the guide, the Hearth and its five stations, then the smith's tools.
        output.accept(ModItems.SMITHS_GUIDE.get());
        output.accept(ModItems.RELIC_FORGE.get());
        output.accept(ModItems.BELLOWS_FURNACE.get());
        output.accept(ModItems.FORGE_ANVIL.get());
        output.accept(ModItems.RESONANCE_ALTAR.get());
        output.accept(ModItems.QUENCH_TROUGH.get());
        output.accept(ModItems.SOUL_FONT.get());
        output.accept(ModItems.GRINDSTONE_MILL.get());
        output.accept(ModItems.ARMOURERS_STAND.get());
        output.accept(ModItems.BALANCE_BEAM.get());
        output.accept(ModItems.LATHE.get());
        output.accept(ModItems.STITCHING_FRAME.get());
        output.accept(ModItems.FITTERS_BENCH.get());
        output.accept(ModItems.JEWELLERS_BENCH.get());
        output.accept(ModItems.WIRE_BENCH.get());
        output.accept(ModItems.INLAY_BENCH.get());
        output.accept(ModItems.FORGE_SHELF.get());
        output.accept(ModItems.SMITHS_SQUARE.get());
        output.accept(ModItems.CASTING_TABLE.get());
        output.accept(ModItems.PATTERN_BENCH.get());
        output.accept(com.jams.relicforge.item.MatrixItem.create(com.jams.relicforge.core.workshop.Matrix.BLANK));
        for (String l : com.jams.relicforge.core.workshop.Matrix.LEANS) {
            output.accept(com.jams.relicforge.item.MatrixItem.create(l));
            output.accept(com.jams.relicforge.item.MatrixPatternItem.create(l));
        }
        output.accept(ModItems.FORGE_CHIMNEY.get());
        output.accept(ModItems.HAMMER_RACK.get());
        output.accept(ModItems.STATION_BRACE.get());
        output.accept(ModItems.KILN_DRAIN.get());
        output.accept(ModItems.KILN_TANK.get());
        output.accept(ModItems.FAUCET.get());
        output.accept(ModItems.POUR_CHANNEL.get());
        output.accept(ModItems.OUTPUT_SPOUT.get());
        output.accept(ModItems.KILN_DUCT.get());
        output.accept(ModItems.CASTING_BASIN.get());
        output.accept(ModItems.INGOT_MOLD.get());
        output.accept(com.jams.relicforge.item.PartMoldItem.create(com.jams.relicforge.item.PartMoldItem.SHOT, 0));
        output.accept(ModItems.ANVIL_BED.get());
        output.accept(ModItems.AXLE_FRAME.get());
        output.accept(ModItems.PLANISHING_FLOOR.get());
        output.accept(ModItems.BEAM_SPAN.get());
        output.accept(ModItems.LATHE_BED.get());
        output.accept(ModItems.FRAME_RAIL.get());
        output.accept(ModItems.BENCH_SECTION.get());
        output.accept(ModItems.LAPIDARY_BOARD.get());
        output.accept(ModItems.DRAW_RUN.get());
        output.accept(ModItems.INLAY_DESK.get());
        output.accept(ModItems.FONT_RIM.get());
        output.accept(ModItems.CIRCLE_FLOOR.get());
        StationPartBlocks.ITEMS.values().forEach(i -> output.accept(i.get()));
        output.accept(ModItems.FORGE_TONGS.get());
        output.accept(ModItems.FORGE_FLUX.get());
        output.accept(ModItems.PHOENIX_CINDER.get());
        // Sundries (design v2.1): a Mainspring of each rank, then the set pieces at their least rank.
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) output.accept(com.jams.relicforge.sundry.MainspringItem.of(r));
        for (var sp : com.jams.relicforge.sundry.Sundries.setPieces().values()) {
            try {
                output.accept(com.jams.relicforge.sundry.SundryNbt.toStack(com.jams.relicforge.sundry.Sundries.roller()
                        .setPiece(sp, sp.minRarity(), 1L, com.jams.relicforge.core.artifact.Quality.PLAIN)));
            } catch (RuntimeException e) {
                // a datapack's piece that doesn't build is left out of the tab
            }
        }
        for (var base : com.jams.relicforge.core.workshop.Blueprints.drawable(RelicContent.artifacts(), null)) {
            output.accept(com.jams.relicforge.item.BlueprintItem.create(base.id()));
        }
        output.accept(ModItems.POCKET_SEAM.get());
        output.accept(ModItems.RESONANT_POCKET_SEAM.get());
        // The alchemy lab: the Athanor and its four stations, then sample brews and the tonic.
        output.accept(ModItems.ATHANOR.get());
        output.accept(ModItems.MORTAR.get());
        output.accept(ModItems.CRUCIBLE.get());
        output.accept(ModItems.ALEMBIC.get());
        output.accept(ModItems.SEALING_BENCH.get());
        for (com.jams.relicforge.core.alchemy.Brew b : com.jams.relicforge.core.alchemy.SampleBrews.all()) {
            output.accept(com.jams.relicforge.item.FlaskItem.of(b, 0));
        }
        output.accept(ModItems.ASSIMILATION_TONIC.get());
        // Runeworks' ore states, shown as iron.
        output.accept(com.jams.relicforge.item.GritItem.of(ModItems.GRIT.get(), "minecraft:iron_ingot", 1));
        output.accept(com.jams.relicforge.item.GritItem.of(ModItems.WASHED_GRIT.get(), "minecraft:iron_ingot", 1));
        output.accept(com.jams.relicforge.item.GritItem.of(ModItems.SLURRY.get(), "minecraft:iron_ingot", 1));
        output.accept(com.jams.relicforge.item.GritItem.of(ModItems.DUST.get(), "minecraft:iron_ingot", 1));
        output.accept(com.jams.relicforge.item.GritItem.of(ModItems.PURE_DUST.get(), "minecraft:iron_ingot", 1));
        output.accept(ModItems.RUBBING.get());
        output.accept(ModItems.WRIT_STENCIL.get());
        output.accept(ModItems.WRIT_LEAF.get());
        output.accept(ModItems.BEARING.get());
        // Looking-Glass: a trapped reflection, shown holding a Wither.
        output.accept(com.jams.relicforge.glass.TrappedReflectionItem.of(new com.jams.relicforge.core.glass.GlassCollection.Trophy(
                "item", "minecraft:wither", "entity.minecraft.wither", false, "", true)));
        for (String metal : java.util.List.of("minecraft:gold_ingot", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:netherite_ingot"))
            output.accept(com.jams.relicforge.item.EmblemBlankItem.of(metal));
        for (Rarity rarity : new Rarity[]{Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE}) {
            output.accept(RelicShardItem.create(rarity, Set.of(), 1));
        }
    }
}
