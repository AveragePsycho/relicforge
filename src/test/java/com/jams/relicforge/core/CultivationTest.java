package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.cultivate.CultivatePath;
import com.jams.relicforge.core.cultivate.CultivateSpec;
import com.jams.relicforge.core.cultivate.Cultivation;
import com.jams.relicforge.core.cultivate.CultivationPanel;
import com.jams.relicforge.core.cultivate.Technique;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.CultivationRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.PanelAction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Cultivation (cornerstone 49): its relics and realm caps, qi and breakthroughs, paths, gains, techniques and the panel. */
class CultivationTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        return HexcraftTest.relic(seed, r, CultivationRite.DELIVERY, List.of("burst_damage"), motifs, modifiers, List.of("force"));
    }

    private static Cultivation at(int realm, String path) {
        return new Cultivation(0, realm, path, Technique.QI_PALM.id(), false);
    }

    @Test
    void theCultivateDeliveryCastsTheRiteAndTiersCapTheRealms() {
        for (long seed = 0; seed < 100; seed++) {
            int i = 0;
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, List.of(), List.of()).signature().rite();
                assertEquals(CultivationRite.ID, rite.kind(), "seed " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                CultivateSpec s = CultivateSpec.of(rite);
                assertEquals(new int[] {3, 6, 9}[i++], s.cap());
                assertEquals(r == Rarity.MYTHIC, s.mythic());
            }
            assertNotEquals(CultivationRite.ID, HexcraftTest.relic(seed, Rarity.MYTHIC, "bolt", List.of("burst_damage"), List.of(), List.of(),
                    List.of("force")).signature().rite().kind(), "only the cultivate delivery performs it");
        }
    }

    @Test
    void qiFillsToTheNextRealmAndATribulationRaisesItOrCostsHalf() {
        CultivateSpec rare = new CultivateSpec(3, 1, 1, false, 0);
        Cultivation c = Cultivation.EMPTY.gain(1000, rare);
        assertEquals(Cultivation.need(0), c.qi(), 1e-9, "qi holds at the next realm's need");
        assertTrue(c.ready(rare));
        assertEquals(3, c.strikes(rare));
        assertEquals(Cultivation.need(0) / 2.0, c.failed().qi(), 1e-9);
        c = c.brokeThrough(rare);
        assertEquals(1, c.realm());
        assertEquals(0, c.qi(), 1e-9);
        assertTrue(Cultivation.need(1) > Cultivation.need(0));
        for (int i = 0; i < 2; i++) c = c.gain(1e6, rare).brokeThrough(rare);
        assertEquals(3, c.realm());
        assertFalse(c.gain(1e6, rare).ready(rare), "a Rare relic peaks at the third realm");
        assertEquals(3, c.fitted(rare).realm());
        assertEquals(1, new Cultivation(0, 5, "", "", false).fitted(new CultivateSpec(1, 1, 1, false, 0)).realm(), "fitted to its cap");
    }

    @Test
    void aMythicRelicAscendsAfterTheNinthRealm() {
        CultivateSpec mythic = new CultivateSpec(9, 1, 1, false, 2);
        Cultivation c = at(9, "sword").gain(1e7, mythic);
        assertTrue(c.ascending(mythic) && c.ready(mythic));
        assertEquals(CultivateSpec.ASCENSION_STRIKES, c.strikes(mythic));
        c = c.brokeThrough(mythic);
        assertTrue(c.ascended());
        assertFalse(c.gain(100, mythic).ready(mythic));
        assertFalse(c.fitted(new CultivateSpec(6, 1, 1, false, 1)).ascended(), "a lesser relic can't hold an ascension");
        assertTrue(mythic.strikeShare(true) < mythic.strikeShare(false));
        assertTrue(new CultivateSpec(9, 1, 1, true, 2).strikeShare(false) < mythic.strikeShare(false), "steady heart");
    }

    @Test
    void pathsShapeTheGainsAndTheTechniques() {
        CultivateSpec s = new CultivateSpec(9, 1, 1, false, 2);
        Cultivation.Gains body = at(5, "body").gains(s), sword = at(5, "sword").gains(s), spirit = at(5, "spirit").gains(s);
        assertTrue(body.health() > sword.health() && body.armor() > 0 && sword.armor() == 0);
        assertTrue(sword.damage() > body.damage() && sword.swing() > 0);
        assertTrue(spirit.speed() > body.speed() && spirit.technique() > sword.technique());
        assertEquals(Cultivation.Gains.NONE, Cultivation.EMPTY.gains(s));
        assertTrue(at(5, "body").techniques().contains(Technique.MOUNTAIN_STOMP));
        assertFalse(at(5, "body").techniques().contains(Technique.SWORD_RAIN));
        assertFalse(at(4, "body").techniques().contains(Technique.MOUNTAIN_STOMP));
        assertTrue(at(0, "").techniques().isEmpty());
        Cultivation c = new Cultivation(50, 2, "", Technique.QI_PALM.id(), false).withPath(CultivatePath.SWORD);
        assertEquals(50, c.qi(), 1e-9, "the first path is free");
        c = c.withReadied(Technique.SWORD_QI).withPath(CultivatePath.BODY);
        assertEquals(0, c.qi(), 1e-9, "another path costs the qi");
        assertEquals(Technique.QI_PALM, c.readiedTechnique(), "a sword technique can't stay readied on the body");
        assertEquals(c, Cultivation.fromJson(c.toJson()));
    }

    @Test
    void thePanelReadsAndOnlyReadiesKnownTechniques() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            CultivateSpec s = CultivateSpec.of(relic(5, r, List.of(), List.of()).signature().rite());
            for (String path : List.of("", "body", "sword", "spirit")) {
                for (int realm = 0; realm <= s.cap(); realm++) {
                    Cultivation c = at(realm, path);
                    PanelTexts.check(CultivationPanel.page(c, s, false));
                    PanelTexts.check(CultivationPanel.page(c.gain(1e7, s), s, true));
                    PanelTexts.check(CultivationPanel.page(c.gain(1e7, s), s, false));
                }
            }
            PanelTexts.check(CultivationPanel.page(new Cultivation(0, s.cap(), "spirit", "", s.mythic()), s, false));
            Cultivation c = at(1, "");
            assertEquals(c, CultivationPanel.apply(c, s, new PanelAction(CultivationPanel.PAGE, CultivationPanel.TECH + "heavenly_palm", "")));
            assertEquals("body", CultivationPanel.apply(c, s, new PanelAction(CultivationPanel.PAGE, CultivationPanel.PATH + "body", "")).path());
        }
    }

    @Test
    void everyPressHasAnInput() {
        assertEquals(CultivationRite.TECHNIQUE, CastBindings.assign(CultivationRite.actions(false)).idFor(Input.CAST));
        var ready = CastBindings.assign(CultivationRite.actions(true));
        assertEquals(CultivationRite.TECHNIQUE, ready.idFor(Input.CAST));
        assertEquals(CultivationRite.BREAK, ready.idFor(Input.SNEAK_CAST));
    }

    @Test
    void entriesExistAndEveryLineReads() {
        assertTrue(pool.get(AxisType.DELIVERY, CultivationRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, CultivationRite.QI_STRIKE).isPresent());
        assertTrue(pool.get(AxisType.MOTIF, CultivationRite.FOUNDATION).isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, CultivationRite.STEADY_HEART).isPresent());
        assertTrue(Primitives.EFFECTS.contains("qi_strike"));
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            Rite rite = relic(7, r, List.of(CultivationRite.FOUNDATION), List.of(CultivationRite.STEADY_HEART)).signature().rite();
            assertTrue(CultivateSpec.of(rite).steady());
            for (SignatureText.Line l : new CultivationRite().explain(rite, "x", 5)) TestLang.check(l.key(), l.args());
        }
    }
}
