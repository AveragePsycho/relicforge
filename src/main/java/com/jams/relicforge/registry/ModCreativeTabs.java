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

import java.util.Set;

public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RelicForge.MODID);

    /** A few sample relics of each rarity from fixed seeds, handy while developing. */
    public static final RegistryObject<CreativeModeTab> RELICS = TABS.register("relics", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge"))
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> RelicNbt.toStack(RelicContent.generator().generate(Rarity.FABLED, 1L, Set.of())))
            .displayItems((parameters, output) -> {
                output.accept(ModItems.RELIC_FORGE.get());
                output.accept(ModItems.BELLOWS_FURNACE.get());
                output.accept(ModItems.FORGE_ANVIL.get());
                output.accept(ModItems.RESONANCE_ALTAR.get());
                output.accept(ModItems.INSCRIPTION_TABLE.get());
                output.accept(ModItems.QUENCH_TROUGH.get());
                output.accept(ModItems.ATHANOR.get());
                output.accept(ModItems.MORTAR.get());
                output.accept(ModItems.CRUCIBLE.get());
                output.accept(ModItems.LEDGER_BOARD.get());
                output.accept(ModItems.BREACH_GATE.get());
                output.accept(ModItems.BREACH_KEY.get());
                output.accept(ModItems.LATTICE_INGOT.get());
                output.accept(ModItems.WARD_LANTERN.get());
                output.accept(ModItems.RECALL_FLARE.get());
                output.accept(com.jams.relicforge.blight.annex.KeyImprintItem.of(com.jams.relicforge.blight.annex.KeyImprintItem.ADD));
                output.accept(com.jams.relicforge.blight.annex.KeyImprintItem.of(com.jams.relicforge.blight.annex.KeyImprintItem.REROLL));
                output.accept(ModItems.ALEMBIC.get());
                output.accept(ModItems.SEALING_BENCH.get());
                output.accept(ModItems.FORGE_TONGS.get());
                output.accept(ModItems.FORGE_FLUX.get());
                output.accept(ModItems.SMITHS_GUIDE.get());
                output.accept(ModItems.FACSIMILE_SPAWN_EGG.get());
                output.accept(ModItems.SUNKEN_FACSIMILE_SPAWN_EGG.get());
                output.accept(ModItems.WINGED_FACSIMILE_SPAWN_EGG.get());
                output.accept(ModItems.MIMIC_FACSIMILE_SPAWN_EGG.get());
                output.accept(ModItems.MUTANT_FACSIMILE_SPAWN_EGG.get());
                output.accept(ModItems.DEPARTMENT_HEAD_SPAWN_EGG.get());
                output.accept(ModItems.BLIGHT_CHITIN.get());
                output.accept(ModItems.BLIGHT_COMB.get());
                output.accept(ModItems.BLIGHT_RESIN.get());
                output.accept(ModItems.FACSIMILE_REMAINS.get());
                output.accept(ModItems.MUTANT_EFFIGY.get());
                // Backrooms bosses (rf279-rf291; rf292 step 5): the name badge, then each level's Requisition and material, in the levels' order.
                output.accept(ModItems.NAME_BADGE.get());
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
                output.accept(ModItems.ASSIMILATION_TONIC.get());
                for (com.jams.relicforge.core.alchemy.Brew b : com.jams.relicforge.core.alchemy.SampleBrews.all()) {
                    output.accept(com.jams.relicforge.item.FlaskItem.of(b, 0));
                }
                for (Rarity rarity : new Rarity[]{Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE}) {
                    output.accept(RelicShardItem.create(rarity, Set.of(), 1));
                }
                for (Rarity rarity : Rarity.values()) {
                    for (int i = 0; i < 4; i++) {
                        long seed = Seeds.combine(rarity.ordinal(), i);
                        output.accept(RelicNbt.toStack(RelicContent.generator().generate(rarity, seed, Set.of())));
                    }
                }
            })
            .build());

    /**
     * The test suite: one hand-built relic per delivery, payoff, motif and key modifier, each with
     * a "Test:" note saying what to do and what should happen. Shift on any relic explains it.
     */
    public static final RegistryObject<CreativeModeTab> DEMO = TABS.register("demo", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.demo"))
            .withTabsBefore(RELICS.getId())
            .icon(() -> RelicNbt.toStack(com.jams.relicforge.core.explain.DemoRelics.all(RelicContent.pool()).get(0).genome()))
            .displayItems((parameters, output) -> {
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
            })
            .build());

    /**
     * Artifacts (depth pass, step 3), for testing: every kind at every rank from fixed seeds, then a
     * chestplate or ring in each material, then the parts they're made of.
     */
    public static final RegistryObject<CreativeModeTab> ARTIFACTS = TABS.register("artifacts", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.relicforge.artifacts"))
            .withTabsBefore(DEMO.getId())
            .icon(() -> new net.minecraft.world.item.ItemStack(ModItems.artifact(com.jams.relicforge.core.artifact.ArtifactKind.BLADE)))
            .displayItems((parameters, output) -> {
                var gen = RelicContent.artifactGenerator();
                for (var part : java.util.List.of(ModItems.FACSIMILE_PLATE, ModItems.FACSIMILE_SINEW, ModItems.FACSIMILE_TOOTH,
                        ModItems.FACSIMILE_EYE, ModItems.FACSIMILE_MEMBRANE, ModItems.FACSIMILE_GILL, ModItems.FACSIMILE_FIN,
                        ModItems.FACSIMILE_RIB, ModItems.FACSIMILE_BILE, ModItems.FACSIMILE_CORD, ModItems.FACSIMILE_FANG, ModItems.FACSIMILE_SCALE,
                        ModItems.FACSIMILE_FLUKE, ModItems.FACSIMILE_LURE, ModItems.FACSIMILE_BARBEL, ModItems.MEGALODON_JAW, ModItems.MUTANT_CARAPACE, ModItems.MUTANT_HEART, ModItems.BLIGHT_ICHOR)) {
                    output.accept(part.get());
                }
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
}
