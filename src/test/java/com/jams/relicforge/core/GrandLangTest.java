package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.GrandLang;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritLattice;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** A grand work's writ in the writ language: Calls run folios and come back; the countersign, the words, the folios. */
class GrandLangTest {
    /**
     * A grid, one row per string: S seal, F a Folio glyph, C a Call, I to VI numerals, E End, &gt; Right, &lt; Left,
     * DR Draw, PR Press, FD Feed,
     * a lower-case word a grand word (spoken by being stepped on), . an empty cell.
     */
    static WritGrid grid(boolean crown, String... rows) {
        Map<Long, Glyph> glyphs = new HashMap<>();
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        WritLattice.Spot key = null;
        for (int r = 0; r < rows.length; r++) {
            String[] t = rows[r].trim().split("\\s+");
            for (int c = 0; c < t.length; c++) {
                wall.add(new WritLattice.Spot(Math.floorDiv(c, 2), Math.floorDiv(r, 2)));
                String x = t[c];
                Glyph g = switch (x) {
                    case "." -> null;
                    case "S" -> new Glyph(Glyph.Op.SEAL, 0, null, 0, "gatehouse");
                    case "F" -> new Glyph(Glyph.Op.FOLIO, 0, null, Glyph.GRAND, "folio");
                    case "C" -> new Glyph(Glyph.Op.CALL, 0, null, Glyph.GRAND, "call");
                    case "E" -> new Glyph(Glyph.Op.END, 0, null, 0, "end");
                    case ">" -> new Glyph(Glyph.Op.RIGHT, 0, null, 0, "right");
                    case "<" -> new Glyph(Glyph.Op.LEFT, 0, null, 0, "left");
                    case "DR" -> new Glyph(Glyph.Op.DRAW, 0, null, Glyph.TEMPERED, "draw");
                    case "PR" -> new Glyph(Glyph.Op.PRESS, 0, null, Glyph.TEMPERED, "press");
                    case "FD" -> new Glyph(Glyph.Op.FEED, 0, null, Glyph.GRAND, "feed");
                    case "I", "II", "III", "IV", "V", "VI" -> new Glyph(Glyph.Op.NUM, List.of("I", "II", "III", "IV", "V", "VI").indexOf(x) + 1, null, 1, "num");
                    default -> new Glyph(Glyph.Op.WORD, 0, null, 0, x);
                };
                if (g == null) continue;
                glyphs.put(WritGrid.key(c, r), g);
                if (g.op() == Glyph.Op.SEAL) key = new WritLattice.Spot(Math.floorDiv(c, 2), Math.floorDiv(r, 2));
            }
        }
        return crown ? WritGrid.of(wall, glyphs, key) : GrandLang.folio(wall, glyphs);
    }

    static final List<String> SIGN = List.of("el_fire", "rank_rare", "casting");

    // The crown speaks its countersign and two words, calls folio I, then ends.
    static final WritGrid CROWN = grid(true,
            ".  E",
            ".  I",
            ".  C",
            ".  push",
            ".  latch",
            ".  casting",
            ".  rank_rare",
            ".  el_fire",
            ".  S");
    // Folio I: its numeral above the Folio glyph, a Draw, a word, and a Feed.
    static final WritGrid FOLIO = grid(false,
            ".  .",
            ".  FD",
            ".  signal",
            ".  DR",
            ".  I",
            ".  F");

    @Test
    void aCallRunsTheFolioAndComesBackToTheCellAfterIt() {
        assertEquals(1, GrandLang.numeral(FOLIO));
        Quill.Trace t = Quill.run(CROWN, Map.of(1, FOLIO), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        assertNull(t.error());
        assertEquals("end", t.ended(), "back on the crown, it reaches its End");
        assertTrue(t.steps().stream().anyMatch(s -> s.writ() == 1 && "signal".equals(s.word())));
        assertEquals(List.of(0, 1), GrandLang.reached(t, Map.of(1, FOLIO)));
        GrandLang.Verdict v = GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of("push", "latch"), List.of("signal")), Set.of());
        assertTrue(v.whole(), v.toString());
    }

    @Test
    void whatItLacksIsNamedButALostWordIsnt() {
        Quill.Trace t = Quill.run(CROWN, Map.of(1, FOLIO), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        assertEquals(new GrandLang.Verdict(false, "missing", "ferry", 1),
                GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of("push"), List.of("ferry")), Set.of()));
        assertEquals(new GrandLang.Verdict(false, "lost", null, 1),
                GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of("push"), List.of("ferry")), Set.of("ferry")));
        assertEquals(new GrandLang.Verdict(false, "uncalled", null, 2),
                GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of("push"), List.of("signal"), List.of("widen")), Set.of()));
        assertEquals("no_relic", GrandLang.check(t, Map.of(1, FOLIO), null, List.of(List.of()), Set.of()).problem());
    }

    @Test
    void theCountersignMustComeBeforeTheFirstCall() {
        WritGrid late = grid(true,
                ".  E",
                ".  casting",
                ".  I",
                ".  C",
                ".  rank_rare",
                ".  el_fire",
                ".  S");
        Quill.Trace t = Quill.run(late, Map.of(1, FOLIO), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        assertEquals(new GrandLang.Verdict(false, "countersign", "casting", 0), GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of()), Set.of()));
    }

    @Test
    void aCallToNoFolioGoesWrong() {
        WritGrid crown = grid(true,
                ".  E",
                ".  III",
                ".  C",
                ".  S");
        Quill.Trace t = Quill.run(crown, Map.of(1, FOLIO), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        assertEquals("no_folio", t.error());
        assertEquals("error", GrandLang.check(t, Map.of(1, FOLIO), SIGN, List.of(List.of()), Set.of()).problem());
    }
}
