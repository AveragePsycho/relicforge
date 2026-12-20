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
        g.farLine = Governor.FAR_R_NO_CELLS;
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
            for (int k = 0; k < n; k++) d[k] = r.nextFloat() * 200;
            Governor g = fill(d, 2000 + r.nextInt(9000), 600 + r.nextInt(300), 288 + r.nextInt(50));
            for (int k = 0; k < n; k++) g.hasFull[k] = r.nextBoolean();
            int budget = 20_000 + r.nextInt(200_000);
            int u = g.run(n, budget);
            assertEquals(sum(g, n), u);
            // Over budget only when what is left is the nearest few FULL bodies.
            if (u > budget) {
                int full = 0;
                for (int k = 0; k < n; k++) {
                    if (g.tier[k] == Governor.SKIP) continue;
                    assertEquals(Governor.FULL, g.tier[k], "over budget with a body still drawn below FULL");
                    full++;
                }
                assertTrue(full <= Governor.MIN_FULL);
            }
            for (int k = 0; k < n; k++) if (g.tier[k] == Governor.FULL) assertTrue(g.hasFull[k]);
        }
    }

    @Test
    void wantedTiersByOnScreenSize() {
        float[] d = new float[20];
        for (int k = 0; k < 20; k++) d[k] = k * 3f;   // all within the FULL line
        Governor g = fill(d, 1000, 500, 300);
        g.run(20, Integer.MAX_VALUE / 2);
        for (int k = 0; k < 20; k++) assertEquals(Governor.FULL, g.tier[k], "no cap on FULL by count");
        // Short of budget: FULL gives way from the far end down to the floor, never nearer.
        g = fill(d, 1000, 500, 300);
        g.run(20, 12 * 1000 + 8 * 500);
        for (int k = 0; k < 20; k++) {
            if (d[k] < Governor.FULL_FLOOR_R) assertEquals(Governor.FULL, g.tier[k]);
            if (k < 12) assertEquals(Governor.FULL, g.tier[k], "the nearest keep FULL");
            else assertEquals(Governor.MID, g.tier[k], "the farthest give it up");
        }
        assertEquals(Governor.MID, Governor.wanted(Governor.FULL_R + 4, Governor.NONE, 200));
        assertEquals(Governor.FAR, Governor.wanted(Governor.MID_R + 4, Governor.NONE, 200));
        assertEquals(Governor.SKIP, Governor.wanted(210, Governor.NONE, 200));
    }

    @Test
    void demotesFarthestFullFirstThenMidThenSkipsFar() {
        float[] d = {1, 3, 5, 10, 20, 30, 40, 50, 70, 100};
        Governor g = fill(d, 1000, 400, 100);
        // Wanted: 8 FULL (8000) + 2 MID (800) = 8800. FULL 50, 40, 30 give way (7000; the rest are inside the floor),
        // then MID to FAR from the far end: 100, 70, 50, 40 (5800).
        int u = g.run(10, 6000);
        assertEquals(5800, u);
        for (int k = 0; k < 5; k++) assertEquals(Governor.FULL, g.tier[k]);
        assertEquals(Governor.MID, g.tier[5]);
        for (int k = 6; k < 10; k++) assertEquals(Governor.FAR, g.tier[k]);
        // Far too little: everything else goes first (coarser, then out from the far end); the nearest FULL stay.
        g = fill(d, 1000, 400, 100);
        g.run(10, 3000);
        for (int k = 0; k < Governor.MIN_FULL; k++) assertEquals(Governor.FULL, g.tier[k]);
        boolean seenSkip = false;
        for (int k = 0; k < 10; k++) {
            if (g.tier[k] == Governor.SKIP) seenSkip = true;
            else assertFalse(seenSkip, "a nearer body skipped before a farther one");
        }
        assertTrue(seenSkip);
    }

    @Test
    void aBodyIsDrawnCoarseBeforeAnyIsLeftOut() {
        float[] d = new float[60];
        for (int k = 0; k < d.length; k++) d[k] = 2 + k * 0.3f;   // 2..20: all within the floor
        Governor g = fill(d, 3000, 600, 150);
        g.run(d.length, 8 * 3000 + 52 * 150);   // room for 8 FULL and the rest FAR
        int full = 0;
        for (int k = 0; k < d.length; k++) {
            assertNotEquals(Governor.SKIP, g.tier[k], "body " + k + " left out");
            if (g.tier[k] == Governor.FULL) full++;
        }
        assertTrue(full >= Governor.MIN_FULL);
    }

    @Test
    void offCentreBodiesGiveWayFirst() {
        // Six, as the nearest MIN_FULL (4) FULL bodies are always kept.
        float[] d = {40, 40, 40, 40, 40, 40};
        Governor g = fill(d, 1000, 400, 100);
        g.off[0] = 0;
        g.off[1] = 0.9f;
        g.off[2] = 0.1f;
        g.off[3] = 0.6f;
        g.run(6, 5400);   // one FULL must go
        assertEquals(Governor.MID, g.tier[1]);
        assertEquals(Governor.FULL, g.tier[0]);
        assertEquals(Governor.FULL, g.tier[2]);
        assertEquals(Governor.FULL, g.tier[3]);
    }

    @Test
    void detailComesBackWhenRoomLasts() {
        float[] d = new float[40];
        for (int k = 0; k < d.length; k++) d[k] = 30 + k * 0.5f;   // all want FULL
        Governor g = fill(d, 2000, 500, 100);
        g.run(d.length, 40 * 500 + 2000);   // tight: one FULL
        int full0 = 0;
        for (int k = 0; k < d.length; k++) { if (g.tier[k] == Governor.FULL) full0++; g.prev[k] = g.tier[k]; }
        assertTrue(full0 < 5);
        int frames = 0, full = full0;
        while (full < d.length && frames < 400) {
            g.run(d.length, 1_000_000);
            full = 0;
            for (int k = 0; k < d.length; k++) {
                if (g.tier[k] == Governor.FULL) full++;
                g.prev[k] = g.tier[k];
            }
            frames++;
        }
        assertEquals(d.length, full, "all back to FULL");
        assertTrue(frames > Governor.HOLD_FRAMES, "not on the first cheap frame");
    }

    @Test
    void hysteresisHoldsBodiesOnALine() {
        for (float line : new float[]{Governor.FULL_R, Governor.MID_R, 200}) {
            Governor g = fill(new float[]{line - 1}, 1000, 400, 100);
            g.farLine = 200;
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

    /**
     * Corpses (R5 review): a ceiling holds a body's detail down whatever the room, and bodies that yield step down
     * under pressure before any living body does.
     */
    @Test
    void corpsesKeepTheirCeilingAndYieldFirst() {
        int n = 20;
        float[] d = new float[n];
        for (int k = 0; k < n; k++) d[k] = 2 + k;   // 2..21 blocks
        Governor g = fill(d, 3000, 800, 180);
        g.promote = false;   // (no headroom FULLs: the living sit at their distance's tier)
        for (int k = 0; k < n; k += 2) { g.yields[k] = true; g.ceiling[k] = k == 0 ? Governor.FULL : k < 8 ? Governor.MID : Governor.FAR; }
        g.run(n, 1_000_000);
        for (int f = 0; f < 60; f++) {   // lots of room: room steps run, yet no corpse rises past its ceiling
            for (int k = 0; k < n; k++) g.prev[k] = g.tier[k];
            g.run(n, 1_000_000);
        }
        for (int k = 0; k < n; k += 2) assertTrue(g.tier[k] >= g.ceiling[k], "corpse " + k + " at " + g.tier[k]);
        // Squeeze: over the budget, the corpses go down first; the living keep their tiers while corpses can give.
        int budget = sum(g, n) - 3000;
        g.eased = budget;   // (the budget eases; start the squeeze at it)
        for (int f = 0; f < Governor.HOLD_FRAMES + 2; f++) {
            for (int k = 0; k < n; k++) g.prev[k] = g.tier[k];
            g.run(n, budget);
        }
        // (Headroom FULLs may fall back to their distance's tier once room is gone; none goes below it.)
        for (int k = 1; k < n; k += 2)
            assertTrue(g.tier[k] <= Governor.wanted(d[k], Governor.NONE, g.farLine), "living body " + k + " stepped below its distance's tier");
        boolean gave = false;
        for (int k = 0; k < n; k += 2) gave |= g.tier[k] > g.ceiling[k];
        assertTrue(gave, "no corpse stepped down under pressure");
    }

    @Test
    void allocatesNothing() {
        Random r = new Random(9);
        int n = 900;
        float[] d = new float[n];
        for (int k = 0; k < n; k++) d[k] = r.nextFloat() * 140;
        Governor g = fill(d, 5000, 700, 300);
        g.run(n, 100_000);
        // Warm up first, as the frames do: the JIT's own first-run bytes (C2 recompiles once another test has run in
        // this JVM: 56-160 bytes, none under -Xint) are not the governor's.
        for (int i = 0; i < 3000; i++) {
            for (int k = 0; k < n; k++) g.prev[k] = g.tier[k];
            g.run(n, 50_000 + i % 1000 * 50);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = mx.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1000; i++) {
            for (int k = 0; k < n; k++) g.prev[k] = g.tier[k];
            g.run(n, 50_000 + i * 50);
        }
        long after = mx.getCurrentThreadAllocatedBytes();
        assertEquals(0, after - before, "bytes allocated over 1,000 runs");
    }

    // ---------------------------------------------------------------------------------------------- R4: stability

    /** A crowd seen from a moving, turning camera, the governor run every frame as CrowdFrame runs it. */
    private static final class Walk {
        final int n;
        final float[] bx, bz, changedAt;
        final byte[] tier;
        final Governor g = new Governor();
        int changes, worstWithinSecond;
        final float[][] last;
        final int[] count;

        Walk(int n, long seed) {
            this.n = n;
            Random r = new Random(seed);
            bx = new float[n];
            bz = new float[n];
            changedAt = new float[n];
            tier = new byte[n];
            last = new float[n][2];
            count = new int[n];
            for (int i = 0; i < n; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = 2 + 110 * Math.pow(r.nextDouble(), 1.4);
                bx[i] = (float) (Math.cos(a) * d);
                bz[i] = (float) (Math.sin(a) * d);
                tier[i] = Governor.NONE;
                changedAt[i] = -1e9f;
            }
            g.ensure(n);
            g.farLine = Governor.FAR_R_NO_CELLS;
        }

        /** One frame at time t: camera (x, z) looking at yaw (radians), a 70 degree view; budget in vertices. */
        void frame(float t, double cx, double cz, double yaw, int budget, boolean[] hasFull) {
            double fx = Math.cos(yaw), fz = Math.sin(yaw);
            for (int k = 0; k < n; k++) {
                double dx = bx[k] - cx, dz = bz[k] - cz, d = Math.sqrt(dx * dx + dz * dz);
                g.dist[k] = (float) d;
                g.vFull[k] = 6000 + k % 7 * 900;
                g.vMid[k] = 900 + k % 5 * 40;
                g.vFar[k] = 300;
                g.hasFull[k] = hasFull[k];
                g.prev[k] = tier[k];
                g.held[k] = tier[k] != Governor.NONE && t - changedAt[k] < 20;
                g.culled[k] = d > 2 && (dx * fx + dz * fz) / d < Math.cos(Math.toRadians(60));
            }
            g.run(n, budget);
            for (int k = 0; k < n; k++) {
                byte nt = g.tier[k];
                if (nt == tier[k]) continue;
                if (tier[k] != Governor.NONE) {
                    changes++;
                    float[] l = last[k];
                    int within = 1;
                    for (float c : l) if (count[k] > 0 && c > -1e8f && t - c < 20) within++;
                    worstWithinSecond = Math.max(worstWithinSecond, Math.min(within, count[k] + 1));
                    l[count[k] & 1] = t;
                    count[k]++;
                }
                tier[k] = nt;
                changedAt[k] = t;
            }
        }
    }

    @Test
    void anyCameraPathAtWalkingSpeedChangesABodyAtMostOnceASecond() {
        for (int trial = 0; trial < 12; trial++) {
            Random r = new Random(100 + trial);
            Walk w = new Walk(400, trial);
            boolean[] hasFull = new boolean[w.n];
            for (int k = 0; k < w.n; k++) hasFull[k] = r.nextInt(4) != 0;
            // Budgets from plenty to about a third of what the crowd wants.
            int budget = trial % 3 == 0 ? 2_000_000 : trial % 3 == 1 ? 220_000 : 90_000;
            double cx = 0, cz = 0, heading = 0, yaw = 0, speed = 0, turn = 0;
            float t = 0;
            for (int f = 0; f < 3 * 20 * 60; f++) {   // a minute at 60 fps
                t += 1 / 3f;
                if (f % 30 == 0) {
                    speed = r.nextDouble() * 0.5;          // blocks a tick, at most 0.5
                    heading += (r.nextDouble() - 0.5) * 2;
                    turn = (r.nextDouble() - 0.5) * 0.3;    // up to ~9 degrees a frame
                }
                cx += Math.cos(heading) * speed / 3;
                cz += Math.sin(heading) * speed / 3;
                yaw += turn;
                // Flicks: now and then the view snaps half round.
                if (r.nextInt(400) == 0) yaw += Math.PI;
                w.frame(t, cx, cz, yaw, budget, hasFull);
            }
            assertTrue(w.worstWithinSecond <= 1, "trial " + trial + " (budget " + budget + "): a body changed "
                    + w.worstWithinSecond + " times within a second");
        }
    }

    @Test
    void aBodyOscillatingAcrossALineNeverChanges() {
        for (float line : new float[]{Governor.FULL_R, Governor.MID_R, 180}) {
            for (int budget : new int[]{Integer.MAX_VALUE / 2, 5_000}) {
                Governor g = fill(new float[]{line - 1}, 1000, 400, 100);
                g.farLine = 180;
                // Headroom promotions are a change of their own: off past 12 by giving the body no full mesh.
                g.hasFull[0] = line <= Governor.FULL_R;
                byte tier = Governor.NONE;
                float changedAt = -1e9f, t = 0;
                int changes = 0;
                for (int i = 0; i < 3000; i++) {
                    t += 1 / 3f;
                    // +-1 block across the line, a step every 5 ticks.
                    g.dist[0] = line + ((int) (t / 5) % 2 == 0 ? -1 : 1);
                    g.prev[0] = tier;
                    g.held[0] = tier != Governor.NONE && t - changedAt < 20;
                    g.run(1, budget);
                    if (g.tier[0] != tier) {
                        if (tier != Governor.NONE) changes++;
                        tier = g.tier[0];
                        changedAt = t;
                    }
                }
                assertEquals(0, changes, "line " + line + ", budget " + budget);
            }
        }
    }

    @Test
    void pressureMovesAFewDrawnBodiesAFrameAfterItLasts() {
        float[] d = new float[200];
        for (int k = 0; k < d.length; k++) d[k] = Governor.FULL_R + 6 + k * 0.05f;   // all MID
        Governor g = fill(d, 5000, 1000, 200);
        g.promote = false;
        g.run(d.length, 1_000_000);
        for (int k = 0; k < d.length; k++) {
            assertEquals(Governor.MID, g.tier[k]);
            g.prev[k] = g.tier[k];
        }
        // The budget drops to three quarters of the crowd (under the rush line, 1.5x): nothing moves for HOLD_FRAMES - 1 frames, then at most MOVES a frame,
        // the farthest first. (The eased budget falls 5% of the gap a frame.)
        g.eased = 150_000;
        int moved = 0;
        for (int f = 0; f < Governor.HOLD_FRAMES + 3; f++) {
            g.run(d.length, 150_000);
            int now = 0;
            for (int k = 0; k < d.length; k++) if (g.tier[k] != g.prev[k]) now++;
            if (f < Governor.HOLD_FRAMES - 1) assertEquals(0, now, "frame " + f);
            else {
                assertTrue(now > 0 && now <= Governor.MOVES, "frame " + f + ": " + now);
                for (int k = 0; k < d.length; k++) if (g.tier[k] != g.prev[k]) assertTrue(k >= d.length - (moved + now));
            }
            moved += now;
            for (int k = 0; k < d.length; k++) {
                if (g.tier[k] != g.prev[k]) g.held[k] = true;   // as CrowdFrame would hold it
                g.prev[k] = g.tier[k];
            }
        }
        // Culled bodies don't count as pressure: the same crowd out of view moves nothing.
        Governor c = fill(d, 5000, 1000, 200);
        c.promote = false;
        c.run(d.length, 1_000_000);
        for (int k = 0; k < d.length; k++) { c.prev[k] = c.tier[k]; c.culled[k] = true; }
        for (int f = 0; f < 30; f++) c.run(d.length, 100_000);
        for (int k = 0; k < d.length; k++) assertEquals(Governor.MID, c.tier[k]);
    }

    /** Batched dead band: at 105% of the budget nothing moves; 15% over for HOLD_FRAMES frames gives way. */
    @Test
    void deadBandHoldsDetailNearTheBudget() {
        for (int over : new int[]{105, 115}) {
            float[] d = new float[20];
            for (int k = 0; k < d.length; k++) d[k] = 20 + k;
            Governor g = fill(d, 1000, 400, 100);
            g.deadBand = true;
            g.fullFloor = 0;
            for (int k = 0; k < d.length; k++) g.prev[k] = Governor.FULL;
            int budget = 20_000 * 100 / over;
            int full = 0;
            for (int f = 0; f < Governor.HOLD_FRAMES + 5; f++) {
                g.run(d.length, budget);
                full = 0;
                for (int k = 0; k < d.length; k++) {
                    if (g.tier[k] == Governor.FULL) full++;
                    g.prev[k] = g.tier[k];
                }
            }
            if (over == 105) assertEquals(d.length, full, "inside the band: nothing moves");
            else assertTrue(full < d.length, "over the budget: detail gives way");
        }
    }

    /** Bodies just turned into view (not drawn last frame) step down at once when the drawn total is past the band. */
    @Test
    void bodiesComingIntoViewStepDownAtOnce() {
        float[] d = new float[20];
        for (int k = 0; k < d.length; k++) d[k] = 20 + k;
        Governor g = fill(d, 1000, 400, 100);
        g.deadBand = true;
        g.fullFloor = 0;
        for (int k = 0; k < d.length; k++) g.prev[k] = Governor.FULL;
        for (int k = 10; k < d.length; k++) g.fresh[k] = true;
        g.run(d.length, 15_000);
        int drawn = 0;
        for (int k = 0; k < d.length; k++) {
            drawn += g.tier[k] == Governor.FULL ? 1000 : g.tier[k] == Governor.MID ? 400 : g.tier[k] == Governor.FAR ? 100 : 0;
            if (k < 10) assertEquals(Governor.FULL, g.tier[k], "bodies on screen keep their tier the first frame");
        }
        assertTrue(drawn <= 15_000 * Governor.BAND_OVER, "within the band at once: " + drawn);
    }
}
