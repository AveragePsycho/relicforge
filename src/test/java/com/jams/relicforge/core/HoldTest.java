package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.Hold;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Freezing quirks: each does its thing, and none of them can leave a Facsimile stuck. */
class HoldTest {
    private static Hold.Sense sense(double distance, boolean watched, boolean targetWatching, boolean moving, boolean hurt) {
        return new Hold.Sense(true, distance, true, watched, targetWatching, moving, hurt);
    }

    /** The longest run of held ticks over {@code ticks} ticks of the same sense. */
    private static int longestHold(Hold h, Hold.Sense s, int ticks) {
        int run = 0, most = 0;
        for (int t = 0; t < ticks; t++) {
            run = h.tick(s).hold() ? run + 1 : 0;
            most = Math.max(most, run);
        }
        return most;
    }

    @Test
    void unseenHoldsForAsLongAsItsWatchedAndRushesWhenNot() {
        Hold h = new Hold(List.of("unseen"), 1);
        assertEquals(1000, longestHold(h, sense(10, true, true, true, false), 1000), "a statue while watched, however long");
        Hold.Result r = h.tick(sense(10, false, false, true, false));
        assertFalse(r.hold());
        assertTrue(r.rush());
        assertEquals(Hold.Event.RELEASE, r.event());
        // Hurting it doesn't make it move while it's watched.
        assertTrue(h.tick(sense(10, true, true, true, true)).hold());
    }

    @Test
    void mirrorOnlyHoldsWhileYouStandStillAndNeverForLong() {
        Hold h = new Hold(List.of("mirror"), 2);
        assertEquals(0, longestHold(h, sense(10, false, true, true, false), 200), "you move, it moves");
        int run = 0, lurches = 0;
        for (int t = 0; t < 600; t++) {
            Hold.Result r = h.tick(sense(10, false, true, false, false));
            run = r.hold() ? run + 1 : 0;
            assertTrue(run <= Hold.MIRROR_MAX, "held " + run);
            if (r.event() == Hold.Event.LURCH) {
                lurches++;
                assertTrue(r.rush(), "it lurches at you");
            }
        }
        assertTrue(lurches >= 3, "lurches while you stand still: " + lurches);
        // Close up, it never waits.
        assertEquals(0, longestHold(new Hold(List.of("mirror"), 3), sense(2, false, true, false, false), 100));
    }

    @Test
    void stareStopsDeadThenRushesThenWaitsBeforeStaringAgain() {
        Hold h = new Hold(List.of("stare"), 4);
        Hold.Result first = h.tick(sense(12, false, false, true, false));
        assertTrue(first.hold());
        assertEquals(Hold.Event.STARE, first.event());
        int held = 1;
        Hold.Result r;
        while ((r = h.tick(sense(12, false, false, true, false))).hold()) held++;
        assertTrue(held >= Hold.STARE_MIN && held <= Hold.STARE_MIN + Hold.STARE_SPREAD, "stared " + held);
        assertTrue(r.rush());
        // No second stare until the cooldown has passed.
        assertEquals(0, longestHold(h, sense(12, false, false, true, false), Hold.STARE_COOLDOWN - 10));
    }

    @Test
    void hurtingAStarerBreaksTheStareAtOnce() {
        Hold h = new Hold(List.of("stare"), 5);
        h.tick(sense(12, false, false, true, false));
        assertTrue(h.tick(sense(12, false, false, true, false)).hold());
        Hold.Result r = h.tick(sense(12, false, false, true, true));
        assertFalse(r.hold());
        assertTrue(r.rush());
    }

    @Test
    void stalkerFreezesUnderYourEyesOnlyBrieflyAndCommitsInTheEnd() {
        Hold h = new Hold(List.of("stalker"), 6);
        int run = 0, slinks = 0;
        boolean committed = false;
        for (int t = 0; t < 1200 && !committed; t++) {
            Hold.Result r = h.tick(sense(14, false, true, true, false));
            run = r.hold() ? run + 1 : 0;
            assertTrue(run <= Hold.STALK_HOLD_MAX, "held " + run);
            if (r.event() == Hold.Event.SLINK) {
                slinks++;
                assertTrue(r.slinking());
            }
            if (r.event() == Hold.Event.SCREAM) {
                committed = true;
                assertTrue(r.rush());
            }
        }
        assertTrue(slinks > 0);
        assertTrue(committed && h.committed(), "it commits in the end");
        Hold hurt = new Hold(List.of("stalker"), 7);
        hurt.tick(sense(14, false, true, true, false));
        assertEquals(Hold.Event.SCREAM, hurt.tick(sense(14, false, true, true, true)).event(), "hurting it makes it commit");
    }

    @Test
    void everythingAtOnceStillNeverHoldsMoreThanTheCap() {
        for (long seed = 0; seed < 30; seed++) {
            Hold h = new Hold(List.of("stare", "mirror", "stalker"), seed);
            int most = longestHold(h, sense(12, false, true, false, false), 3000);
            assertTrue(most <= Hold.ANY_HOLD_MAX, "held " + most);
        }
    }

    @Test
    void withNothingToHuntOnlyEyesFreezeIt() {
        for (String q : new String[]{"stare", "mirror", "stalker", "mimic", "owl"}) {
            Hold h = new Hold(List.of(q), 8);
            for (int t = 0; t < 300; t++) {
                Hold.Result r = h.tick(Hold.Sense.NOTHING);
                assertFalse(r.hold() || r.rush(), q);
            }
        }
        Hold u = new Hold(List.of("unseen"), 9);
        assertTrue(u.tick(new Hold.Sense(false, Double.MAX_VALUE, false, true, false, false, false)).hold());
    }

    @Test
    void aCommittedStalkerStaysCommittedThroughAFightWithBreaksInSight() {
        Hold h = new Hold(List.of("stalker"), 10);
        h.tick(sense(14, false, true, true, false));
        h.tick(sense(14, false, true, true, true)); // hurt: commits
        assertTrue(h.committed());
        for (int round = 0; round < 20; round++) {
            for (int t = 0; t < 100; t++) h.tick(Hold.Sense.NOTHING);   // out of sight a while
            for (int t = 0; t < 40; t++) h.tick(sense(8, false, false, true, false));
        }
        assertTrue(h.committed(), "short losses don't add up to forgetting");
        for (int t = 0; t < Hold.FORGET + 100; t++) h.tick(Hold.Sense.NOTHING);
        assertFalse(h.committed(), "a long one does");
    }

    @Test
    void aPlayerWalkingInFitsAndStartsStillCountsAsMoving() {
        com.jams.relicforge.core.facsimile.Trail trail = new com.jams.relicforge.core.facsimile.Trail();
        double x = 0;
        int still = 0;
        for (int t = 0; t < 200; t++) {
            // News arrives every other tick, sometimes two ticks late: walking at a slow 0.1 block a tick.
            if (t % 2 == 0 || t % 7 == 0) x = t * 0.1;
            if (!trail.push(x, 64, 0)) still++;
        }
        assertEquals(0, still, "never mistaken for standing still");
        trail.clear();
        int moving = 0;
        for (int t = 0; t < 100; t++) if (trail.push(5, 64, 5) && t >= com.jams.relicforge.core.facsimile.Trail.TICKS) moving++;
        assertEquals(0, moving, "standing still is standing still");
        // A tiny shuffle on the spot is still standing still.
        trail.clear();
        moving = 0;
        for (int t = 0; t < 100; t++) if (trail.push(5 + 0.05 * Math.sin(t), 64, 5) && t >= com.jams.relicforge.core.facsimile.Trail.TICKS) moving++;
        assertEquals(0, moving);
    }

    @Test
    void unseenDropsItsActForGoodOnceWounded() {
        assertFalse(Hold.woundedPastUnseen(44, 44));
        assertFalse(Hold.woundedPastUnseen(33, 44), "exactly three quarters still keeps the act");
        assertTrue(Hold.woundedPastUnseen(32.9, 44));
        assertFalse(Hold.woundedPastUnseen(0, 0));

        Hold h = new Hold(List.of("unseen"), 11);
        assertTrue(h.tick(sense(10, true, true, true, false)).hold());
        assertTrue(h.breakUnseen());
        assertFalse(h.breakUnseen(), "only breaks once");
        Hold.Result r = h.tick(sense(10, true, true, true, true));
        assertFalse(r.hold(), "no longer a statue under your eyes");
        assertEquals(Hold.Event.RELEASE, r.event());
        assertEquals(0, longestHold(h, sense(10, true, true, true, false), 400));
        for (int t = 0; t < 100; t++) {
            assertFalse(h.tick(sense(10, false, false, true, false)).rush(), "no unseen rush either: it just fights");
        }
        // Saved and loaded, it stays broken.
        Hold back = new Hold(List.of("unseen"), 11);
        back.setUnseenBroken(h.unseenBroken());
        assertFalse(back.tick(sense(10, true, true, true, false)).hold());
        assertFalse(back.unseenActive());
    }

    @Test
    void droppingUnseenLeavesItsOtherQuirksAlone() {
        Hold h = new Hold(List.of("unseen", "stare"), 12);
        h.breakUnseen();
        Hold.Result first = h.tick(sense(12, true, false, true, false));
        assertTrue(first.hold(), "still stares");
        assertEquals(Hold.Event.STARE, first.event());
        Hold.Result r;
        int guard = 0;
        while ((r = h.tick(sense(12, true, false, true, false))).hold() && guard++ < 500) {}
        assertTrue(r.rush(), "and still rushes after a stare");
    }
}
