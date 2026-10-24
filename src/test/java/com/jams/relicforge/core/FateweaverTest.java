package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.fate.FateSpec;
import com.jams.relicforge.core.fate.Knot;
import com.jams.relicforge.core.fate.Loom;
import com.jams.relicforge.core.fate.LoomPanel;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FateweaverRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Fateweaver (cornerstone 43): its relics and tiers, the loom's patterns, the panel and its presses. */
class FateweaverTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> motifs, List<String> modifiers) {
        return HexcraftTest.relic(seed, r, delivery, List.of("burst_damage"), motifs, modifiers, List.of("psychic"));
    }

    @Test
    void theWeaveCastsTheRiteAndTiersAddThreadsPatternsAndBosses() {
        for (long seed = 0; seed < 100; seed++) {
            int lastTies = 0;
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, FateweaverRite.DELIVERY, List.of(), List.of()).signature().rite();
                assertEquals(FateweaverRite.ID, rite.kind(), "seed " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                FateSpec s = FateSpec.of(rite);
                assertTrue(s.ties() > lastTies);
                lastTies = s.ties();
                assertTrue(s.share() >= 0.5 && s.share() < 1);
                assertEquals(r != Rarity.RARE, s.fabled());
                assertEquals(r == Rarity.MYTHIC, s.doomSeconds(true) > 0, "only a Mythic loom dooms a boss");
                assertTrue(s.doomSeconds(false) >= 20);
            }
        }
    }

    @Test
    void onlyTheWeavePerformsIt() {
        for (long seed = 0; seed < 500; seed++) {
            assertNotEquals(FateweaverRite.ID, relic(seed, Rarity.MYTHIC, "bolt", List.of(), List.of()).signature().rite().kind());
        }
    }

    @Test
    void longThreadAndSharedFateGrowTheirNumbers() {
        FateSpec plain = FateSpec.of(relic(4, Rarity.FABLED, FateweaverRite.DELIVERY, List.of(), List.of()).signature().rite());
        FateSpec lng = FateSpec.of(relic(4, Rarity.FABLED, FateweaverRite.DELIVERY, List.of(), List.of(FateweaverRite.LONG_THREAD)).signature().rite());
        assertTrue(lng.seconds() > plain.seconds() && lng.reach() > plain.reach() && lng.doom() > plain.doom());
        Rite shared = relic(4, Rarity.FABLED, FateweaverRite.DELIVERY, List.of(FateweaverRite.SHARED_FATE), List.of()).signature().rite();
        assertTrue(shared.flag("shared_fate"));
    }

    @Test
    void theLoomLearnsPatternsAndOnlyAFabledLoomLaysThem() {
        FateSpec rare = new FateSpec(2, 0.5, 20, 16, 5, 20, false, false, 3);
        FateSpec fabled = new FateSpec(4, 0.6, 25, 20, 5, 30, true, false, 4);
        Loom l = Loom.EMPTY.shared(Knot.CHAIN_BLOWS - 1);
        assertFalse(l.knows(Knot.CHAIN));
        l = l.shared(1);
        assertTrue(l.knows(Knot.CHAIN), "the chain is learned by sharing blows");
        l = l.withReadied(Knot.CHAIN);
        assertEquals(Knot.CHAIN, l.laid(fabled));
        assertEquals(Knot.SINGLE, l.laid(rare), "a Rare loom ties singly");
        assertEquals(List.of(Knot.SINGLE), l.offered(rare));
        assertTrue(l.offered(fabled).contains(Knot.CHAIN));
        assertFalse(l.offered(fabled).contains(Knot.WEB));
        assertEquals(l, Loom.fromJson(l.toJson()));
        assertSame(l, l.learn(Knot.SINGLE));
    }

    @Test
    void chainsLinkNearestNextAndWebsTakeTheClosest() {
        List<double[]> pts = List.of(new double[] {0, 0, 0}, new double[] {10, 0, 0}, new double[] {1, 0, 0}, new double[] {2, 0, 0}, new double[] {5, 0, 0});
        assertEquals(List.of(0, 2, 3, 4), Loom.chain(pts, 4));
        assertEquals(List.of(2, 3), Loom.web(pts, 3));
    }

    @Test
    void thePanelReadsAndReadiesOnlyWhatTheLoomOffers() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            FateSpec s = FateSpec.of(relic(9, r, FateweaverRite.DELIVERY, List.of(), List.of()).signature().rite());
            Loom l = Loom.EMPTY.learn(Knot.WEB);
            List<Map<String, Object>> threads = List.of(Txt.of("panel.relicforge.fateweaver.thread_shared", Txt.lit("a"), Txt.lit("b"), 12),
                    Txt.of("panel.relicforge.fateweaver.thread_hazard", Txt.lit("a"), 3), Txt.of("panel.relicforge.fateweaver.thread_anchor", Txt.lit("a"), 3));
            PanelTexts.check(LoomPanel.page(l, s, threads));
            PanelTexts.check(LoomPanel.page(Loom.EMPTY, s, List.of()));
            for (Knot k : Knot.values()) PanelTexts.check(LoomPanel.page(l.learn(k).withReadied(k), s, List.of()));
            Loom web = LoomPanel.apply(l, s, new PanelAction(LoomPanel.PAGE, LoomPanel.READY, "web")).after();
            assertEquals(r != Rarity.RARE, web.readied().equals("web"), r.name());
            Loom noose = LoomPanel.apply(l, s, new PanelAction(LoomPanel.PAGE, LoomPanel.READY, "noose")).after();
            assertEquals("single", noose.readied(), "not learned");
            assertNotNull(LoomPanel.apply(l, s, new PanelAction(LoomPanel.PAGE, LoomPanel.LET_GO + "1", "")).change());
        }
    }

    @Test
    void everyPressHasAnInput() {
        var none = CastBindings.assign(FateweaverRite.actions(false));
        assertEquals(FateweaverRite.TIE, none.idFor(Input.CAST));
        var some = CastBindings.assign(FateweaverRite.actions(true));
        assertEquals(FateweaverRite.TIE, some.idFor(Input.CAST));
        assertEquals(FateweaverRite.CUT, some.idFor(Input.SNEAK_CAST));
    }

    @Test
    void entriesExistAndEveryLineReads() {
        assertTrue(pool.get(AxisType.DELIVERY, FateweaverRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, FateweaverRite.KNOT).isPresent());
        assertTrue(pool.get(AxisType.MOTIF, FateweaverRite.SHARED_FATE).isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, FateweaverRite.LONG_THREAD).isPresent());
        assertTrue(Primitives.EFFECTS.contains("fate_knot"));
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            Rite rite = relic(7, r, FateweaverRite.DELIVERY, List.of(FateweaverRite.SHARED_FATE), List.of(FateweaverRite.LONG_THREAD)).signature().rite();
            for (SignatureText.Line l : new FateweaverRite().explain(rite, "x", 5)) TestLang.check(l.key(), l.args());
        }
    }
}
