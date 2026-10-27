package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The writ language's numbers, memory and signals (design automation/writ-language, "Writ language, deeper"). */
class WritLogicTest {
    static Quill.Trace run(WritGrid w, QuillTest.Mill m) {
        return Quill.run(w, m, Glyph.RESONANT, 64, null);
    }

    /** The tally after the last glyph acted (a numeral's step shows the tally before its glyph used it). */
    static int lastTally(Quill.Trace t) {
        for (int i = t.steps().size() - 1; i >= 0; i--) if (t.steps().get(i).op() != Glyph.Op.NUM) return t.steps().get(i).tally();
        return 0;
    }

    /** Hands of more than 8 go out through Outflow II, the rest through any. */
    static final WritGrid BIG_TO_TWO = QuillTest.grid(
            ". . G  . .",
            ". . IV G II",
            ". . IV . .",
            ". . OV . .",
            ". . mh . .",
            ". . TL . .",
            ". . T  . .",
            ". . S  . .");

    @Test
    void overBranchesOnTheTallyAndNumeralsInARowAddUp() {
        QuillTest.Mill big = new QuillTest.Mill().feed("raw_iron", "ore", 10);
        run(BIG_TO_TWO, big);
        assertEquals(List.of("10 raw_iron"), big.out.get(2));
        QuillTest.Mill small = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(BIG_TO_TWO, small);
        assertEquals(List.of("8 raw_iron"), small.out.get(0), "8 is not more than IV IV");
    }

    @Test
    void addAndLessStayBetweenNoneAndAStack() {
        Quill.Trace t = run(QuillTest.grid(
                ". IV",
                ". IV",
                ". LS",
                ". I",
                ". LS",
                ". IV",
                ". IV",
                ". AD",
                ". S"), new QuillTest.Mill());
        int seven = -1;
        for (Quill.Step s : t.steps()) if (s.op() == Glyph.Op.LESS && seven < 0) seven = s.tally();
        assertEquals(7, seven, "IV IV is 8, less I");
        assertEquals(0, lastTally(t), "never below none");
        Quill.Trace up = run(QuillTest.grid(
                "> AD IV IV IV IV IV IV IV IV IV IV IV IV IV IV IV IV IV E",
                "S"), new QuillTest.Mill());
        assertEquals(Glyph.MOST, lastTally(up), "never above a stack");
    }

    @Test
    void aVesselKeepsItsNumberFromCycleToCycle() {
        WritGrid w = QuillTest.grid(
                ". VS",
                ". mw",
                ". TL",
                ". S");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 1).feed("cobblestone", "stone", 1);
        Quill.Trace first = run(w, m);
        assertEquals(0, lastTally(first), "nothing kept yet");
        m.waiting.clear();
        Quill.Trace second = run(w, m);
        assertEquals(2, lastTally(second), "it gave back what it kept last cycle");
        assertEquals(0, m.vessels.get(WritGrid.key(1, 0)));
    }

    @Test
    void weighTakesAndGivesOnlySoMany() {
        WritGrid w = QuillTest.grid(
                ". G",
                ". T",
                ". WG",
                ". III",
                ". AD",
                ". S");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 10);
        run(w, m);
        assertEquals(List.of("3 raw_iron"), m.out.get(0));
        assertEquals(7, m.waiting.peek().n, "the rest waits");
    }

    @Test
    void skipPassesOverAsManyGlyphsAsTheTally() {
        WritGrid w = QuillTest.grid(
                ". E",
                ". G",
                ". G",
                ". T",
                ". SK",
                ". II",
                ". AD",
                ". S");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 4);
        Quill.Trace t = run(w, m);
        assertNull(m.out.get(0), "the skip jumped Take and the first Give, so nothing was in hand to give");
        assertEquals("end", t.ended());
    }

    @Test
    void theShelfIsAStack() {
        WritGrid w = QuillTest.grid(
                ". G",
                ". FT",
                ". G",
                ". T",
                ". ST",
                ". T",
                ". S");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 1).feed("cobblestone", "stone", 1);
        run(w, m);
        assertEquals(List.of("1 cobblestone", "1 raw_iron"), m.out.get(0));
    }

    @Test
    void signalsRingAndBellsCarryTheTally() {
        WritGrid w = QuillTest.grid(
                ". mh",
                ". TL",
                ". II",
                ". B",
                ". TL",
                ". II",
                ". B",
                ". R",
                ". ms",
                ". TL",
                ". S");
        QuillTest.Mill m = new QuillTest.Mill();
        m.signal = 20;
        Quill.Trace t = run(w, m);
        assertEquals(15, m.rings.get(WritGrid.key(1, 7)), "redstone tops out at 15");
        assertEquals(15, m.bells[2]);
        int heard = -1;
        for (Quill.Step s : t.steps()) if (s.op() == Glyph.Op.BELL) heard = s.tally();
        assertEquals(15, heard, "Tally Bell II read it back");
        assertEquals(0, lastTally(t), "an empty hand counts none");
    }

    @Test
    void isWontTestWhatATallyCounts() {
        Quill.Trace t = run(QuillTest.grid(
                ". mh",
                ". ?",
                ". T",
                ". S"), new QuillTest.Mill().feed("raw_iron", "ore", 1));
        assertEquals("no_mark", t.error());
    }
}
