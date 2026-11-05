package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Carrier;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.InvestigationClock;
import com.jams.relicforge.core.secret.Script;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 3: a world's secret rolls solvable, the right size, the same every time; the shared-hours clock. */
class SecretWebTest {
    @Test
    void wordsFillTheScript() {
        assertEquals(HouseScript.COUNT, Word.values().length, "one word per glyph");
        Script s = Script.roll(42);
        Set<Integer> used = new HashSet<>();
        for (Word w : Word.values()) {
            assertTrue(used.add(s.glyph(w)));
            assertEquals(w, s.word(s.glyph(w)));
        }
        assertNotEquals(Script.roll(42).glyph(Word.DOOR) * 1000 + Script.roll(42).glyph(Word.THREE),
                Script.roll(43).glyph(Word.DOOR) * 1000 + Script.roll(43).glyph(Word.THREE), "rolled per world (this pair of seeds)");
    }

    @Test
    void everyTemplateHasRoomForFourClues() {
        for (FactKind k : FactKind.values()) assertTrue(k.carriers.length >= 4, k + " needs four carriers");
        for (SealKind k : SealKind.values()) {
            assertTrue(k.minFacts >= 1 && k.maxFacts >= k.minFacts, k.name());
            if (k.main) for (FactKind f : k.facts) assertTrue(f.layer <= 2, k + ": the main path only needs layers 1-2");
        }
    }

    @Test
    void thousandsOfSeedsRollSolvable() {
        int rerolls = 0;
        for (Tuning t : Tuning.values()) {
            for (long seed = 0; seed < 1500; seed++) {
                SecretWeb w = SecretWeb.roll(seed * 7919 + t.ordinal(), t);
                assertTrue(w.valid());
                int vaults = com.jams.relicforge.core.withheld.Suite.BUILT.size();
                assertEquals(SecretWeb.SEALS + SecretWeb.CELLS + vaults, w.seals.size());
                int cell = w.seals.size() - 1 - vaults;
                assertEquals(SealKind.HIVE_CELL, w.seals.get(cell).kind(), "the Hive cell's seal comes after the roll, before the Vaults'");
                int cellFacts = 0;
                for (int i = cell; i < w.seals.size(); i++) cellFacts += w.seals.get(i).facts().length;
                assertTrue(w.facts.size() - cellFacts >= SecretWeb.MIN_FACTS && w.facts.size() - cellFacts <= SecretWeb.MAX_FACTS, "facts " + w.facts.size());
                assertTrue(w.solve().all());
                for (SecretWeb.Fact f : w.facts) {
                    assertEquals(t.clues, f.clues().length);
                    EnumSet<Carrier> kinds = EnumSet.noneOf(Carrier.class);
                    for (int c : f.clues()) kinds.add(w.clues.get(c).carrier());
                    assertTrue(kinds.size() >= 2, "two kinds of carrier");
                }
                rerolls += w.rerolls;
            }
        }
        assertTrue(rerolls < 6000 * 4, "the roll should rarely fail the solver: " + rerolls);
    }

    @Test
    void sameSeedSameSecret() {
        SecretWeb a = SecretWeb.roll(99, Tuning.STANDARD), b = SecretWeb.roll(99, Tuning.STANDARD);
        assertEquals(a.describe(), b.describe());
        assertNotEquals(a.describe(), SecretWeb.roll(100, Tuning.STANDARD).describe());
    }

    @Test
    void anyTwoCluesShowTheWholeFactAndOneNever() {
        for (Tuning t : new Tuning[] {Tuning.GENTLE, Tuning.STANDARD, Tuning.CRYPTIC}) {
            SecretWeb w = SecretWeb.roll(5, t);
            for (SecretWeb.Fact f : w.facts) {
                int n = f.clues().length, len = f.line().length;
                for (int i = 0; i < n; i++) {
                    SecretWeb.Clue a = w.clues.get(f.clues()[i]);
                    boolean hidesSome = false;
                    for (int tk = 0; tk < len; tk++) hidesSome |= !w.shows(a, tk);
                    if (len >= n) assertTrue(hidesSome, "one clue alone never shows all of " + f.kind());
                    for (int j = i + 1; j < n; j++) {
                        SecretWeb.Clue b = w.clues.get(f.clues()[j]);
                        for (int tk = 0; tk < len; tk++) assertTrue(w.shows(a, tk) || w.shows(b, tk));
                    }
                }
            }
        }
    }

    @Test
    void cluesWriteTheirFactInTheWorldsScript() {
        SecretWeb w = SecretWeb.roll(11, Tuning.STANDARD);
        SecretWeb.Clue c = w.clues.get(0);
        int[] g = w.glyphs(c), line = w.facts.get(c.fact()).line();
        for (int t = 0; t < line.length; t++) {
            if (g[t] < 0) continue;
            if (FactKind.raw(line[t])) assertEquals(line[t] - FactKind.RAW, g[t]);
            else assertEquals(Word.values()[line[t]], w.script.word(g[t]));
        }
    }

    @Test
    void clockCapsADayAndNeedsBreadth() {
        InvestigationClock c = new InvestigationClock();
        UUID a = new UUID(0, 1), b = new UUID(0, 2), d = new UUID(0, 3), visitor = new UUID(0, 4);
        c.add(b, InvestigationClock.ROSTER_MIN, 100);
        c.add(d, InvestigationClock.ROSTER_MIN, 100);
        c.mainOpened();
        assertEquals(InvestigationClock.DAY_CAP, c.add(a, 12 * 72000L, 100), "one night owl counts three hours");
        assertEquals(0, c.add(a, 72000L, 100));
        assertEquals(72000L, c.add(a, 72000L, 101), "a new day counts again");
        c.add(b, 1000, 101);
        c.add(d, 1000, 101);
        c.add(visitor, 12000, 101);
        assertEquals(3, c.roster(101), "a ten-minute visitor isn't on the roster");
        assertEquals(1, c.contributors(101));
        assertFalse(c.breadth(101), "one of three isn't half");
        c.add(b, 72000L, 101);
        assertTrue(c.breadth(101));
        c.mainOpened();
        assertFalse(c.breadth(101));
        assertEquals(1, c.roster(200) , "nobody seen lately: a roster of one");
        assertEquals(1, InvestigationClock.quorum(2));
        assertEquals(2, InvestigationClock.quorum(5));
        assertEquals(3, InvestigationClock.quorum(9));
    }

    @Test
    void tuningRule() {
        assertEquals(Tuning.STANDARD, Tuning.of(2));
        assertEquals(Tuning.STANDARD, Tuning.of(17));
        assertEquals(4, Tuning.of(1).clues);
        assertArrayEquals(new int[] {Tuning.NEEDED}, new int[] {2});
    }
}
