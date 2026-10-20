package com.jams.relicforge.core.archivist.inside.guardian;

import static com.jams.relicforge.core.archivist.inside.guardian.ScrivenerMoves.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The Scrivener's moves as rules (G6A): fair wind-ups and hits, the dip and its choke, its frame and its lines. */
class ScrivenerMovesTest {
    @Test
    void windUpsAreFairAndHitsModest() {
        for (boolean second : new boolean[] {false, true}) {
            assertTrue(windup(AIM_T, second) >= 15, "a stroke is telegraphed at least 15 ticks");
            assertTrue(windup(WIPE_UP_T, second) >= 15, "a wipe is telegraphed at least 15 ticks");
            assertTrue(rest(second) > 0);
        }
        assertTrue(windup(AIM_T, true) < windup(AIM_T, false), "quicker in its second half");
        for (float hit : new float[] {NIB_HIT, BURN, SPAT}) assertTrue(hit >= 4 && hit <= 10, "hurt " + hit + " in 4..10");
        assertEquals(1, strokes(false));
        assertEquals(2, strokes(true));
    }

    @Test
    void healthScalesWithPlayers() {
        assertEquals(1100f, maxHealth(1), 1e-3);
        assertEquals(1100f, maxHealth(0), 1e-3, "nobody counted is one");
        assertEquals(1650f, maxHealth(2), 1e-3);
        assertEquals(2750f, maxHealth(4), 1e-3);
    }

    @Test
    void onlyAChokedHandTakesAFullHit() {
        assertEquals(2f, taken(10, false), 1e-4);
        assertEquals(15f, taken(10, true), 1e-4);
        assertTrue(secondHalf(0.4f));
        assertFalse(secondHalf(0.6f));
    }

    @Test
    void itDipsEveryFewMovesAndNeverErasesTwiceRunning() {
        assertEquals(DIP, pick(DIP_EVERY, false, 0.1));
        assertEquals(WIPE_UP, pick(0, false, 0.1));
        assertEquals(AIM, pick(0, true, 0.1), "no second wipe in a row");
        assertEquals(AIM, pick(1, false, 0.9));
        assertTrue(wall(1) && !wall(0) && wall(3), "every other line stands up into a wall");
    }

    @Test
    void theWellTakesFontOnlyWhileTheNibIsInIt() {
        assertFalse(pouring(0));
        assertTrue(pouring(DIP_T / 2));
        assertFalse(pouring(DIP_T));
        int window = 0;
        for (int a = 0; a <= DIP_T; a++) if (pouring(a)) window++;
        // holding use repeats every 4 ticks: a lone player can pour enough to choke it, with room to spare
        assertTrue(window / 4 * 0.03 >= CHOKE_AT * 1.5, "the window is long enough to choke it alone");
        assertTrue(window >= 30);
    }

    @Test
    void posesRunAsTheModelExpects() {
        assertEquals(0, drawn(0), 1e-9, "the nib sets down before it draws");
        assertEquals(1, drawn(STROKE_T), 1e-9);
        assertTrue(drawn(STROKE_T / 2.0) > 0.3 && drawn(STROKE_T / 2.0) < 0.7);
        assertEquals(1f, write(STROKE_T), 1e-6);
        assertEquals(0.22f, erase(WIPE_UP, 100, 30), 1e-6, "flat, waiting, at the end of the wind-up");
        assertEquals(1f, erase(WIPE, WIPE_T, 30), 1e-6);
        assertEquals(PALM_FROM, palm(0), 0.05, "the palm starts at its far side");
        assertEquals(PALM_TO, palm(WIPE_T), 1e-6);
        assertEquals(1f, choke(CHOKE, 40), 1e-6);
        assertEquals(0f, choke(RECOVER, RECOVER_T), 1e-6);
        assertEquals(0f, choke(IDLE, 5), 1e-6);
        assertTrue(erase(WIPE_UP, 0, 30) == 0 && dip(DIP_T) == 1f);
    }

    @Test
    void itsFrameRoundTrips() {
        for (double yaw : new double[] {0, 37, 90, -135, 270}) {
            double[] w = toWorld(yaw, 1.5, -2.25);
            double[] m = toModel(yaw, w[0], w[1]);
            assertEquals(1.5, m[0], 1e-9);
            assertEquals(-2.25, m[1], 1e-9);
            // +z faces as an entity with that yRot faces
            double[] f = toWorld(yaw, 0, 1);
            assertEquals(-Math.sin(Math.toRadians(yaw)), f[0], 1e-9);
            assertEquals(Math.cos(Math.toRadians(yaw)), f[1], 1e-9);
        }
        double[] f = toWorld(facingYaw(3, -4), 0, 1);
        assertEquals(0.6, f[0], 1e-9);
        assertEquals(-0.8, f[1], 1e-9);
    }

    @Test
    void aStrokeLaysItsLineWhereItAimed() {
        double[] l = lineAcross(100, 2048, 20, 108, 2050, 0.3, 1.0);
        double yaw = strokeYaw(l[2] - l[0], l[3] - l[1]);
        double[] a = anchorForStroke(l[0], l[1], yaw);
        double[] s = toWorld(yaw, STROKE_X0, STROKE_Z), e = toWorld(yaw, STROKE_X1, STROKE_Z);
        assertEquals(l[0], a[0] + s[0], 1e-9);
        assertEquals(l[1], a[1] + s[1], 1e-9);
        assertEquals(l[2], a[0] + e[0], 1e-9);
        assertEquals(l[3], a[1] + e[1], 1e-9);
        assertEquals(strokeLength(), Math.hypot(l[2] - l[0], l[3] - l[1]), 1e-9);
    }

    @Test
    void linesCrossTheTargetAndStayInTheArena() {
        double hx = 0, hz = 0, r = 20;
        for (double[] t : new double[][] {{6, 3}, {-15, 10}, {0.5, 0.2}, {19, 0}, {-3, -18}}) {
            double[] l = lineAcross(hx, hz, r, t[0], t[1], 0.2, 0);
            assertTrue(Math.hypot(l[0], l[1]) <= r + 1e-6 && Math.hypot(l[2], l[3]) <= r + 1e-6, "both ends inside");
            if (Math.hypot(t[0], t[1]) < r - 5) assertTrue(toSegment(t[0], t[1], l[0], l[1], l[2], l[3]) < ON_LINE, "the line runs over its target");
        }
    }

    @Test
    void theWipeCoversWhereItAims() {
        double yaw = 63;
        double[] a = anchorForWipe(50, 70, yaw);
        double[] m = toModel(yaw, 50 - a[0], 70 - a[1]);
        assertTrue(inWipe(m[0], m[1]));
        assertFalse(inWipe(m[0] + 10, m[1]));
        double[] w = anchorForWell(10, 20, yaw);
        double[] o = toWorld(yaw, INKWELL_X, INKWELL_Z);
        assertEquals(10, w[0] + o[0], 1e-9);
        assertEquals(20, w[1] + o[1], 1e-9);
    }

    @Test
    void segmentsAndTurns() {
        assertEquals(1, toSegment(5, 1, 0, 0, 10, 0), 1e-9);
        assertEquals(5, toSegment(-3, 4, 0, 0, 10, 0), 1e-9);
        assertEquals(10, turnToward(350, 10, 1) % 360, 1e-9, "the short way round");
        assertEquals(0, turnToward(350, 10, 0.5) % 360, 1e-9);
    }
}
