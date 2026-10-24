package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.clay.ClayBook;
import com.jams.relicforge.core.clay.ClayDesign;
import com.jams.relicforge.core.clay.ClayPanel;
import com.jams.relicforge.core.clay.ClaySpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ClayArtRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Clay Art (cornerstone 45): its relics and tiers, the sculpting grid, the pouch, the panel and its presses. */
class ClayArtTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        return HexcraftTest.relic(seed, r, ClayArtRite.DELIVERY, List.of("burst_damage"), motifs, modifiers, List.of("earth"));
    }

    /** Presses in exactly {@code d}'s silhouette (and {@code stray} cells besides). */
    private static ClayBook sculpted(ClayBook b, ClayDesign d, int stray) {
        b = b.sculpt(d);
        for (int r = 0; r < ClayDesign.GRID; r++) for (int c = 0; c < ClayDesign.GRID; c++) {
            if (d.cell(r, c)) b = b.press(r, c);
            else if (stray > 0) {
                b = b.press(r, c);
                stray--;
            }
        }
        return b;
    }

    @Test
    void theSculptDeliveryCastsTheRiteAndTiersOpenTheBook() {
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, List.of(), List.of()).signature().rite();
                assertEquals(ClayArtRite.ID, rite.kind(), "seed " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                ClaySpec s = ClaySpec.of(rite);
                assertTrue(s.pouch() >= 16 && s.out() >= 3);
                assertTrue(s.has(ClayDesign.SPARROW) && s.has(ClayDesign.SPIDER) && s.has(ClayDesign.SNAKE));
                assertEquals(r != Rarity.RARE, s.has(ClayDesign.OWL) && s.has(ClayDesign.CENTIPEDE), r + " fabled designs");
                assertEquals(r == Rarity.MYTHIC, s.has(ClayDesign.PORTRAIT), r + " portrait");
            }
            assertNotEquals(ClayArtRite.ID, HexcraftTest.relic(seed, Rarity.MYTHIC, "bolt", List.of("burst_damage"), List.of(), List.of(),
                    List.of("earth")).signature().rite().kind(), "only the sculpt delivery performs it");
        }
    }

    @Test
    void fineClayIsCheaperAndHarder() {
        ClaySpec plain = ClaySpec.of(relic(2, Rarity.FABLED, List.of(), List.of()).signature().rite());
        ClaySpec fine = ClaySpec.of(relic(2, Rarity.FABLED, List.of(), List.of(ClayArtRite.FINE_CLAY)).signature().rite());
        assertTrue(fine.power() > plain.power());
        assertEquals(plain.cost(ClayDesign.OWL) - 1, fine.cost(ClayDesign.OWL));
        assertTrue(fine.quality(0.8) > plain.quality(0.8));
        assertTrue(ClaySpec.qualityMult(1) > ClaySpec.qualityMult(0.5));
    }

    @Test
    void theGridMatchesTheSilhouetteAndFiringKeepsTheBest() {
        ClaySpec s = new ClaySpec(16, 1, 3, 0, false, ClaySpec.DAY);
        for (ClayDesign d : ClayDesign.values()) assertEquals(1.0, d.match(d.mask()), 1e-9, d.name());
        ClayBook rough = sculpted(ClayBook.EMPTY, ClayDesign.SPIDER, 6);
        double q = rough.firing(s);
        assertTrue(q > 0.4 && q < 1, "rough " + q);
        ClayBook b = rough.fire(s);
        assertEquals(q, b.quality(ClayDesign.SPIDER), 1e-9);
        assertEquals(ClayDesign.SPIDER, b.readiedDesign());
        assertEquals("", b.sculpting(), "the grid clears when fired");
        b = sculpted(b, ClayDesign.SPIDER, 0).fire(s);
        assertEquals(1.0, b.quality(ClayDesign.SPIDER), 1e-9);
        b = sculpted(b, ClayDesign.SPIDER, 12).fire(s);
        assertEquals(1.0, b.quality(ClayDesign.SPIDER), 1e-9, "a worse firing keeps the better");
        ClayBook pressed = ClayBook.EMPTY.sculpt(ClayDesign.SNAKE).press(2, 2);
        assertTrue(pressed.cell(2, 2));
        assertFalse(pressed.press(2, 2).cell(2, 2), "pressing again smooths it out");
        assertEquals(b, ClayBook.fromJson(b.toJson()));
    }

    @Test
    void clayIsSpentAndThePortraitRestsADay() {
        ClaySpec s = new ClaySpec(32, 1, 5, 2, false, ClaySpec.DAY);
        ClayBook b = sculpted(ClayBook.EMPTY, ClayDesign.PORTRAIT, 0).fire(s).withClay(100, s);
        assertEquals(32, b.clay(), "no more than the pouch holds");
        assertTrue(b.ready(ClayDesign.PORTRAIT, s, 0));
        b = b.spend(ClayDesign.PORTRAIT, s, 1000);
        assertEquals(16, b.clay());
        assertFalse(b.ready(ClayDesign.PORTRAIT, s, 2000), "resting");
        assertTrue(b.ready(ClayDesign.PORTRAIT, s, 1000 + ClaySpec.DAY));
        assertFalse(b.ready(ClayDesign.OWL, s, 0), "not sculpted");
        b = b.mixedWith("fire");
        assertEquals("fire", b.element());
        for (int i = 0; i < ClayBook.MIX_CHARGES; i++) b = b.withClay(32, s).spend(ClayDesign.PORTRAIT, s, 0);
        assertEquals("", b.element(), "a mix lasts so many figures");
        ClayBook fitted = b.withReadied(ClayDesign.PORTRAIT).fitted(new ClaySpec(16, 1, 3, 0, false, ClaySpec.DAY));
        assertEquals(ClayDesign.SPARROW, fitted.readiedDesign(), "a Rare book can't ready the portrait");
    }

    @Test
    void thePanelReadsAndPassesPackWorkToTheRuntime() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            ClaySpec s = ClaySpec.of(relic(5, r, List.of(), List.of()).signature().rite());
            ClayBook b = sculpted(ClayBook.EMPTY, ClayDesign.SPARROW, 3).fire(s).withClay(10, s).mixedWith("fire").sculpt(ClayDesign.SNAKE).press(0, 0);
            PanelTexts.check(ClayPanel.page(b, s, 0, Txt.of("relicforge.element.fire")));
            PanelTexts.check(ClayPanel.page(ClayBook.EMPTY, s, 0, null));
            assertEquals(ClayPanel.KNEAD, ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.KNEAD, "")).change().what());
            ClayBook after = ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.CELL + "1", "1,3")).after();
            assertTrue(after.cell(1, 3));
            ClayBook owl = ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.SCULPT + "owl", "")).after();
            assertEquals(r != Rarity.RARE, owl.sculpting().equals("owl"), r.name());
        }
    }

    @Test
    void everyPressHasAnInput() {
        assertEquals(ClayArtRite.RELEASE, CastBindings.assign(ClayArtRite.actions(false, false)).idFor(Input.CAST));
        assertEquals(ClayArtRite.DIG, CastBindings.assign(ClayArtRite.actions(false, true)).idFor(Input.SNEAK_CAST));
        assertEquals(ClayArtRite.DETONATE, CastBindings.assign(ClayArtRite.actions(true, true)).idFor(Input.SNEAK_CAST));
    }

    @Test
    void entriesExistAndEveryLineReads() {
        assertTrue(pool.get(AxisType.DELIVERY, ClayArtRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, ClayArtRite.CLAY_SEED).isPresent());
        assertTrue(pool.get(AxisType.MOTIF, ClayArtRite.CHAIN_BLAST).isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, ClayArtRite.FINE_CLAY).isPresent());
        assertTrue(Primitives.EFFECTS.contains("clay_seed"));
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            Rite rite = relic(7, r, List.of(ClayArtRite.CHAIN_BLAST), List.of(ClayArtRite.FINE_CLAY)).signature().rite();
            for (SignatureText.Line l : new ClayArtRite().explain(rite, "x", 5)) TestLang.check(l.key(), l.args());
        }
    }
}
