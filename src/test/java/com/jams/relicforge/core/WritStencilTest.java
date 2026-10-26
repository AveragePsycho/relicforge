package com.jams.relicforge.core;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneData;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritStencil;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Writ Stencil's palette: only glyphs its holder has cut, that read in this writ, that the frame can read. */
class WritStencilTest {
    @Test
    void thePaletteHoldsWhatYouveCutThatReadsHere() throws IOException {
        List<PoolLoader.RawFile> data = QuillTest.data();
        RuneBook runes = RuneData.load(data).book();
        WritBook book = WritBook.load(data).book();
        List<String> known = List.of("crush", "struck", "left", "is", "gate", "nonsense", "harvest");
        List<WritStencil.Entry> crude = WritStencil.palette(known, ModuleKind.CRUSH, Glyph.CRUDE, book, runes);
        assertEquals(List.of("crush", "left", "struck"), crude.stream().map(WritStencil.Entry::word).toList(),
                "seal first, then turns, then deeds; Is and Gate need a better frame, harvest isn't a Crusher's");
        List<String> resonant = WritStencil.palette(known, ModuleKind.CRUSH, Glyph.RESONANT, book, runes).stream().map(WritStencil.Entry::word).toList();
        assertTrue(resonant.containsAll(List.of("is", "gate")));
        for (WritStencil.Entry e : crude) assertEquals(e.word(), book.glyph(e.stroke(), ModuleKind.CRUSH, runes).word(), "a stamp reads as itself");
    }
}
