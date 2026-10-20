package com.jams.relicforge.core.archivist.inside.guardian;

import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;
import org.junit.jupiter.api.Test;

import static com.jams.relicforge.core.archivist.inside.guardian.PhagocyteMoves.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Phagocyte's moves: telegraphed, fair, its iris the opening, its nucleus a way out. */
class PhagocyteMovesTest {
    @Test
    void everyAttackIsTelegraphedAndFair() {
        assertTrue(ROLL_UP_T >= 15 && SLAM_UP_T >= 15 && LUNGE_T >= 15, "wind-ups of at least 15 ticks");
        for (float hit : new float[] {ROLL_HIT, SLAM_HIT, SPIT_HIT}) assertTrue(hit >= 4 && hit <= 10, "a blow hurts 4-10: " + hit);
        assertTrue(slamHurt(SLAM_R) >= 4, "even the shockwave's edge is a real blow");
        assertTrue(DIGEST > 0 && DIGEST < 4, "digesting is slow");
        assertTrue(HOLD_T <= 200, "it never holds anyone longer than ten seconds");
    }

    @Test
    void theSlamFadesWithDistanceAndEndsAtItsEdge() {
        assertEquals(SLAM_HIT, slamHurt(0), 1e-6);
        float last = Float.MAX_VALUE;
        for (double d = 0; d <= SLAM_R; d += 0.5) {
            float h = slamHurt(d);
            assertTrue(h <= last && h > 0);
            last = h;
        }
        assertEquals(0, slamHurt(SLAM_R + 0.01), 1e-6);
    }

    @Test
    void itsIrisIsTheOpening() {
        float shut = taken(10, false, true), shutBack = taken(10, false, false), open = taken(10, true, true), side = taken(10, true, false);
        assertEquals(10, open, 1e-6, "open, on its iris: full");
        assertTrue(shut <= 1.5f && shutBack == shut, "shut, a small share wherever it lands");
        assertTrue(side > shut && side < open);
        assertTrue(front(1) && !front(0) && !front(-1));
        assertTrue(IRIS_T >= 60 && IRIS_T <= 80);
    }

    @Test
    void healthScalesWithPlayersOnTheRing() {
        assertEquals(BASE_HEALTH, health(1), 1e-3);
        assertEquals(BASE_HEALTH, health(0), 1e-3);
        assertEquals(BASE_HEALTH * 1.5f, health(2), 1e-3);
        assertEquals(BASE_HEALTH * 2.5f, health(4), 1e-3);
        assertTrue(health(100) <= health(8));
    }

    @Test
    void picksByRangeAndSlamsOftenEnough() {
        // close and owed a slam: a slam, whatever the roll
        for (double r = 0; r < 1; r += 0.1) assertEquals(SLAM_UP, pick(4, r, true, SLAMS_EVERY));
        // close, may swallow, low roll: a lunge
        assertEquals(LUNGE, pick(4, 0.1, true, 0));
        assertEquals(SLAM_UP, pick(4, 0.1, false, 0));
        // far: a roll, or it drifts closer
        assertEquals(ROLL_UP, pick(15, 0.2, true, 5));
        assertEquals(-1, pick(15, 0.9, true, 5));
        // out of lunge reach, it never lunges
        for (double r = 0; r < 1; r += 0.05) assertTrue(pick(LUNGE_FROM + 0.5, r, true, 0) != LUNGE);
    }

    @Test
    void rollsStopAtTheArenasEdge() {
        double home = 100, arena = 22, half = 2.75;
        assertEquals(1, rollDir(5));
        assertEquals(-1, rollDir(-5));
        assertEquals(1, rollDir(0));
        assertFalse(atEdge(home, 1, home, arena, half));
        assertTrue(atEdge(home + arena - half, 1, home, arena, half));
        assertTrue(atEdge(home - arena + half, -1, home, arena, half));
        assertFalse(atEdge(home - arena + half, 1, home, arena, half), "the far edge is behind it");
        assertTrue(roomToRoll(home, 1, home, arena, half));
        assertFalse(roomToRoll(home + arena - half - 2, 1, home, arena, half));
        // a roll from one edge to the other covers its arena in its time
        assertTrue(ROLL_SPEED * ROLL_T >= 2 * (arena - half) - 4);
        assertEquals(0.04, steer(0, 10, 0.04), 1e-9);
        assertEquals(-0.04, steer(0, -10, 0.04), 1e-9);
        assertEquals(0.01, steer(0, 0.01, 0.04), 1e-9);
    }

    @Test
    void itsPodsCatchInFrontOnly() {
        assertTrue(caught(GRAB_X, GRAB_Y, GRAB_Z));
        assertTrue(caught(0, 0.9, 3.2), "right up against its front");
        assertFalse(caught(0, 0.9, -3.2), "behind it");
        assertFalse(caught(4, 0.9, 0), "beside it");
        assertFalse(caught(0, GRAB_Y + 4, GRAB_Z), "far over its pods");
    }

    @Test
    void aSwallowedPlayerFightsOut() {
        float h = 0;
        int n = 0;
        while (!burst(h)) {
            h += 1;
            n++;
        }
        assertEquals((int) NUCLEUS_HITS, n);
        assertTrue(n >= 3 && n <= 8);
        assertTrue(burst(NUCLEUS_HITS - 1 + 2 * HELP), "friends striking its open iris help");
        assertEquals(0, drag(0), 1e-9);
        assertEquals(1, drag(DRAG_T), 1e-9);
        assertTrue(drag(DRAG_T / 2) > 0 && drag(DRAG_T / 2) < 1);
    }

    @Test
    void theModelHoldsThemWhereTheServerDoes() {
        assertEquals(GuardianModels.HELD_X, HELD_X, 1e-5);
        assertEquals(GuardianModels.HELD_Y, HELD_Y, 1e-5);
        assertEquals(GuardianModels.HELD_Z, HELD_Z, 1e-5);
    }

    @Test
    void posesFollowTheModelsTimings() {
        // the slam: rear to 0.45, drop to 0.6 as the wind-up ends (when it lands), squash and recover to 1
        assertEquals(0, slamPose(SLAM_UP, 0), 1e-6);
        assertEquals(0.45f, slamPose(SLAM_UP, SLAM_UP_T - DROP_T), 1e-5);
        assertEquals(0.6f, slamPose(SLAM_UP, SLAM_UP_T), 1e-5);
        assertEquals(0.6f, slamPose(SLAM, 0), 1e-5);
        assertEquals(1f, slamPose(SLAM, SLAM_T), 1e-5);
        assertEquals(0, slamPose(IDLE, 10), 1e-6);
        float last = -1;
        for (int t = 0; t <= SLAM_UP_T; t++) {
            assertTrue(slamPose(SLAM_UP, t) >= last);
            last = slamPose(SLAM_UP, t);
        }
        // a lunge reaches out to 0.5, the hold drags in to 1
        assertEquals(0.5f, swallowPose(LUNGE, LUNGE_T), 1e-6);
        assertEquals(0.5f, swallowPose(HOLD, 0), 1e-6);
        assertEquals(1f, swallowPose(HOLD, DRAG_T), 1e-6);
        assertEquals(0f, swallowPose(IDLE, 5), 1e-6);
        // the roll: spun up through its wind-up, full while it runs
        assertEquals(1f, chargePose(ROLL, 3), 1e-6);
        assertTrue(chargePose(ROLL_UP, ROLL_UP_T) > 0 && chargePose(ROLL_UP, ROLL_UP_T) < 1);
        assertTrue(spinUp(ROLL_UP, ROLL_UP_T) > 0 && spinUp(IDLE, 5) == 0);
        assertTrue(rearPose(ROLL_UP, ROLL_UP_T) > 0 && rearPose(ROLL_UP, ROLL_UP_T) < 0.45f);
    }
}
