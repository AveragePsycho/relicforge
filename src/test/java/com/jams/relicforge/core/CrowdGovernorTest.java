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
        for (float line : new float[]{Governor.FULL_R, Governor.MID_R, 64}) {
            for (int budget : new int[]{Integer.MAX_VALUE / 2, 5_000}) {
                Governor g = fill(new float[]{line - 1}, 1000, 400, 100);
                g.farLine = 64;
                // Headroom promotions are a change of their own: off past 12 by giving the body no full mesh.
                g.hasFull[0] = line <= 12;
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
        for (int k = 0; k < d.length; k++) d[k] = 13 + k * 0.05f;   // all MID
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
}
