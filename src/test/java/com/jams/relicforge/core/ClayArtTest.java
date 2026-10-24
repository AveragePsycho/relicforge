package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.clay.ClayBook;
import com.jams.relicforge.core.clay.ClayDesign;
import com.jams.relicforge.core.clay.ClayPanel;
import com.jams.relicforge.core.clay.ClaySculpt;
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

/** Clay Art (cornerstone 45): its relics and tiers, the sculpting board, the pouch, the panel and its presses. */
class ClayArtTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        return HexcraftTest.relic(seed, r, ClayArtRite.DELIVERY, List.of("burst_damage"), motifs, modifiers, List.of("earth"));
    }

    private static final ClaySpec RARE = new ClaySpec(16, 1, 3, 0, false, ClaySpec.DAY);

    /** {@code d} on the board shaped exactly, its lines scored (and {@code stray} cells of clay besides, unscored). */
    private static ClayBook sculpted(ClayBook b, ClayDesign d, int stray) {
        long clay = d.mask();
        for (int i = 0; i < ClayDesign.GRID * ClayDesign.GRID && stray > 0; i++) {
            if ((clay & (1L << i)) == 0) {
                clay |= 1L << i;
                stray--;
            }
        }
        return b.withSculpt(new ClaySculpt(d.id(), clay, d.details(), -1, 10, false, false));
    }

    /**
     * Works {@code d}'s lump into its shape with touches: a stray cell that can leave without anything crumbling, set on a
     * cell the shape wants that borders the clay; then its lines scored. The touches it took.
     */
    private static ClaySculpt shape(ClaySculpt s, ClayDesign d) {
        long want = d.mask();
        int g = ClayDesign.GRID * ClayDesign.GRID;
        while ((s.clay() & ~want) != 0) {
            boolean moved = false;
            for (int from = 0; from < g && !moved; from++) {
                if ((s.clay() & ~want & (1L << from)) == 0) continue;
                long without = s.clay() & ~(1L << from);
                for (int to = 0; to < g && !moved; to++) {
                    if ((want & ~s.clay() & (1L << to)) == 0) continue;
                    if (ClaySculpt.body(without | (1L << to)) != (without | (1L << to))) continue;
                    ClaySculpt picked = s.touch(from / ClayDesign.GRID, from % ClayDesign.GRID).after();
                    ClaySculpt.Step step = picked.touch(to / ClayDesign.GRID, to % ClayDesign.GRID);
                    if (step.touch() == ClaySculpt.Touch.MOVE) {
                        s = step.after();
                        moved = true;
                    }
                }
            }
            assertTrue(moved, d + " got stuck at " + Long.toBinaryString(s.clay()));
        }
        s = s.withScoring(true);
        for (int i = 0; i < g; i++) if ((d.details() & (1L << i)) != 0) s = s.touch(i / ClayDesign.GRID, i % ClayDesign.GRID).after();
        return s;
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
    void theBoardMatchesTheSilhouetteAndFiringKeepsTheBest() {
        ClaySpec s = RARE;
        for (ClayDesign d : ClayDesign.values()) {
            assertEquals(1.0, d.match(d.mask()), 1e-9, d.name());
            assertEquals(d.mask(), ClaySculpt.body(d.mask()), d + " holds together");
            assertEquals(d.cells(), Long.bitCount(d.lump()), d + "'s lump is all its clay");
            assertTrue(d.details() != 0 && (d.details() & ~d.mask()) == 0, d + " has lines, all on clay");
        }
        ClayBook rough = sculpted(ClayBook.EMPTY, ClayDesign.SPIDER, 6);
        double q = rough.firing(s);
        assertTrue(q > 0.4 && q < 1, "rough " + q);
        ClayBook b = rough.fire(s);
        assertEquals(q, b.quality(ClayDesign.SPIDER), 1e-9);
        assertEquals(ClayDesign.SPIDER, b.readiedDesign());
        assertEquals("", b.sculpting(), "the board clears when fired");
        b = sculpted(b, ClayDesign.SPIDER, 0).fire(s);
        assertEquals(1.0, b.quality(ClayDesign.SPIDER), 1e-9);
        b = sculpted(b, ClayDesign.SPIDER, 12).fire(s);
        assertEquals(1.0, b.quality(ClayDesign.SPIDER), 1e-9, "a worse firing keeps the better");
        ClaySculpt plain = new ClaySculpt("spider", ClayDesign.SPIDER.mask(), 0, -1, 5, false, false);
        assertTrue(plain.match() < 0.85 && plain.match() >= 0.8, "unlined work can't be masterful: " + plain.match());
        assertEquals(b, ClayBook.fromJson(b.toJson()));
        ClayBook onBoard = sculpted(b, ClayDesign.SNAKE, 2).withSculpt(sculpted(b, ClayDesign.SNAKE, 2).sculpt().withMirror(true));
        assertEquals(onBoard, ClayBook.fromJson(onBoard.toJson()), "the board saves");
    }

    @Test
    void everyLumpCanBeShapedBeforeItDries() {
        for (boolean fine : new boolean[] {false, true}) {
            ClaySpec s = new ClaySpec(64, 1, 5, 2, fine, ClaySpec.DAY);
            for (ClayDesign d : ClayDesign.values()) {
                ClaySculpt start = ClaySculpt.start(d, s.wet(d));
                assertTrue(d.misplaced() > 0, d + " starts as a lump, not its shape");
                ClaySculpt done = shape(start, d);
                assertEquals(1.0, done.match(), 1e-9, d.name());
                assertTrue(done.wet() >= ClaySpec.SPARE, d + " has room to spare: " + done.wet());
            }
        }
    }

    @Test
    void touchesMoveClayAndLooseBitsCrumble() {
        ClaySculpt s = ClaySculpt.start(ClayDesign.SPARROW, 20);
        int touches = s.wet();
        // Nothing in hand: a touch on bare board does nothing; one on clay picks it up.
        assertEquals(ClaySculpt.Touch.NONE, s.touch(0, 0).touch());
        ClaySculpt.Step pick = s.touch(3, 3);
        assertEquals(ClaySculpt.Touch.PICK, pick.touch());
        assertTrue(pick.after().heldAt(3, 3));
        assertEquals(touches, pick.after().wet(), "picking up is free");
        assertEquals(ClaySculpt.Touch.DROP, pick.after().touch(3, 3).touch());
        // It can only go down against the rest.
        assertEquals(ClaySculpt.Touch.NONE, s.touch(3, 5).after().touch(6, 6).touch());
        // A cell on the lump's edge moved round it: a touch spent, nothing lost.
        int edge = -1, spot = -1;
        for (int i = 0; i < 49 && spot < 0; i++) {
            if (!s.cell(i / 7, i % 7)) continue;
            for (int j = 0; j < 49; j++) {
                if (s.cell(j / 7, j % 7)) continue;
                ClaySculpt.Step st = s.touch(i / 7, i % 7).after().touch(j / 7, j % 7);
                if (st.touch() == ClaySculpt.Touch.MOVE) {
                    edge = i;
                    spot = j;
                    assertEquals(touches - 1, st.after().wet());
                    assertEquals(Long.bitCount(s.clay()), Long.bitCount(st.after().clay()));
                    break;
                }
            }
        }
        assertTrue(spot >= 0);
        // A thin bridge pulled out: what it held crumbles.
        long bridge = (1L << 0) | (1L << 1) | (1L << 2) | (1L << 3) | (1L << 10);
        ClaySculpt line = new ClaySculpt("sparrow", bridge, 1L << 0, -1, 5, false, false);
        ClaySculpt.Step cut = line.touch(0, 1).after().touch(1, 4);
        assertEquals(ClaySculpt.Touch.CRUMBLE, cut.touch());
        assertFalse(cut.after().cell(0, 0), "the cut-off end crumbled");
        assertEquals(0, cut.after().scored(), "and its line with it");
        assertEquals(ClayDesign.SPARROW.cells() - 4, cut.after().lost());
    }

    @Test
    void bothHandsMirrorATouchAndScoringCutsLines() {
        long two = (1L << 3) | (1L << 9) | (1L << 11) | (1L << 10);
        ClaySculpt s = new ClaySculpt("owl", two, 0, -1, 5, false, true);
        ClaySculpt.Step st = s.touch(1, 2).after().touch(2, 2);
        assertEquals(ClaySculpt.Touch.MOVE, st.touch());
        assertTrue(st.after().cell(2, 2) && st.after().cell(2, 4), "the other hand did the same on the far side");
        assertFalse(st.after().cell(1, 2) || st.after().cell(1, 4));
        assertEquals(4, st.after().wet(), "for one touch");
        ClaySculpt scoring = st.after().withScoring(true);
        ClaySculpt cut = scoring.touch(2, 2).after();
        assertTrue(cut.scoredAt(2, 2) && cut.scoredAt(2, 4), "both lines at once");
        assertFalse(cut.touch(2, 2).after().scoredAt(2, 2), "a second score smooths it out");
        assertEquals(ClaySculpt.Touch.NONE, scoring.touch(0, 0).touch(), "nothing to score on bare board");
    }

    @Test
    void theBoardTakesClayDriesAndFires() {
        ClayBook b = ClayBook.EMPTY.withClay(3, RARE);
        assertFalse(ClayBook.EMPTY.withClay(1, RARE).canSculpt(ClayDesign.SPARROW, RARE), "not enough clay for the lump");
        b = b.sculpt(ClayDesign.SPARROW, RARE);
        assertEquals("sparrow", b.sculpting());
        assertEquals(3 - RARE.cost(ClayDesign.SPARROW), b.clay(), "the lump comes out of the pouch");
        assertEquals(3, b.putDown(RARE).clay(), "and goes back if it's put down");
        assertEquals("", ClayBook.EMPTY.sculpt(ClayDesign.SPARROW, RARE).sculpting(), "no lump without the clay");
        // Dampening buys touches for clay, up to what it started with.
        int full = RARE.wet(ClayDesign.SPARROW);
        assertFalse(b.canDampen(RARE), "already as damp as it gets");
        ClayBook worked = b.withSculpt(b.sculpt().dampened(0, full)).withSculpt(new ClaySculpt("sparrow", b.sculpt().clay(), 0, -1, 1, false, false));
        ClayBook damp = worked.dampen(RARE);
        assertEquals(1 + ClayBook.DAMPEN, damp.sculpt().wet());
        assertEquals(worked.clay() - ClayBook.DAMPEN_CLAY, damp.clay());
        // The last touch dries it and it fires as it stands.
        ClaySculpt last = worked.sculpt();
        int from = Long.numberOfTrailingZeros(last.clay());
        ClayBook.Worked k = worked.touch(from / 7, from % 7, RARE);
        assertFalse(k.fired(), "a pick-up doesn't dry it");
        int to = -1;
        for (int j = 0; j < 49 && to < 0; j++) {
            if (k.after().sculpt().cell(j / 7, j % 7)) continue;
            if (k.after().sculpt().touch(j / 7, j % 7).touch() != ClaySculpt.Touch.NONE) to = j;
        }
        ClayBook.Worked dried = k.after().touch(to / 7, to % 7, RARE);
        assertTrue(dried.fired());
        assertEquals("", dried.after().sculpting());
        assertTrue(dried.after().sculpted(ClayDesign.SPARROW));
        // Squashing puts it back in the lump for its touches.
        ClaySculpt moved = shape(ClaySculpt.start(ClayDesign.SNAKE, 30), ClayDesign.SNAKE);
        ClaySculpt squashed = moved.squashed();
        assertEquals(ClayDesign.SNAKE.lump(), squashed.clay());
        assertEquals(moved.wet() - ClaySculpt.SQUASH, squashed.wet());
    }

    @Test
    void clayIsSpentAndThePortraitRestsADay() {
        ClaySpec s = new ClaySpec(32, 1, 5, 2, false, ClaySpec.DAY);
        ClayBook b = sculpted(ClayBook.EMPTY, ClayDesign.PORTRAIT, 0).fire(s).withClay(100, s);
        assertEquals(1.0, b.quality(ClayDesign.PORTRAIT), 1e-9);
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
            ClayBook b = sculpted(ClayBook.EMPTY, ClayDesign.SPARROW, 3).fire(s).withClay(10, s).mixedWith("fire").sculpt(ClayDesign.SNAKE, s);
            assertEquals("snake", b.sculpting());
            PageLang.check(ClayPanel.page(b, s, 0, Txt.of("relicforge.element.fire")));
            PageLang.check(ClayPanel.page(ClayBook.EMPTY, s, 0, null));
            ClayBook scored = ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.SCORE, "true")).after();
            assertTrue(scored.sculpt().scoring());
            PageLang.check(ClayPanel.page(scored.withSculpt(new ClaySculpt("snake", 3, 1, -1, 2, true, true)), s, 0, null));
            assertEquals(ClayPanel.KNEAD, ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.KNEAD, "")).change().what());
            ClayPanel.Result picked = ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.CELL + "3", "3,3"));
            assertEquals(ClaySculpt.Touch.PICK, picked.touch());
            assertTrue(picked.after().sculpt().heldAt(3, 3));
            ClayBook owl = ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.SCULPT + "owl", "")).after();
            assertEquals(r != Rarity.RARE, owl.sculpting().equals("owl"), r.name());
            assertEquals(b.clay(), ClayPanel.apply(b, s, new PanelAction(ClayPanel.PAGE, ClayPanel.PUT_DOWN, "")).after().clay()
                    - s.cost(ClayDesign.SNAKE), "putting down gives the lump back");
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
