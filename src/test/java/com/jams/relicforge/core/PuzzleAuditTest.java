package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The puzzle audit (rf675): what each solve asks for, and nothing it doesn't check. */
class PuzzleAuditTest {
    @Test
    void notTellsOpenEveryOtherMoveForHalf() {
        SealRules.Weakness plain = new SealRules.Weakness("lobby", 1, 6, false);
        assertEquals(6, plain.opens(1, 4));
        assertEquals(0, plain.opens(2, 4));
        SealRules.Weakness not = new SealRules.Weakness("lobby", 1, 6, true);
        assertEquals(0, not.opens(1, 4));
        assertEquals(3, not.opens(0, 4));
        assertEquals(3, not.opens(3, 4));
        // Counted round the Head's own moves.
        assertEquals(6, new SealRules.Weakness("lobby", 3, 6, false).opens(0, 3));
        assertEquals(0, plain.opens(0, 0));
    }

    @Test
    void silentTokensNeverShow() {
        for (long seed = 0; seed < 40; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.STANDARD);
            for (SecretWeb.Clue c : w.clues) {
                SecretWeb.Fact f = w.facts.get(c.fact());
                int silent = 0;
                for (int t = 0; t < f.line().length; t++) if (f.kind().silent(t)) silent++;
                assertEquals(f.line().length - silent, w.glyphs(c).length);
                assertEquals(f.line().length - silent, w.written(f).length);
            }
        }
        assertTrue(FactKind.RITE.silent(1));
        assertTrue(FactKind.BREW_ORDER.silent(3) && FactKind.BREW_ORDER.silent(4) && !FactKind.BREW_ORDER.silent(2));
        assertTrue(FactKind.PLACE.silent(3));
        assertFalse(FactKind.NAME.silent(0));
    }

    @Test
    void bellRitesRollWhereThereAreBells() {
        Set<Integer> bells = Set.of(Word.LOBBY.ordinal(), Word.HOTEL.ordinal(), Word.SCHOOL.ordinal());
        int seen = 0;
        for (long seed = 0; seed < 200; seed++)
            for (SecretWeb.Fact f : SecretWeb.roll(seed, Tuning.STANDARD).facts)
                if (f.kind() == FactKind.RITE && f.line()[0] == Word.RING.ordinal()) {
                    assertTrue(bells.contains(f.line()[2]), "ring rite in " + Word.values()[f.line()[2]]);
                    seen++;
                }
        assertTrue(seen > 0);
    }

    @Test
    void liftCallsAreCalledNotKeyed() {
        assertTrue(ActRules.act(FactKind.LIFT_CALL));
        assertFalse(SealRules.typed(FactKind.LIFT_CALL));
        int[] line = {Word.HOTEL.ordinal(), Word.UP.ordinal(), Word.THREE.ordinal(), Word.ZERO.ordinal(), Word.SEVEN.ordinal()};
        int[] called = {Word.UP.ordinal(), Word.THREE.ordinal(), Word.ZERO.ordinal(), Word.SEVEN.ordinal()};
        assertTrue(ActRules.liftCall(line, "hotel", called));
        assertFalse(ActRules.liftCall(line, "lobby", called));
        assertFalse(ActRules.liftCall(line, "hotel", new int[] {Word.DOWN.ordinal(), Word.THREE.ordinal(), Word.ZERO.ordinal(), Word.SEVEN.ordinal()}));
        assertFalse(ActRules.liftCall(line, "hotel", new int[] {Word.UP.ordinal(), Word.THREE.ordinal()}));
    }

    @Test
    void houseFontCharsRoundTrip() {
        String s = HouseScript.chars(0, 39) + " Ironbrand";
        assertEquals(2, HouseScript.leading(s));
        assertEquals(0, HouseScript.leading("Ironbrand"));
    }

    @Test
    void knocksAndRhythmsAreLonger() {
        int seen = 0;
        for (long seed = 0; seed < 120; seed++)
            for (SecretWeb.Fact f : SecretWeb.roll(seed, Tuning.STANDARD).facts) {
                int n = SealRules.knocks(f).length;
                if (f.kind() == FactKind.KNOCK_PATTERN) {
                    assertTrue(n >= FactKind.KNOCK_GROUPS_MIN && n <= FactKind.KNOCK_GROUPS_MAX, "knock groups " + n);
                    for (int k : SealRules.knocks(f)) assertTrue(k >= 1 && k <= 4);
                    seen++;
                } else if (f.kind() == FactKind.FORGE_SEQUENCE) {
                    assertTrue(n >= FactKind.FORGE_BLOWS_MIN && n <= FactKind.FORGE_BLOWS_MAX, "blows " + n);
                    for (int k : SealRules.knocks(f)) assertTrue(k >= 1 && k <= 3);
                    seen++;
                }
            }
        assertTrue(seen > 20);
    }

    @Test
    void lengtheningLeavesTheRestOfTheWebAlone() {
        // Other kinds come back untouched, so every other Fact keeps its line.
        int[] line = {1, 2, 3};
        assertSame(line, FactKind.lengthen(FactKind.NAME, line, 5));
        assertArrayEquals(FactKind.lengthen(FactKind.FORGE_SEQUENCE, new int[] {1, 2, 3, 1}, 9),
                FactKind.lengthen(FactKind.FORGE_SEQUENCE, new int[] {1, 2, 3, 1}, 9));
    }

    @Test
    void canonBooksHoldSeveralPowers() {
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) ids.add("power_" + i);
        int[] first = {1, 2, 3, 1, 2, 3, 1};
        for (int roll = 0; roll < 30; roll++) {
            var book = com.jams.relicforge.core.secret.DeepRules.canonBook(ids, roll, 3, first);
            assertEquals(com.jams.relicforge.core.secret.DeepRules.CANON_POWERS, book.size());
            assertArrayEquals(first, book.get(0).blows());
            assertEquals(com.jams.relicforge.core.secret.DeepRules.canon(ids, roll, 3), book.get(0).payload());
            Set<String> powers = new java.util.HashSet<>();
            for (int i = 0; i < book.size(); i++) {
                assertTrue(powers.add(book.get(i).payload()));
                assertEquals(i, com.jams.relicforge.core.secret.DeepRules.page(book, book.get(i).blows()));
                if (i > 0) assertTrue(book.get(i).blows().length >= FactKind.FORGE_BLOWS_MIN);
            }
            java.util.List<String> shuffled = new java.util.ArrayList<>(ids);
            java.util.Collections.reverse(shuffled);
            assertEquals(book.get(5).payload(), com.jams.relicforge.core.secret.DeepRules.canonBook(shuffled, roll, 3, first).get(5).payload());
        }
        assertEquals(2, com.jams.relicforge.core.secret.DeepRules.canonBook(java.util.List.of("a", "b"), 1, 1, first).size());
    }
}
