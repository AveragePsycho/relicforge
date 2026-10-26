package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritScore;
import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.rune.works.WritTemper;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Module temperaments and writ scores (design automation/writ-language, "Reasons to build big"). */
class WritTemperTest {
    static Quill.Lang with(WritTemper t) {
        return new Quill.Lang(k -> WritStone.PLAIN, null, 0, k -> false, k -> false, t);
    }

    static Quill.Trace run(WritGrid w, QuillTest.Mill m, WritTemper t) {
        return Quill.run(w, Map.of(), m, Glyph.RESONANT, 32, null, with(t));
    }

    @Test
    void temperamentsRollFromRelicAndPlaceAndCoverEveryKind() {
        assertEquals(WritTemper.roll(42, 7), WritTemper.roll(42, 7));
        Set<WritTemper> seen = EnumSet.noneOf(WritTemper.class);
        for (long p = 0; p < 200; p++) seen.add(WritTemper.roll(99, p));
        assertEquals(EnumSet.allOf(WritTemper.class), seen, "every temperament turns up somewhere");
        boolean differ = false;
        for (long p = 0; p < 20; p++) differ |= WritTemper.roll(1, p) != WritTemper.roll(2, p);
        assertTrue(differ, "the keystone relic changes it");
    }

    static final WritGrid LEFTY = QuillTest.grid(
            ". . . . . .",
            ". . < . . .",
            ". . S . . .");

    @Test
    void aStiffModuleTakesABeatMoreToTurnLeft() {
        int plain = run(LEFTY, new QuillTest.Mill(), null).beats();
        assertEquals(plain + 1, run(LEFTY, new QuillTest.Mill(), WritTemper.STIFF).beats());
        WritGrid righty = QuillTest.grid(
                ". . . . . .",
                ". . > . . .",
                ". . S . . .");
        assertEquals(run(righty, new QuillTest.Mill(), null).beats(), run(righty, new QuillTest.Mill(), WritTemper.STIFF).beats());
    }

    @Test
    void aRestlessModulePaysForItsHush() {
        WritGrid w = QuillTest.grid(
                ". . . .",
                ". . G .",
                ". . 1 .",
                ". . T .",
                ". . h .",
                ". . S .");
        assertEquals(0, run(w, new QuillTest.Mill(), null).ink(), 1e-9);
        Quill.Trace t = run(w, new QuillTest.Mill(), WritTemper.RESTLESS);
        assertTrue(t.hushed());
        assertTrue(t.ink() > 0);
    }

    @Test
    void frugalHastyAndPatientBendInkBeatsAndDeeds() {
        WritGrid w = QuillTest.grid(
                ". . G . . .",
                ". . 1 . . .",
                ". . T . . .",
                ". . S . . .");
        double plain = run(w, new QuillTest.Mill().feed("raw_iron", "ore", 8), null).ink();
        assertEquals(plain + Quill.INK, run(w, new QuillTest.Mill().feed("raw_iron", "ore", 8), WritTemper.FRUGAL).ink(), 1e-9, "Take costs double");
        assertEquals(plain * 1.05, run(w, new QuillTest.Mill().feed("raw_iron", "ore", 8), WritTemper.HASTY).ink(), 1e-9);
        QuillTest.Mill hasty = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(w, hasty, WritTemper.HASTY);
        assertEquals(1.1, hasty.bends.get(0).speed(), 1e-9);
        QuillTest.Mill patient = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(w, patient, WritTemper.PATIENT);
        assertEquals(0.9, patient.bends.get(0).speed(), 1e-9);
    }

    @Test
    void anOrderlyModuleLikesAMirroredWrit() {
        WritGrid mirrored = QuillTest.grid(
                ". . . . .",
                ". < . > .",
                ". . G . .",
                ". . 1 . .",
                ". . T . .",
                ". . S . .");
        assertTrue(WritTemper.mirrored(mirrored.glyphs(), mirrored.seal()));
        WritGrid lopsided = QuillTest.grid(
                ". . . . .",
                ". < . . .",
                ". . G . .",
                ". . 1 . .",
                ". . T . .",
                ". . S . .");
        assertFalse(WritTemper.mirrored(lopsided.glyphs(), lopsided.seal()));
        double plain = run(mirrored, new QuillTest.Mill().feed("raw_iron", "ore", 8), null).ink();
        assertEquals(plain * 0.9, run(mirrored, new QuillTest.Mill().feed("raw_iron", "ore", 8), WritTemper.ORDERLY).ink(), 1e-9);
    }

    @Test
    void theQuillSaysWhichCellEachDeedIsWorkedOn() {
        WritGrid w = QuillTest.grid(
                ". . . . . .",
                ". . > 1 2 G",
                ". . T . . .",
                ". . S . . .");
        List<Long> at = new java.util.ArrayList<>();
        QuillTest.Mill m = new QuillTest.Mill() {
            @Override
            public void at(int writ, long cell) {
                at.add(cell);
            }
        }.feed("raw_iron", "ore", 8);
        Quill.run(w, Map.of(), m, Glyph.RESONANT, 32, null, Quill.Lang.PLAIN);
        assertEquals(List.of(WritGrid.key(3, 1), WritGrid.key(4, 1)), at, "a compound wall hands each deed to the frame it's cut on");
    }

    @Test
    void scoresChartACrewsWritsWithThisOneMarked() {
        UUID a = new UUID(0, 1);
        List<WritScore.Score> crew = List.of(new WritScore.Score(1, a, 0.3, 20, 10), new WritScore.Score(2, a, 0.6, 50, 7),
                new WritScore.Score(3, a, 0.45, 35, 14));
        List<WritScore.Chart> charts = WritScore.charts(crew, crew.get(0));
        assertEquals(3, charts.size());
        assertEquals(0, charts.get(0).mine(), "the cheapest writ sits in the first ink bar");
        assertEquals(0, charts.get(1).mine(), "and the slowest in the first rate bar");
        assertEquals(3, java.util.Arrays.stream(charts.get(2).bars()).sum());
        List<WritScore.Chart> back = WritScore.decode(WritScore.encode(charts));
        assertEquals(charts.size(), back.size());
        assertArrayEquals(charts.get(1).bars(), back.get(1).bars());
        assertEquals(0.3, back.get(0).value(), 1e-9);
        WritScore.Score best = crew.get(0).best(new WritScore.Score(1, a, 0.25, 15, 10));
        assertEquals(0.25, best.ink(), 1e-9);
        assertEquals(20, best.rate());
        assertNotEquals(WritScore.hash(Map.of(1L, "ab"), Set.of(), Set.of()), WritScore.hash(Map.of(1L, "ab"), Set.of(), Set.of(1L)),
                "stamping a cell makes it another writ");
        assertTrue(WritScore.charts(List.of(), null).stream().allMatch(c -> c.mine() == -1));
    }
}
