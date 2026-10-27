package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritScore;
import com.jams.relicforge.core.rune.works.WritStone;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Condensed Mana and the coil rule (design automation/writ-language, "Condensed Mana", "Coil gamification"). */
class WritCoilTest {
    static Quill.Trace run(WritGrid w, QuillTest.Mill m, int tier, Quill.Lang lang) {
        return Quill.run(w, Map.of(), m, tier, 64, null, lang);
    }

    static Quill.Trace run(WritGrid w, QuillTest.Mill m) {
        return run(w, m, Glyph.RESONANT, Quill.Lang.PLAIN);
    }

    static Quill.Step first(Quill.Trace t, Glyph.Op op) {
        for (Quill.Step s : t.steps()) if (s.op() == op) return s;
        return null;
    }

    static Quill.Step last(Quill.Trace t, Glyph.Op op) {
        Quill.Step out = null;
        for (Quill.Step s : t.steps()) if (s.op() == op) out = s;
        return out;
    }

    @Test
    void aFlaskPressedHotBurstsAndOneCooledGoesRicher() {
        Quill.Trace hot = run(QuillTest.grid(". PR", ". DR", ". S"), new QuillTest.Mill());
        assertEquals("burst", first(hot, Glyph.Op.PRESS).note());
        assertEquals(4, hot.heat().get(WritGrid.key(1, 0)) - 1, "the burst scorched its cell");
        Quill.Trace cooled = run(QuillTest.grid(". PR", ". .", ". .", ". .", ". DR", ". S"), new QuillTest.Mill());
        Quill.Step pressed = first(cooled, Glyph.Op.PRESS);
        assertEquals("pressed", pressed.note());
        assertEquals(1, pressed.grade());
    }

    @Test
    void coldStoneCoolsTwiceAsFastAndNetherStoneNotAtAll() {
        WritGrid w = QuillTest.grid(". PR", ". .", ". .", ". DR", ". S");
        assertEquals("burst", first(run(w, new QuillTest.Mill()), Glyph.Op.PRESS).note(), "two plain cells are too few");
        Quill.Lang ice = new Quill.Lang(k -> WritStone.ICE, null, 0);
        assertEquals("pressed", first(run(w, new QuillTest.Mill(), Glyph.RESONANT, ice), Glyph.Op.PRESS).note());
        WritGrid four = QuillTest.grid(". PR", ". .", ". .", ". .", ". .", ". DR", ". S");
        Quill.Lang netherrack = new Quill.Lang(k -> WritStone.NETHERRACK, null, 0);
        assertEquals("burst", first(run(four, new QuillTest.Mill(), Glyph.RESONANT, netherrack), Glyph.Op.PRESS).note());
    }

    /** Pressed once, then a loop that spirals round and crosses its own path before the second Press. */
    static final WritGrid KNOT = QuillTest.grid(
            ".  .  .  .",
            ".  >  .  >",
            "PR .  VS >",
            ".  PR .  .",
            ".  .  .  .",
            ".  .  .  .",
            ".  .  .  .",
            ".  DR .  .",
            ".  S  .  .");

    @Test
    void aCoilThatCrossesItselfKnotsAndSpiralsCoolFaster() {
        Quill.Trace t = run(KNOT, new QuillTest.Mill());
        Quill.Step second = last(t, Glyph.Op.PRESS);
        assertEquals(WritGrid.key(0, 2), WritGrid.key(second.col(), second.row()));
        // After the first Press: (1,2), (2,1), two spiral turns, then (1,2) crossed sideways, a knot worth 2: 6, Rich.
        assertEquals("pressed", second.note());
        assertEquals(2, second.grade());
        Quill.Step crossing = null;
        for (Quill.Step s : t.steps()) if (s.col() == 1 && s.row() == 2) crossing = s;
        assertEquals(1.0, crossing.cool(), 1e-9, "the knot finished cooling it");
    }

    @Test
    void aTemperedFrameWontPressPastRich() {
        WritGrid w = QuillTest.grid(". PR", ". .", ". .", ". .", ". .", ". .", ". .", ". .", ". .", ". .", ". PR", ". .", ". .", ". .", ". .", ". .",
                ". .", ". PR", ". .", ". .", ". .", ". DR", ". S");
        Quill.Trace t = run(w, new QuillTest.Mill(), Glyph.TEMPERED, Quill.Lang.PLAIN);
        assertEquals("pressed_full", last(t, Glyph.Op.PRESS).note());
        assertEquals(2, last(t, Glyph.Op.PRESS).grade());
    }

    @Test
    void aFlaskLeaksAsItGoesAndWhatsLeftGoesBackLessAThird() {
        QuillTest.Mill m = new QuillTest.Mill();
        run(QuillTest.grid(". .", ". .", ". .", ". .", ". DR", ". S"), m);
        assertEquals(92, m.charge, 1e-9, "Draw with no tally takes 8");
        assertEquals(8 * Math.pow(0.99, 4) * 2 / 3, m.vented, 1e-9);
    }

    @Test
    void aRichFlaskPaysForDeedsAtSeventyPerCent() {
        Quill.Flask f = new Quill.Flask();
        f.mana = 1;
        f.grade = 2;
        Quill.Bend b = new Quill.Bend(1, null, 1, 1, false, f);
        assertEquals(0, b.owed(1), 1e-9);
        assertEquals(0.3, f.mana, 1e-9);
        assertEquals(1, b.owed(1), 1e-9, "a flask too low to pay leaves it to the module");
        assertEquals(0.4, Glyph.GRADE_COST[4], 1e-9);
    }

    @Test
    void deedThreeNeedsARichFlask() {
        WritGrid thin = QuillTest.grid(". G", ". 3D", ". T", ". DR", ". S");
        QuillTest.Mill a = new QuillTest.Mill().feed("raw_iron", "ore", 1);
        Quill.Trace t = run(thin, a);
        assertEquals("too_thin", first(t, Glyph.Op.THIRD).note());
        assertEquals(List.of("1 raw_iron"), a.out.get(0));
        WritGrid rich = QuillTest.grid(". G", ". 3D", ". PR", ". .", ". .", ". .", ". .", ". .", ". .", ". PR", ". .", ". .", ". .", ". T", ". DR", ". S");
        QuillTest.Mill b = new QuillTest.Mill().feed("raw_iron", "ore", 1);
        run(rich, b);
        assertEquals(List.of("1 dust"), b.out.get(0));
    }

    @Test
    void aCoilIsScoredInCellsWalkedForEachGrade() {
        WritGrid w = QuillTest.grid(
                ".  .  .  .  .",
                ".  .  >  .  >",
                "<  PR .  .  >",
                "T  .  PR .  .",
                "3D .  .  .  .",
                "G  .  .  .  .",
                "E  .  .  .  .",
                ".  .  DR .  .",
                ".  .  S  .  .");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 1);
        Quill.Trace t = run(w, m, Glyph.TEMPERED, Quill.Lang.PLAIN);
        assertEquals(List.of("1 dust"), m.out.get(0), "the second Press made it Rich enough for Deed III");
        WritScore.Coil coil = WritScore.coil(t);
        assertEquals(new WritScore.Coil(2, 18), coil);
        assertEquals(9, coil.score(), 1e-9);
        assertEquals(0, WritScore.coil(run(QuillTest.grid(". T", ". S"), new QuillTest.Mill())).score(), "no Press, no coil");
        // The coil chart shows only for a writ that Presses, and only among those that do.
        java.util.UUID a = java.util.UUID.randomUUID();
        var crew = List.of(new WritScore.Score(1, a, 1, 10, 9), new WritScore.Score(2, a, 1, 10, 9, 6));
        assertEquals(3, WritScore.charts(crew, crew.get(0)).size());
        var charts = WritScore.charts(crew, crew.get(1));
        assertEquals(WritScore.COIL, charts.get(3).metric());
        int counted = 0;
        for (int b : charts.get(3).bars()) counted += b;
        assertEquals(1, counted);
        assertEquals(4, new WritScore.Score(2, a, 1, 10, 9, 6).best(new WritScore.Score(2, a, 1, 10, 9, 4)).coil(), 1e-9);
    }

    @Test
    void threadsRunHotToWhiteToBlueAsTheFlaskCools() {
        assertEquals(0x123456, com.jams.relicforge.core.rune.works.WritPage.thread(-1, 0.5, 0xFF123456), "no flask: the frame's colour");
        int hot = com.jams.relicforge.core.rune.works.WritPage.thread(0, 0, 0), cold = com.jams.relicforge.core.rune.works.WritPage.thread(0, 1, 0);
        assertTrue((hot >> 16 & 255) > (hot & 255), "fresh is red");
        assertTrue((cold & 255) > (cold >> 16 & 255), "ready is blue");
    }
}
