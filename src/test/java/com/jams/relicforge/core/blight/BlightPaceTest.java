package com.jams.relicforge.core.blight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The tone-down (blight/blight-tone-down-design.md, T1-T14 all A): calm by default, the old pace on request. */
class BlightPaceTest {
    private static final int CALM = BlightPace.CALM, STANDARD = BlightPace.STANDARD;

    @Test
    void calmSeedsOnlyRoundTheAwokenInTheOverworldAndRarely() {
        assertFalse(BlightPace.seedsRound(CALM, false), "a newcomer gets no Hives of their own");
        assertTrue(BlightPace.seedsRound(CALM, true));
        assertTrue(BlightPace.seedsRound(STANDARD, false), "the old pace: everyone once it's unlocked");
        assertFalse(BlightPace.ambientIn(CALM, false));
        assertTrue(BlightPace.ambientIn(CALM, true));
        assertTrue(BlightPace.ambientIn(STANDARD, false));
        assertEquals(HiveGrowth.SEED_CHANCE, BlightPace.seedChance(STANDARD));
        assertEquals(3, BlightPace.seedChance(STANDARD) / BlightPace.seedChance(CALM), 1e-9, "a third as often");
    }

    @Test
    void calmSeedsAsFarOutAsTheLoadedGroundAllows() {
        assertArrayEquals(new int[]{HiveGrowth.SEED_MIN, HiveGrowth.SEED_MAX}, BlightPace.seedRing(STANDARD, 10));
        int[] ten = BlightPace.seedRing(CALM, 10);
        assertTrue(ten[1] <= 10 * 16 - 12 && ten[1] > HiveGrowth.SEED_MAX, "inside view distance 10, past the old ring: " + ten[1]);
        assertTrue(ten[0] >= HiveGrowth.SEED_MIN && ten[0] < ten[1]);
        assertEquals(320, BlightPace.seedRing(CALM, 32)[1], "never past 320");
        int[] small = BlightPace.seedRing(CALM, 4);
        assertArrayEquals(new int[]{HiveGrowth.SEED_MIN, HiveGrowth.SEED_MAX}, small, "a tiny view distance keeps the old ring");
    }

    @Test
    void calmNeverEscalatesOnItsOwn() {
        assertFalse(BlightPace.neglectConverges(CALM));
        assertFalse(BlightPace.ascends(CALM));
        assertFalse(BlightPace.answersAtOnce(CALM), "the Hive Mind waits for its Summons to be struck");
        assertTrue(BlightPace.neglectConverges(STANDARD) && BlightPace.ascends(STANDARD) && BlightPace.answersAtOnce(STANDARD));
    }

    @Test
    void onlyAWoundedHiveBudsOrTakesVillages() {
        assertFalse(BlightPace.spreads(CALM, 0, 0), "left alone, never");
        assertTrue(BlightPace.spreads(CALM, 500, 0), "wounded and left standing, it buds");
        assertFalse(BlightPace.spreads(CALM, 500, 900), "once a wound");
        assertTrue(BlightPace.spreads(CALM, 1200, 900), "wounded again");
        assertTrue(BlightPace.spreads(STANDARD, 0, 0));
        assertFalse(BlightPace.takesVillages(CALM, 0));
        assertTrue(BlightPace.takesVillages(CALM, 5));
        assertTrue(BlightPace.takesVillages(STANDARD, 0));
    }

    @Test
    void fewerCreaturesCatchIt() {
        assertTrue(BlightPace.catchShare(CALM) < 1);
        assertEquals(1, BlightPace.catchShare(STANDARD));
        assertTrue(BlightPace.induction(CALM) > BlightPace.induction(STANDARD));
        assertTrue(BlightPace.CROWD_CAP < 40 && BlightPace.HELD_CAP < 60);
    }
}
