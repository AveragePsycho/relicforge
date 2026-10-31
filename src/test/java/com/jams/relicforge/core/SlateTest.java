package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.Awl;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Carving (rf90): the slate's lattice on a block face, the awl's limits, and the slate page. */
class SlateTest {
    private static final Awl PLAIN = new Awl(2, 0, Set.of());

    private static SlatePanel.State state(List<Stroke> carved, Awl awl, boolean holding, boolean mine) {
        return new SlatePanel.State("minecraft:stone", carved, awl, holding, mine, null, null, 0, 100,
                List.of(new SlatePanel.Candidate(3, Txt.lit("Ember Knot"))));
    }

    private static Stroke rune(RuneBook book, String id) {
        return Stroke.draw(book.get(id).shape(), new Hex(-2, 0), 0);
    }

    private static Panel panel(Page page) {
        return new Panel("face:test", Txt.lit("Stone"), 0xB08A5A, List.of(page));
    }

    @Test
    void theLatticeSitsOnTheFaceWithAMargin() {
        List<Hex> dots = Slate.dots();
        assertTrue(dots.size() > 80, "a slate roomy enough for long runes: " + dots.size());
        for (Hex h : dots) {
            double[] uv = Slate.uv(h);
            assertTrue(uv[0] >= 0.05 && uv[0] <= 0.95 && uv[1] >= 0.05 && uv[1] <= 0.95, h.toString());
            for (int d = 0; d < 6; d++) {
                Hex n = h.step(d);
                if (!Slate.on(n)) continue;
                double[] o = Slate.uv(n);
                assertEquals(Slate.SPACING, Math.hypot(o[0] - uv[0], o[1] - uv[1]), 1e-9);
            }
        }
        assertTrue(Slate.on(new Hex(0, 0)));
        assertFalse(Slate.on(new Hex(9, 0)));
    }

    @Test
    void facePointsLieOnTheirFaceAndKeepTheirHandedness() {
        for (String face : Slate.FACES) {
            int[] n = Slate.normal(face);
            int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
            double plane = n[axis] > 0 ? 1 : 0;
            double[] o = Slate.point(face, 0, 0), u = Slate.point(face, 1, 0), v = Slate.point(face, 0, 1);
            for (double[] p : List.of(o, u, v)) assertEquals(plane, p[axis], 1e-9, face);
            // Right (u) cross down (v) points into the block, as it does for a face seen from outside.
            double[] du = {u[0] - o[0], u[1] - o[1], u[2] - o[2]}, dv = {v[0] - o[0], v[1] - o[1], v[2] - o[2]};
            double[] c = {du[1] * dv[2] - du[2] * dv[1], du[2] * dv[0] - du[0] * dv[2], du[0] * dv[1] - du[1] * dv[0]};
            assertEquals(-n[axis], c[axis], 1e-9, face);
        }
    }

    @Test
    void anAwlsFamiliesComeFromItsAffixes() {
        Awl a = Awl.of(3, 2, List.of("of_cinders", "awl_wright", "awl_verdant"));
        assertEquals(Set.of("wright", "verdant"), a.families());
        assertEquals(3, a.tier());
        assertEquals(12, a.maxRunes());
    }

    @Test
    void drawingPencilsAKnownRuneAndCrumblesTheRest() throws Exception {
        RuneBook book = RuneTest.shipped();
        Map<String, String> view = new HashMap<>();
        SlatePanel.State s = state(List.of(), PLAIN, true, true);
        Page page = SlatePanel.page(s, book, view);
        Stroke ward = rune(book, "ward");
        assertTrue(Slate.fits(ward));
        PanelAction draw = new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, ward.encode());
        assertNull(draw.check(panel(page)));
        assertNull(SlatePanel.apply(s, book, draw, view));
        assertEquals(1, SlatePanel.draft(view).size());

        // A shape no rune has crumbles, and pencils nothing in.
        Stroke junk = new Stroke(List.of(new Hex(0, 0), new Hex(1, 0)));
        assertNull(book.read(junk));
        SlatePanel.Change c = SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, junk.encode()), view);
        assertEquals("crumble", c.what());
        assertEquals(1, SlatePanel.draft(view).size());
        // Garbage never gets past the check.
        assertNotNull(new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, "not;a;stroke").check(panel(page)));

        // Undo takes it back off.
        SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.UNDO, ""), view);
        assertTrue(SlatePanel.draft(view).isEmpty());
    }

    @Test
    void anAwlRefusesRunesAboveItsTierOrOutsideItsFamilies() throws Exception {
        RuneBook book = RuneTest.shipped();
        Map<String, String> view = new HashMap<>();
        SlatePanel.State s = state(List.of(), new Awl(0, 0, Set.of()), true, true);
        assertEquals("tier", SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, rune(book, "far_ward").encode()), view).value());
        assertEquals("family", SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, rune(book, "powered").encode()), view).value());
        assertTrue(SlatePanel.draft(view).isEmpty());
    }

    @Test
    void carvingIsOfferedOnlyWhenTheAwlCanCutWhatIsPencilled() throws Exception {
        RuneBook book = RuneTest.shipped();
        Map<String, String> view = new HashMap<>();
        SlatePanel.State s = state(List.of(), PLAIN, true, true);
        assertEquals("nothing", SlatePanel.carveProblem(s, List.of(), book));
        for (String id : List.of("ward", "enemies", "emit")) {
            assertNull(SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, rune(book, id).encode()), view));
        }
        assertNull(SlatePanel.carveProblem(s, SlatePanel.draft(view), book), "an unfinished array may be carved (no focus yet)");
        Page page = SlatePanel.page(s, book, view);
        assertTrue(page.body().find(SlatePanel.CARVE).enabled());
        SlatePanel.Change c = SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.CARVE, ""), view);
        assertEquals(SlatePanel.CARVE, c.what());

        // A face someone else cut can be read but not drawn on or carved.
        SlatePanel.State theirs = state(SlatePanel.draft(view), PLAIN, true, false);
        Page read = SlatePanel.page(theirs, book, new HashMap<>());
        assertFalse(read.body().find(SlatePanel.SLATE).enabled());
        assertNotNull(new PanelAction(SlatePanel.PAGE, SlatePanel.SCRAPE, "").check(panel(read)));
    }

    @Test
    void aWildTrapIsNobodysAndAnyAwlMayDisarmIt() throws Exception {
        RuneBook book = RuneTest.shipped();
        List<Stroke> carved = List.of(rune(book, "ward"));
        SlatePanel.State wild = new SlatePanel.State("minecraft:stone", carved, PLAIN, true, false,
                new com.jams.relicforge.core.rune.Focus(Set.of(), 1), Txt.lit("Ember Knot"), 40, 100,
                List.of(new SlatePanel.Candidate(3, Txt.lit("Spare")))).asWild();
        Page page = SlatePanel.page(wild, book, new HashMap<>());
        Panel p = panel(page);
        assertNull(new PanelAction(SlatePanel.PAGE, SlatePanel.SCRAPE, "").check(p), "scrape its runes");
        assertNull(new PanelAction(SlatePanel.PAGE, SlatePanel.UNFOCUS, "").check(p), "pry out its relic");
        assertFalse(page.body().find(SlatePanel.SLATE).enabled(), "never carve into it");
        assertFalse(page.body().find(SlatePanel.POUR).enabled());
        Map<String, String> view = new HashMap<>();
        assertEquals(SlatePanel.SCRAPE, SlatePanel.apply(wild, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SCRAPE, ""), view).what());
        assertEquals(SlatePanel.UNFOCUS, SlatePanel.apply(wild, book, new PanelAction(SlatePanel.PAGE, SlatePanel.UNFOCUS, ""), view).what());
        assertNull(SlatePanel.apply(wild, book, new PanelAction(SlatePanel.PAGE, SlatePanel.CARVE, ""), view));
        // No awl in hand: it stays shut.
        SlatePanel.State bare = new SlatePanel.State("minecraft:stone", carved, PLAIN, false, false,
                wild.focus(), wild.focusName(), 40, 100, List.of()).asWild();
        Panel q = panel(SlatePanel.page(bare, book, new HashMap<>()));
        assertNotNull(new PanelAction(SlatePanel.PAGE, SlatePanel.SCRAPE, "").check(q));
        assertNotNull(new PanelAction(SlatePanel.PAGE, SlatePanel.UNFOCUS, "").check(q));
    }

    @Test
    void anAwlStopsAtItsRuneLimit() throws Exception {
        RuneBook book = RuneTest.shipped();
        Map<String, String> view = new HashMap<>();
        Stroke ward = rune(book, "ward");
        List<Stroke> full = java.util.Collections.nCopies(PLAIN.maxRunes(), ward);
        SlatePanel.State s = state(full, PLAIN, true, true);
        SlatePanel.Change c = SlatePanel.apply(s, book, new PanelAction(SlatePanel.PAGE, SlatePanel.SLATE, ward.encode()), view);
        assertEquals("too_many", c.value());
    }

    @Test
    void theFocusAndChargeWidgetsFollowTheFace() throws Exception {
        RuneBook book = RuneTest.shipped();
        SlatePanel.State bare = state(List.of(), PLAIN, false, true);
        Page page = SlatePanel.page(bare, book, Map.of());
        Widget pick = page.body().find(SlatePanel.FOCUS);
        assertNotNull(pick);
        assertNull(new PanelAction(SlatePanel.PAGE, SlatePanel.FOCUS, "3").check(panel(page)));
        assertNotNull(new PanelAction(SlatePanel.PAGE, SlatePanel.FOCUS, "4").check(panel(page)), "only slots offered");
        assertFalse(page.body().find(SlatePanel.POUR).enabled(), "nothing carved to pour into");
        assertFalse(page.body().find(SlatePanel.SLATE).enabled(), "no awl in hand");
    }
}
