package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritJoins;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Ligatures and great glyphs: what hand cutting joins across cells, and how the quill reads it. */
class WritJoinsTest {
    static final long TAKE = WritGrid.key(2, 2), DEED = WritGrid.key(2, 1);

    @Test
    void aStrokeRunToTheEdgeFusesWithOneStartingAcrossIt() {
        // Along row 0: from the middle to the right edge (q 5 sits at u 0.417), then from the left edge onward.
        Stroke toRight = new Stroke(List.of(new Hex(0, 0), new Hex(1, 0), new Hex(2, 0), new Hex(3, 0), new Hex(4, 0), new Hex(5, 0)));
        Stroke fromLeft = new Stroke(List.of(new Hex(-5, 0), new Hex(-4, 0), new Hex(-3, 0)));
        assertTrue(WritJoins.fused(toRight, fromLeft, 1, 0));
        assertFalse(WritJoins.fused(toRight, fromLeft, -1, 0), "the way it was drawn only");
        assertFalse(WritJoins.fused(fromLeft, toRight, 1, 0));
        Stroke offRow = new Stroke(List.of(new Hex(-5, 1), new Hex(-4, 1)));
        assertFalse(WritJoins.fused(toRight, offRow, 1, 0), "the ends must meet");
        Stroke down = new Stroke(List.of(new Hex(0, 0), new Hex(0, 6)));
        Stroke fromTop = new Stroke(List.of(new Hex(6, -6), new Hex(6, -5)));
        assertTrue(WritJoins.fused(down, fromTop, 0, 1));
        Map<Long, Stroke> cells = Map.of(WritGrid.key(0, 0), toRight, WritGrid.key(1, 0), fromLeft);
        assertEquals(Map.of(WritGrid.key(0, 0), WritGrid.key(1, 0)), WritJoins.ligatures(cells, cells.keySet(), Map.of(), Set.of()));
        assertEquals(Map.of(), WritJoins.ligatures(cells, cells.keySet(), Map.of(), Set.of(WritGrid.key(1, 0))), "a stamped glyph never joins");
    }

    @Test
    void aLigatureIsReadInOneBeat() {
        WritGrid w = QuillLangTest.FIRST;
        assertEquals(4, Quill.run(w, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, 32, null).beats());
        WritGrid fused = w.joined(Map.of(TAKE, DEED), Map.of());
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        Quill.Trace t = Quill.run(fused, m, 0, 32, null);
        assertEquals(3, t.beats());
        assertEquals(1, m.bends.size(), "both glyphs still do their work");
        assertEquals(4 * Quill.INK, t.ink(), 1e-9, "and cost their ink");
        assertEquals(4, Quill.run(w.joined(Map.of(DEED, TAKE), Map.of()), new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, 32, null).beats(),
                "drawn the other way, the quill reads them apart");
    }

    @Test
    void aGreatGlyphWorksOnceForTheWholeFace() {
        WritGrid w = QuillTest.grid(
                ". . 1 1",
                ". . 1 1",
                ". . T .",
                ". . S .");
        QuillTest.Mill plain = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        Quill.Trace p = Quill.run(w, plain, 0, 32, null);
        assertEquals(2, plain.bends.size());
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        Quill.Trace t = Quill.run(w.joined(Map.of(), WritJoins.covered(Set.of(WritGrid.key(2, 0)))), m, 0, 32, null);
        assertEquals(1, m.bends.size());
        assertTrue(m.bends.get(0).great());
        assertEquals(3, t.beats());
        assertEquals(3 * Quill.INK, t.ink(), 1e-9);
        assertTrue(p.beats() > t.beats());
        Quill.Trace chiseled = Quill.run(w.joined(Map.of(), WritJoins.covered(Set.of(WritGrid.key(2, 0)))), Map.of(),
                new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, 32, null, new Quill.Lang(k -> com.jams.relicforge.core.rune.works.WritStone.PLAIN, null, 0, k -> true));
        assertEquals(2.5 * Quill.INK, chiseled.ink(), 1e-9, "chiseled stone halves a great glyph's ink");
    }
}
