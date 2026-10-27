package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.GrandLang;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritGrid;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Folios as a grand writ's condensers (design automation/writ-language, writ logic step 5). */
class WritFeedTest {
    static final List<List<String>> WANTED = List.of(List.of("push", "latch"), List.of("signal"));

    static Quill.Trace run(WritGrid folio) {
        return Quill.run(GrandLangTest.CROWN, Map.of(1, folio), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
    }

    @Test
    void aFolioThatNeverFeedsTheWorkLeavesTheWritUnheld() {
        WritGrid dry = GrandLangTest.grid(false, ".  .", ".  signal", ".  I", ".  F");
        assertEquals(new GrandLang.Verdict(false, "unfed", null, 1), GrandLang.check(run(dry), Map.of(1, dry), GrandLangTest.SIGN, WANTED, Set.of()));
        // A Feed with no flask in hand feeds nothing.
        WritGrid empty = GrandLangTest.grid(false, ".  .", ".  FD", ".  signal", ".  I", ".  F");
        Quill.Trace t = run(empty);
        assertTrue(t.steps().stream().anyMatch(s -> s.op() == Glyph.Op.FEED && "no_flask".equals(s.note())));
        assertEquals("unfed", GrandLang.check(t, Map.of(1, empty), GrandLangTest.SIGN, WANTED, Set.of()).problem());
        // Drawn and fed, it holds, at grade 0.
        Quill.Trace fed = run(GrandLangTest.FOLIO);
        assertTrue(GrandLang.check(fed, Map.of(1, GrandLangTest.FOLIO), GrandLangTest.SIGN, WANTED, Set.of()).whole());
        assertEquals(0, GrandLang.grade(fed, Map.of(1, GrandLangTest.FOLIO), 1), 1e-9);
    }

    /** A folio that presses all four grades in a straight run up its wall, then Feeds. */
    static WritGrid tall() {
        java.util.List<String> rows = new java.util.ArrayList<>();
        rows.add(".  .");
        rows.add(".  FD");
        rows.add(".  signal");
        for (int g = 4; g >= 1; g--) {
            rows.add(".  PR");
            for (int i = 0; i < 3 * g; i++) rows.add(".  .");
        }
        rows.add(".  DR");
        rows.add(".  I");
        rows.add(".  F");
        return GrandLangTest.grid(false, rows.toArray(String[]::new));
    }

    @Test
    void aFolioPressesToGradeFourAndTheWorkPaysSixtyPerCentOfItsUpkeep() {
        WritGrid folio = tall();
        Quill.Trace t = run(folio);
        assertTrue(GrandLang.check(t, Map.of(1, folio), GrandLangTest.SIGN, WANTED, Set.of()).whole());
        assertEquals(4, GrandLang.grade(t, Map.of(1, folio), 1), 1e-9);
        assertEquals(0.6, GrandRules.fed(4), 1e-9);
        assertEquals(0.6, GrandRules.fed(9), 1e-9, "never cheaper than 60%");
        assertEquals(0.8, GrandRules.fed(2), 1e-9);
        assertEquals(1, GrandRules.fed(0), 1e-9);
        // A second, unfed-to-grade folio halves the average.
        assertEquals(2, GrandLang.grade(t, Map.of(1, folio), 2), 1e-9);
    }

    @Test
    void theCrownPressesNoRicherThanGradeThreeAndAFolioStartsWithItsOwnFlask() {
        java.util.List<String> rows = new java.util.ArrayList<>(List.of(".  E", ".  I", ".  C", ".  PR"));
        for (int g = 4; g >= 1; g--) {
            if (g < 4) rows.add(".  PR");
            for (int i = 0; i < 3 * g; i++) rows.add(".  .");
        }
        rows.addAll(List.of(".  DR", ".  push", ".  latch", ".  casting", ".  rank_rare", ".  el_fire", ".  S"));
        WritGrid crown = GrandLangTest.grid(true, rows.toArray(String[]::new));
        WritGrid feedOnly = GrandLangTest.grid(false, ".  .", ".  FD", ".  signal", ".  I", ".  F");
        Quill.Trace t = Quill.run(crown, Map.of(1, feedOnly), GrandLang.DRY, Glyph.GRAND, GrandLang.BEATS, null);
        Quill.Step full = null;
        for (Quill.Step s : t.steps()) if (s.writ() == 0 && s.op() == Glyph.Op.PRESS) full = s;
        assertEquals("pressed_full", full.note());
        assertEquals(Glyph.CROWN_GRADE, full.grade());
        Quill.Step feed = null;
        for (Quill.Step s : t.steps()) if (s.op() == Glyph.Op.FEED) feed = s;
        assertEquals("no_flask", feed.note(), "the crown's flask stays on the crown");
    }

    @Test
    void grandWorksCostAFifthMore() {
        assertEquals(2400, GrandRules.wake(ModuleKind.GATEHOUSE), 1e-9);
        assertEquals(18, GrandRules.BREACH_UPKEEP, 1e-9);
        assertEquals(12 + 1.2, GrandRules.scryCost(500), 1e-9);
        assertEquals(1.2 * 2 * 2 * 16 / 8.0, GrandRules.quickUpkeep(2, 16), 1e-9);
    }
}
