package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.dream.DreamJournal;
import com.jams.relicforge.core.dream.DreamPanel;
import com.jams.relicforge.core.dream.DreamSpec;
import com.jams.relicforge.core.dream.DreamTheme;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DreamwalkerRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 25, the Dreamwalker: what binds it, what each rank rolls, its themes, its trophies, its presses and its page. */
class DreamwalkerTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("psychic"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("psychic"), Signature.Side.BLESSING, DreamwalkerRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new DreamwalkerRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void theDreamwalkDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(DreamwalkerRite.ID), Rites.castKinds(DreamwalkerRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, DreamwalkerRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, DreamwalkerRite.DROWSE);
        pool.require(AxisType.MOTIF, DreamwalkerRite.NIGHTMARE);
        assertTrue(pool.require(AxisType.MODIFIER, DreamwalkerRite.LUCID).requiresAny().contains("dreamwalker"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, DreamwalkerRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(DreamwalkerRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(DreamwalkerRite.ID, relic(seed, r, "bolt", List.of(DreamwalkerRite.DROWSE)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksOpenBossesThenParties() {
        DreamSpec rare = DreamSpec.of(compose(Rarity.RARE, false, Set.of()));
        DreamSpec fabled = DreamSpec.of(compose(Rarity.FABLED, false, Set.of()));
        DreamSpec mythic = DreamSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertFalse(rare.bosses() || rare.shared());
        assertTrue(fabled.bosses() && !fabled.shared());
        assertTrue(mythic.bosses() && mythic.shared());
        assertTrue(rare.reward() < fabled.reward() && fabled.reward() < mythic.reward());
        DreamSpec alone = DreamSpec.of(compose(Rarity.RARE, true, Set.of()));
        assertEquals(rare.dreamSeconds() + 15, alone.dreamSeconds());
        assertTrue(alone.reward() > rare.reward());
        DreamSpec lucid = DreamSpec.of(compose(Rarity.RARE, false, Set.of(DreamwalkerRite.LUCID)));
        assertTrue(lucid.lucid() && lucid.fearHealth() < 1 && lucid.dreamSeconds() > rare.dreamSeconds());
        assertEquals(rare.fears(), rare.fearsFor(1));
        assertTrue(rare.fearsFor(3) > rare.fearsFor(1));
        assertEquals(rare.fearHealth() * 0.7, rare.fearHealthKnowing(9), 1e-9);
        assertEquals(rare.reward() * 1.25, rare.rewardWith(500), 1e-9);
    }

    @Test
    void aDreamIsBuiltFromWhatTheDreamerIs() {
        assertEquals(DreamTheme.GRAVEYARD, DreamTheme.of(Set.of(DreamTheme.UNDEAD)));
        assertEquals(DreamTheme.WORKSHOP, DreamTheme.of(Set.of(DreamTheme.FACSIMILE, DreamTheme.UNDEAD)));
        assertEquals(DreamTheme.MEADOW, DreamTheme.of(Set.of(DreamTheme.ANIMAL)));
        assertEquals(DreamTheme.VILLAGE, DreamTheme.of(Set.of(DreamTheme.VILLAGER)));
        assertEquals(DreamTheme.NOWHERE, DreamTheme.of(Set.of()));
        assertEquals("minecraft:ravager", DreamTheme.memory(Set.of(), 2));
        assertEquals("minecraft:wither_skeleton", DreamTheme.memory(Set.of(DreamTheme.UNDEAD), 0.6));
        for (DreamTheme t : DreamTheme.ALL) {
            assertFalse(t.floor().isEmpty() || t.scatter().isEmpty() || t.tangle().isEmpty() || t.fears().isEmpty(), t.id());
            TestLang.assertHas("panel.relicforge.dreamwalker.theme." + t.id());
        }
        assertTrue(DreamTheme.floor(0, DreamTheme.RADIUS) && !DreamTheme.floor(DreamTheme.RADIUS, DreamTheme.RADIUS));
    }

    @Test
    void trophiesOpenLoyaltyAndSave() {
        DreamJournal j = DreamJournal.NEW.withTake(DreamJournal.LOYALTY);
        assertEquals(DreamJournal.MEMORY, j.takeFor("minecraft:wolf", false), "no trophy of its kind yet");
        j = j.won("minecraft:wolf", false);
        assertEquals(DreamJournal.LOYALTY, j.takeFor("minecraft:wolf", false));
        assertEquals(DreamJournal.MEMORY, j.won("relicforge:hegemon", true).takeFor("relicforge:hegemon", true), "no boss's loyalty");
        j = j.won("minecraft:wolf", false).won("relicforge:hegemon", true);
        assertEquals(2, j.of("minecraft:wolf"));
        assertEquals("relicforge:hegemon", j.shelf().get(1).getKey());
        assertEquals(j, DreamJournal.fromJson(j.toJson()));
        assertEquals(DreamJournal.NEW, DreamJournal.fromJson("{"));
        assertEquals(j, j.withTake("nonsense"));
        DreamJournal many = DreamJournal.NEW;
        for (int i = 0; i < DreamJournal.MAX_KINDS + 5; i++) many = many.won("k:" + i, i == 0);
        assertEquals(DreamJournal.MAX_KINDS, many.kinds());
        assertTrue(many.bosses().contains("k:0"), "a boss's trophy is kept");
    }

    @Test
    void everyPressIsReachable() {
        for (boolean dreaming : List.of(false, true)) {
            for (boolean secondary : List.of(false, true)) {
                var acts = new ArrayList<>(DreamwalkerRite.actions(dreaming));
                if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
                var b = CastBindings.assign(acts);
                assertEquals(dreaming ? DreamwalkerRite.SHOVE : DreamwalkerRite.DREAM, b.idFor(CastBindings.Input.CAST));
                assertEquals(dreaming ? DreamwalkerRite.WAKE : DreamwalkerRite.VISIT, b.idFor(CastBindings.Input.SNEAK_CAST));
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(DreamwalkerRite.LUCID));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new DreamwalkerRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                DreamSpec s = DreamSpec.of(rite);
                DreamJournal full = DreamJournal.NEW;
                for (int i = 0; i < 20; i++) full = full.won("minecraft:k" + i, i % 5 == 0);
                for (DreamJournal j : List.of(DreamJournal.NEW, full)) {
                    for (String take : DreamJournal.TAKES) {
                        for (DreamPanel.Dreaming d : List.of(new DreamPanel.Dreaming("graveyard", Txt.of("entity.minecraft.zombie"), 1, 2, 3, 20))) {
                            for (DreamPanel.Dreaming in : java.util.Arrays.asList(null, d)) {
                                Page page = DreamPanel.page(s, j.withTake(take), in);
                                Set<String> ids = new HashSet<>();
                                PanelTexts.walk(page.body(), ids);
                                assertTrue(ids.contains(DreamPanel.TAKE));
                                assertEquals(in != null, ids.contains(DreamPanel.WAKE));
                            }
                        }
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.dreamwalker", "entity.relicforge.dream_fear", "entity.relicforge.dream_memory");
    }
}
