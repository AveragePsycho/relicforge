package com.jams.relicforge.core;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Leveling;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SeedsAndLevelingTest {

    @Test
    void unorderedCombinationIgnoresOrder() {
        assertEquals(Seeds.combineUnordered(1, 2, 3), Seeds.combineUnordered(3, 1, 2));
        assertNotEquals(Seeds.combineUnordered(1, 2, 3), Seeds.combineUnordered(1, 2, 4));
        // multiset, not set: duplicates matter
        assertNotEquals(Seeds.combineUnordered(1, 1, 2), Seeds.combineUnordered(1, 2, 2));
    }

    @Test
    void stringSeedsAreStableAcrossRuns() {
        // Frozen values. If these change, every existing relic in every world changes: don't.
        assertEquals(GOLDEN_ZOMBIE, Seeds.ofString("minecraft:zombie"));
        assertEquals(GOLDEN_RANDOM, new SeededRandom(42).nextLong());
    }

    @Test
    void forkDoesNotAdvanceParent() {
        SeededRandom a = new SeededRandom(7);
        SeededRandom b = new SeededRandom(7);
        a.fork("anything").nextLong();
        assertEquals(a.nextLong(), b.nextLong());
    }

    @Test
    void weightedPickNeverChoosesZeroWeight() {
        SeededRandom r = new SeededRandom(1);
        for (int i = 0; i < 1000; i++) {
            assertEquals("b", r.pickWeighted(List.of("a", "b", "c"), s -> s.equals("b") ? 5 : 0));
        }
        assertNull(r.pickWeighted(List.of("a"), s -> 0));
    }

    @Test
    void sacrificeCostsFollowTheBook() {
        assertEquals(5, Leveling.sacrificesToAdvance(1));
        assertEquals(5, Leveling.sacrificesToAdvance(4));
        assertEquals(10, Leveling.sacrificesToAdvance(5));
        assertEquals(10, Leveling.sacrificesToAdvance(9));
        assertEquals(20, Leveling.sacrificesToAdvance(10));
        assertEquals(20, Leveling.sacrificesToAdvance(30));
    }

    @Test
    void fusedLevelIsFlooredAverage() {
        assertEquals(3, Leveling.fusedLevel(List.of(5, 1)));   // the wiki's own example
        assertEquals(2, Leveling.fusedLevel(List.of(4, 1)));   // Bleach Bolt -> Bleach Blaze, 4 -> 2
        assertEquals(1, Leveling.fusedLevel(List.of(2, 1)));   // Bleach Blaze -> Drain-O Bolt, -> 1
        assertEquals(1, Leveling.fusedLevel(List.of(1, 1, 1)));
    }

    static final long GOLDEN_ZOMBIE = 4251297033533357991L;
    static final long GOLDEN_RANDOM = -4767286540954276203L;
}
