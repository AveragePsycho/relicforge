package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.Governor;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W2: the frame governor keeps any crowd under its vertex budget, nearest bodies first. */
class CrowdGovernorTest {
    private static Governor fill(float[] d, int full, int mid, int far) {
        Governor g = new Governor();
        g.ensure(d.length);
        for (int k = 0; k < d.length; k++) {
            g.dist[k] = d[k];
            g.vFull[k] = full;
            g.vMid[k] = mid;
            g.vFar[k] = far;
            g.hasFull[k] = true;
            g.prev[k] = Governor.NONE;
        }
        return g;
    }

    private static int sum(Governor g, int n) {
        int u = 0;
        for (int k = 0; k < n; k++) {
            byte t = g.tier[k];
            u += t == Governor.FULL ? g.vFull[k] : t == Governor.MID ? g.vMid[k] : t == Governor.FAR ? g.vFar[k] : 0;
        }
        return u;
    }

    @Test
    void fitsAnyMixUnderTheBudget() {
        Random r = new Random(5);
        for (int trial = 0; trial < 200; trial++) {
            int n = 1 + r.nextInt(900);
            float[] d = new float[n];
            for (int k = 0; k < n; k++) d[k] = r.nextFloat() * 140;
            Governor g = fill(d, 2000 + r.nextInt(9000), 600 + r.nextInt(300), 288 + r.nextInt(50));
            for (int k = 0; k < n; k++) g.hasFull[k] = r.nextBoolean();
            int budget = 20_000 + r.nextInt(200_000);
            int u = g.run(n, budget);
            assertEquals(sum(g, n), u);
            // Over budget only when even the 2 kept FULL bodies near the camera can't go.
            if (u > budget) {
                int full = 0;
                for (int k = 0; k < n; k++) {
                    if (g.tier[k] == Governor.FULL) full++;
                    else assertEquals(Governor.SKIP, g.tier[k], "over budget with a body still drawn below FULL");
                }
                assertTrue(full <= 2);
            }
            int fullNear = 0;
            for (int k = 0; k < n; k++) {
                if (g.tier[k] == Governor.FULL) assertTrue(g.hasFull[k]);
                if (g.tier[k] == Governor.FULL && d[k] < 12) fullNear++;
            }
            assertTrue(fullNear <= Governor.MAX_FULL_NEAR || g.promoted > 0);
        }
    }

    @Test
    void wantedTiersByDistanceWithHeroCap() {
        float[] d = new float[20];
        for (int k = 0; k < 20; k++) d[k] = k * 0.5f;   // all within 12
        Governor g = fill(d, 1000, 500, 300);
        g.run(20, Integer.MAX_VALUE);
        int full = 0;
        for (int k = 0; k < 20; k++) if (g.tier[k] == Governor.FULL) full++;
        // 8 heroes by distance; the rest MID, then promoted with headroom (budget is unlimited, so all of them).
        assertEquals(20, full);
        g = fill(d, 1000, 500, 300);
        g.run(20, 8 * 1000 + 12 * 500);
        full = 0;
        for (int k = 0; k < 20; k++) if (g.tier[k] == Governor.FULL) { full++; assertTrue(k < 8, "heroes are the nearest"); }
        assertEquals(8, full);
        assertEquals(Governor.MID, Governor.wanted(18, Governor.NONE, 64));
        assertEquals(Governor.FAR, Governor.wanted(40, Governor.NONE, 64));
        assertEquals(Governor.SKIP, Governor.wanted(70, Governor.NONE, 64));
    }

    @Test
    void demotesFarthestFullFirstThenMidThenSkipsFar() {
        float[] d = {1, 3, 5, 8, 10, 15, 20, 30, 50, 60};
        Governor g = fill(d, 1000, 400, 100);
        // Wanted: 5 FULL (5000), 2 MID (800), 3 FAR (300) = 6100.
        int u = g.run(10, 5000);
        // FULL 10 then 8 demoted (-1200): 4900 fits.
        assertEquals(4900, u);
        assertEquals(Governor.FULL, g.tier[2]);
        assertEquals(Governor.MID, g.tier[3]);
        assertEquals(Governor.MID, g.tier[4]);
        g = fill(d, 1000, 400, 100);
        u = g.run(10, 1500);
        // FULL down to 2 (a body is within 6): 2000 + 5*400 + 300 = 4300, MIDs to FAR farthest first...
        assertEquals(Governor.FULL, g.tier[0]);
        assertEquals(Governor.FULL, g.tier[1]);
        assertTrue(u <= 1500 || g.tier[9] == Governor.SKIP);
        // Skips come from the far end.
        boolean seenSkip = false;
        for (int k = 0; k < 10; k++) {
            if (g.tier[k] == Governor.SKIP) seenSkip = true;
            else assertFalse(seenSkip, "a nearer body skipped before a farther one");
        }
        // MID demotions to FAR also run far to near.
        g = fill(d, 1000, 400, 100);
        g.run(10, 2000 + 400 * 3 + 100 * 5);
        assertEquals(Governor.MID, g.tier[2]);
        assertEquals(Governor.FAR, g.tier[6]);
    }

    @Test
    void promotesNearestMidWithHeadroom() {
        float[] d = {14, 16, 18, 20, 22};
        Governor g = fill(d, 1000, 400, 100);
        g.hasFull[1] = false;
        int u = g.run(5, 10_000);   // wanted 2000; 20% used, promote to at most 8000
        assertEquals(Governor.FULL, g.tier[0]);
        assertEquals(Governor.MID, g.tier[1]);
        assertEquals(Governor.FULL, g.tier[4]);
        assertTrue(u <= 8000);
        assertEquals(4, g.promoted);
        g = fill(d, 1000, 400, 100);
        g.run(5, 3000);   // 2000 is 67%: no promotions
        assertEquals(0, g.promoted);
    }

    @Test
    void hysteresisHoldsBodiesOnALine() {
        for (float line : new float[]{12, 24, 64}) {
            Governor g = fill(new float[]{line - 1}, 1000, 400, 100);
            // Promotions are switched off past 12 by giving the body no full mesh.
            g.hasFull[0] = line <= 12;
            byte last = Governor.NONE;
            int changes = 0;
            for (int i = 0; i < 100; i++) {
                g.dist[0] = line + (i % 2 == 0 ? -1 : 1);
                g.prev[0] = last;
                g.run(1, Integer.MAX_VALUE / 2);
                byte t = g.tier[0];
                if (last != Governor.NONE && t != last) changes++;
                last = t;
            }
            assertTrue(changes <= 1, "line " + line + " changed " + changes + " times");
        }
    }

    @Test
    void allocatesNothing() {
        Random r = new Random(9);
        int n = 900;
        float[] d = new float[n];
        for (int k = 0; k < n; k++) d[k] = r.nextFloat() * 140;
        Governor g = fill(d, 5000, 700, 300);
        g.run(n, 100_000);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = mx.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1000; i++) {
            for (int k = 0; k < n; k++) g.prev[k] = g.tier[k];
            g.run(n, 50_000 + i * 50);
        }
        long after = mx.getCurrentThreadAllocatedBytes();
        assertEquals(0, after - before, "bytes allocated over 1,000 runs");
    }
}
