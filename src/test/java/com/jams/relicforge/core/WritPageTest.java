package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.WritPanel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Widget;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The writ language's Writ page: picking a cell, cutting a glyph in it, scraping it, and stepping the last cycle's trace. */
class WritPageTest {
    private static final Set<WritLattice.Spot> WALL = Set.of(new WritLattice.Spot(0, 0), new WritLattice.Spot(0, -1));
    private static final long SEAL = WritGrid.key(0, 1), TAKE = WritGrid.key(0, 0);
    private static final Stroke A = Stroke.draw("qq", new Hex(0, 0), 0), B = Stroke.draw("ee", new Hex(0, 0), 0);

    private static WritPage.State state(boolean holding, boolean mine, Quill.Trace trace) {
        Map<Long, Stroke> cut = Map.of(SEAL, A, TAKE, B);
        Map<Long, Glyph> glyphs = Map.of(SEAL, new Glyph(Glyph.Op.SEAL, 0, null, 0, "crush"), TAKE, new Glyph(Glyph.Op.TAKE, 0, null, 0, "intake"));
        return new WritPage.State("minecraft:stone", WALL, cut, glyphs, SEAL, 0, 16, holding, mine, trace);
    }

    private static Quill.Trace trace() {
        List<Quill.Step> steps = List.of(
                new Quill.Step(0, 0, 1, Glyph.Op.SEAL, "crush", null, 0.05, null),
                new Quill.Step(0, 0, 0, Glyph.Op.TAKE, "intake", null, 0.10, "nothing_waiting"),
                new Quill.Step(0, 0, -1, null, null, null, 0.10, null));
        return new Quill.Trace(steps, 0.10, null, -1, "edge", null, Map.of(), 3);
    }

    private static PanelAction act(String widget, String value) {
        return new PanelAction(WritPanel.PAGE, widget, value);
    }

    @Test
    void pickingACellThenDrawingCutsItAndScrapingTakesItBack() {
        Map<String, String> view = new HashMap<>();
        WritPage.State s = state(true, true, Quill.Trace.NONE);
        assertNull(WritPage.apply(s, act(WritPage.GRID, "1,-2"), view));
        assertEquals("1,-2", view.get(WritPage.PICKED));
        WritPage.Change c = WritPage.apply(s, act(WritPage.CELL, Stroke.draw("wqq", new Hex(0, 0), 0).encode()), view);
        assertEquals("cut", c.what());
        assertTrue(c.value().startsWith(WritGrid.key(1, -2) + "|"));
        // A cell off the wall can't be picked.
        assertNull(WritPage.apply(s, act(WritPage.GRID, "5,5"), view));
        assertEquals("1,-2", view.get(WritPage.PICKED));
        // A cut cell is drawn over no more: it's scraped first.
        view.put(WritPage.PICKED, "0,0");
        assertNull(WritPage.apply(s, act(WritPage.CELL, A.encode()), view));
        assertEquals(new WritPage.Change("scrape", Long.toString(TAKE)), WritPage.apply(s, act(WritPage.SCRAPE, ""), view));
    }

    @Test
    void aLineOffTheCellCrumblesAndOnlyTheCarverWithAnAwlCuts() {
        Map<String, String> view = new HashMap<>(Map.of(WritPage.PICKED, "1,1"));
        Stroke off = Stroke.draw("wwwwwwwwwwww", new Hex(0, 0), 0);
        assertEquals("crumble", WritPage.apply(state(true, true, Quill.Trace.NONE), act(WritPage.CELL, off.encode()), view).what());
        assertNull(WritPage.apply(state(false, true, Quill.Trace.NONE), act(WritPage.CELL, A.encode()), view));
        assertNull(WritPage.apply(state(true, false, Quill.Trace.NONE), act(WritPage.CELL, A.encode()), view));
    }

    @Test
    void stepsWalkTheTraceAndThePageShowsTheGrid() {
        Map<String, String> view = new HashMap<>();
        WritPage.State s = state(true, true, trace());
        WritPage.apply(s, act(WritPage.BACK, ""), view);
        assertEquals("1", view.get(WritPage.STEP));
        WritPage.apply(s, act(WritPage.BACK, ""), view);
        WritPage.apply(s, act(WritPage.BACK, ""), view);
        assertEquals("0", view.get(WritPage.STEP));
        WritPage.apply(s, act(WritPage.NEXT, ""), view);
        assertEquals("1", view.get(WritPage.STEP));
        var page = WritPage.page(s, view);
        Widget grid = find(page.body(), WritPage.GRID);
        assertNotNull(grid);
        assertEquals("0,1", grid.props().get("seal"));
        assertEquals(List.of("0,1,-1,0.00", "0,0,-1,0.00"), grid.props().get("path"), "each beat's cell, then its flask: none");
    }

    @Test
    void theBeatShownIsLaidOutInCardsAndTheWallReachesTheirFoot() {
        Map<String, String> view = new HashMap<>(Map.of(WritPage.STEP, "1", WritPage.PICKED, "0,0"));
        var page = WritPage.page(state(true, true, trace()), view);
        List<Widget> cards = page.body().flatten().stream().filter(w -> w.bool("card", false)).toList();
        assertEquals(4, cards.size(), "the Quill, the Hand, the Ink and the Trace");
        Widget pips = page.body().flatten().stream().filter(w -> com.jams.relicforge.core.ui.panel.Widgets.PIPS.equals(w.kind())).findFirst().orElseThrow();
        assertEquals(3, pips.num("count", 0));
        assertEquals(2, pips.num("at", 0), "two of the three beats walked");
        // The cut cell's slate carries its cartouche's look, for the frame behind the glyph.
        assertEquals("v", find(page.body(), WritPage.CELL).str("look", ""));
        // Laid out, every card's children sit inside it, and the wall grows down beside the taller side column.
        com.jams.relicforge.core.ui.panel.PanelLayout.Sizer sizer = (t, w) -> 10;
        Widget body = com.jams.relicforge.core.ui.panel.PanelLayout.filled(page.body(), 340, 120, sizer);
        var placed = com.jams.relicforge.core.ui.panel.PanelLayout.layout(body, 0, 0, 340, sizer);
        for (var p : placed) {
            if (!p.widget().bool("card", false)) continue;
            for (var c : placed) {
                if (!p.widget().children().contains(c.widget())) continue;
                assertTrue(c.x() >= p.x() && c.y() >= p.y() + com.jams.relicforge.core.ui.panel.PanelLayout.CARD_TOP
                        && c.x() + c.w() <= p.x() + p.w() && c.y() + c.h() <= p.y() + p.h(), "inside its card");
            }
        }
        var grid = placed.stream().filter(p -> WritPage.GRID.equals(p.widget().id())).findFirst().orElseThrow();
        int foot = placed.stream().mapToInt(p -> p.y() + p.h()).max().orElseThrow();
        assertEquals(foot, grid.y() + grid.h(), "the wall runs down to the foot of the cards");
    }

    private static Widget find(Widget w, String id) {
        if (id.equals(w.id())) return w;
        for (Widget c : w.children()) {
            Widget f = find(c, id);
            if (f != null) return f;
        }
        return null;
    }

    @Test
    void aPortsNumeralIsOneToFourOrNone() {
        assertEquals(2, com.jams.relicforge.core.rune.works.WorksPanel.numeral("2"));
        assertEquals(0, com.jams.relicforge.core.rune.works.WorksPanel.numeral("7"));
        assertEquals(0, com.jams.relicforge.core.rune.works.WorksPanel.numeral(null));
        assertEquals("3", com.jams.relicforge.core.rune.works.WorksPanel.setting(com.jams.relicforge.core.rune.works.WorksPanel.NUMERAL, "3"));
    }
}
