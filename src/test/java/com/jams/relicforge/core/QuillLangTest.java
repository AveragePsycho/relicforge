package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritStone;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The writ language on stone and with a dialect: grain, complications and the keystone relic's element. */
class QuillLangTest {
    static Quill.Lang on(WritStone stone, String dialect) {
        return new Quill.Lang(k -> stone, dialect, 0);
    }

    static Quill.Trace run(WritGrid w, QuillTest.Mill m, int tier, Quill.Lang lang) {
        return Quill.run(w, Map.of(), m, tier, 32, null, lang);
    }

    static final WritGrid FIRST = QuillTest.grid(
            ". . G . . .",
            ". . 1 . . .",
            ". . T . . .",
            ". . S . . .");

    @Test
    void stonesChangeWhatEachGlyphCosts() {
        assertEquals(4 * Quill.INK, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, Quill.Lang.PLAIN).ink(), 1e-9);
        assertEquals(2 * Quill.INK, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.DEEPSLATE, null)).ink(), 1e-9);
        assertEquals(0, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.NETHERRACK, null)).ink(), 1e-9);
        assertEquals(0, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.BASALT, null)).ink(), 1e-9,
                "a straight run up basalt is free");
        assertEquals(8, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.DEEPSLATE, null)).beats(),
                "each glyph on deepslate takes 2 beats");
        assertEquals(8 * Quill.INK, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.PLAIN, "fire")).ink(), 1e-9,
                "a Fire writ's glyphs cost double");
        assertEquals(0, run(FIRST, new QuillTest.Mill().feed("raw_iron", "ore", 8), 0, on(WritStone.PLAIN, "earth")).ink(), 1e-9);
    }

    @Test
    void deedsAreBentByTheirStone() {
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(FIRST, m, 0, on(WritStone.MAGMA, null));
        assertEquals(2, m.bends.get(0).speed(), 1e-9);
        QuillTest.Mill g = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(FIRST, g, 0, on(WritStone.GRANITE, null));
        assertEquals(0.9, g.bends.get(0).mana(), 1e-9);
    }

    @Test
    void blackstoneSwapsTurnsAndBasaltWontTurn() {
        WritGrid w = QuillTest.grid(
                ". . . . . .",
                ". . > . . .",
                ". . S . . .");
        Quill.Trace plain = run(w, new QuillTest.Mill(), 0, Quill.Lang.PLAIN);
        assertTrue(plain.steps().get(plain.steps().size() - 1).col() > 2, "Right goes right");
        Quill.Trace black = run(w, new QuillTest.Mill(), 0, on(WritStone.BLACKSTONE, null));
        assertTrue(black.steps().get(black.steps().size() - 1).col() < 2, "on blackstone it goes left");
        Quill.Trace basalt = run(w, new QuillTest.Mill(), 0, on(WritStone.BASALT, null));
        assertEquals("unturned", basalt.steps().get(1).note());
        assertEquals(0, basalt.steps().get(basalt.steps().size() - 1).row());
    }

    @Test
    void lightningLeapsAndSpatialWraps() {
        WritGrid w = QuillTest.grid(
                ". . G . . .",
                ". . 1 . . .",
                ". . T . . .",
                ". . S . . .");
        QuillTest.Mill m = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        Quill.Trace t = run(w, m, 0, on(WritStone.PLAIN, "lightning"));
        assertEquals(List.of(3, 1), t.steps().stream().map(Quill.Step::row).toList(), "it leaps the Take and the Give");
        WritGrid loop = QuillTest.grid(
                ". . E . . .",
                ". . . . . .",
                ". . . . . .",
                ". . S . . .");
        Quill.Trace wrap = run(QuillTest.grid(
                ". . . . . .",
                ". . . . . .",
                ". . S . . ."), new QuillTest.Mill(), 0, on(WritStone.PLAIN, "spatial"));
        assertEquals("beats", wrap.ended(), "with edges wrapping it runs till its beats are gone");
        assertEquals("end", run(loop, new QuillTest.Mill(), 0, on(WritStone.PLAIN, "spatial")).ended());
    }

    @Test
    void prismarineAndWaterCellsCostNoBeat() {
        WritGrid w = QuillTest.grid(
                ". . E . . .",
                ". . . . . .",
                ". . . . . .",
                ". . . . . .",
                ". . S . . .");
        assertEquals(5, run(w, new QuillTest.Mill(), 0, Quill.Lang.PLAIN).beats());
        assertEquals(2, run(w, new QuillTest.Mill(), 0, on(WritStone.PLAIN, "water")).beats());
    }

    @Test
    void againCountsHigherOnBlackstone() {
        WritGrid w = QuillTest.grid(
                ". . G . . .",
                ". . 1 . . .",
                ". . IV . . .",
                ". . A . . .",
                ". . T . . .",
                ". . S . . .");
        QuillTest.Mill plain = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(w, plain, Glyph.TEMPERED, new Quill.Lang(k -> WritStone.PLAIN, null, 0));
        assertEquals(5, plain.bends.get(0).times());
        QuillTest.Mill black = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        run(w, black, Glyph.TEMPERED, new Quill.Lang(k -> WritGrid.row(k) == 3 ? WritStone.BLACKSTONE : WritStone.PLAIN, null, 0));
        assertEquals(6, black.bends.get(0).times(), "IV counts as V");
    }

    @Test
    void bonusBeatsAddToTheCycle() {
        WritGrid w = QuillTest.grid(". . . .", ". . S .");
        Quill.Trace t = Quill.run(w, Map.of(), new QuillTest.Mill(), 0, 16, null, new Quill.Lang(k -> WritStone.PLAIN, "spatial", 4));
        assertEquals(20, t.beats());
    }
}
