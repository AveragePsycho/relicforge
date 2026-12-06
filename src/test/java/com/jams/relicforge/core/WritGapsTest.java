package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritStone;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The writ language's last quirks (Jams 2026-12-06): quartz and amethyst stone, the Corrosive and Verdant dialects. */
class WritGapsTest {
    static final WritGrid SORTER = QuillTest.grid(
            ". . . . II . . . .",
            ". . . . G  . . . .",
            ". . . . 2  . . . .",
            ". . . . o  1 G I E",
            ". . . . ?  . . . .",
            ". . . . T  . . . .",
            ". . . . S  . . . .");

    @Test
    void quartzAsksForTheVeryItemOnTheShelf() {
        QuillTest.Mill iron = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        iron.shelf.push(new QuillTest.Hand("raw_iron", "ore", 1));
        QuillLangTest.run(SORTER, iron, Glyph.TEMPERED, QuillLangTest.on(WritStone.QUARTZ, null));
        assertNotNull(iron.out.get(1), "the iron on the Shelf: sorted right");
        QuillTest.Mill gold = new QuillTest.Mill().feed("raw_gold", "ore", 8);
        gold.shelf.push(new QuillTest.Hand("raw_iron", "ore", 1));
        QuillLangTest.run(SORTER, gold, Glyph.TEMPERED, QuillLangTest.on(WritStone.QUARTZ, null));
        assertNull(gold.out.get(1), "gold is ore, but not the iron on the Shelf");
        QuillTest.Mill bare = new QuillTest.Mill().feed("raw_gold", "ore", 8);
        QuillLangTest.run(SORTER, bare, Glyph.TEMPERED, QuillLangTest.on(WritStone.QUARTZ, null));
        assertNotNull(bare.out.get(1), "with nothing on the Shelf it reads the kind as anywhere");
    }

    @Test
    void amethystEchoesADeedAndARingToTheNearestSameGlyph() {
        WritGrid w = QuillTest.grid(
                ". . G . 1",
                ". . 1 . .",
                ". . T . .",
                ". . S . .");
        QuillTest.Mill plain = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        QuillLangTest.run(w, plain, Glyph.CRUDE, Quill.Lang.PLAIN);
        assertEquals(1, plain.bends.size());
        QuillTest.Mill echo = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        QuillLangTest.run(w, echo, Glyph.CRUDE, QuillLangTest.on(WritStone.AMETHYST, null));
        assertEquals(2, echo.bends.size(), "the deed at the top right works the hand once more");
        WritGrid r = QuillTest.grid(
                ". . . R",
                ". . R .",
                ". . S .");
        QuillTest.Mill rings = new QuillTest.Mill();
        rings.gauge = 9;
        QuillLangTest.run(r, rings, Glyph.TEMPERED, QuillLangTest.on(WritStone.AMETHYST, null));
        assertTrue(rings.rings.containsKey(WritGrid.key(3, 0)), "the other Ring rings too");
        assertTrue(rings.rings.containsKey(WritGrid.key(2, 1)));
    }

    @Test
    void aCorrosiveWritReadsAMirroredIsAsIsNot() {
        Map<Long, Glyph> glyphs = new HashMap<>(SORTER.glyphs());
        long is = WritGrid.key(4, 4);
        glyphs.put(is, new Glyph(Glyph.Op.IS, 1, null, Glyph.TEMPERED, "is"));
        WritGrid mirrored = new WritGrid(SORTER.cells(), glyphs, SORTER.seal());
        QuillTest.Mill plain = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        QuillLangTest.run(mirrored, plain, Glyph.TEMPERED, Quill.Lang.PLAIN);
        assertNotNull(plain.out.get(1), "anywhere else a mirrored Is is an Is: ore goes right");
        QuillTest.Mill corrosive = new QuillTest.Mill().feed("raw_iron", "ore", 8);
        QuillLangTest.run(mirrored, corrosive, Glyph.TEMPERED, QuillLangTest.on(WritStone.PLAIN, "corrosive"));
        assertNull(corrosive.out.get(1), "in a Corrosive writ it means is not: ore goes on up");
    }

    @Test
    void anIsCutMirroredReadsAsAnIs() throws Exception {
        List<PoolLoader.RawFile> files = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) files.add(new PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runes = com.jams.relicforge.core.rune.RuneData.load(files).book();
        WritBook book = WritBook.load(files).book();
        Glyph plain = book.glyph(Stroke.draw("qdwq", new Hex(0, 0), 0), ModuleKind.CRUSH, runes);
        Glyph mirrored = book.glyph(Stroke.draw("eawe", new Hex(0, 0), 0), ModuleKind.CRUSH, runes);
        assertEquals(Glyph.Op.IS, plain.op());
        assertEquals(0, plain.arg());
        assertNotNull(mirrored);
        assertEquals(Glyph.Op.IS, mirrored.op());
        assertEquals(1, mirrored.arg());
    }
}
