package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.CrowdBodies;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework W2: CrowdBodies plays a body's samples back exactly as the old HordeClient did (its pose/sample math is
 * copied below as the reference, from master 30ca684d, before it was deleted), and its id/slot table survives removals.
 */
class CrowdPlaybackTest {

    /** The old HordeClient.Ghost with its pose() and sample(), verbatim but for Mth.wrapDegrees inlined. */
    static final class Old {
        static final int HIST = 5;
        static double clockOff = Double.NaN;
        static double P_X, P_Y, P_Z, P_YAW, P_STRIDE, P_MOVING;
        final double[] ht = new double[HIST], hx = new double[HIST], hy = new double[HIST], hz = new double[HIST], hs = new double[HIST];
        final float[] hyaw = new float[HIST];
        int hn;
        float delay = 5, delayWant = 5;

        void pose(float t) {
            Old g = this;
            int n = g.hn;
            if (g.delay < g.delayWant) g.delay = Math.min(g.delayWant, g.delay + 0.05f);
            else if (g.delay > g.delayWant) g.delay = Math.max(g.delayWant, g.delay - 0.05f);
            double r = t + (Double.isNaN(clockOff) ? 0 : clockOff) - g.delay;
            int k = n - 1;
            while (k > 0 && g.ht[k] > r) k--;
            if (k >= n - 1 || n == 1) {
                k = n - 1;
                P_X = g.hx[k]; P_Y = g.hy[k]; P_Z = g.hz[k]; P_STRIDE = g.hs[k];
                P_YAW = g.hyaw[k];
                P_MOVING = 0;
                if (n > 1) moveYaw(k - 1, k, 0);
                return;
            }
            double span = Math.max(1e-3, g.ht[k + 1] - g.ht[k]);
            double f = Math.max(0, Math.min(1, (r - g.ht[k]) / span));
            P_X = g.hx[k] + (g.hx[k + 1] - g.hx[k]) * f;
            P_Y = g.hy[k] + (g.hy[k + 1] - g.hy[k]) * f;
            P_Z = g.hz[k] + (g.hz[k + 1] - g.hz[k]) * f;
            P_STRIDE = g.hs[k] + (g.hs[k + 1] - g.hs[k]) * f;
            P_YAW = lerpAngle((float) f, g.hyaw[k], g.hyaw[k + 1]);
            double speed = (g.hs[k + 1] - g.hs[k]) / span;
            P_MOVING = Math.min(1, speed * 12);
            moveYaw(k, k + 1, speed);
        }

        void moveYaw(int a, int b, double speed) {
            double dx = hx[b] - hx[a], dz = hz[b] - hz[a];
            if (dx * dx + dz * dz < 1e-4) return;
            float w = (float) Math.max(0, Math.min(1, (speed - 0.02) / 0.05));
            if (w > 0) P_YAW = lerpAngle(w, (float) P_YAW, (float) Math.atan2(dz, dx));
        }

        void sample(int st, float x, float y, float z, float yaw) {
            Old g = this;
            if (g.hn > 0 && st <= g.ht[g.hn - 1]) {
                if (st < g.ht[g.hn - 1]) return;
                g.hn--;
            }
            double walked = g.hn == 0 ? 0 : g.hs[g.hn - 1] + Math.hypot(x - g.hx[g.hn - 1], z - g.hz[g.hn - 1]);
            if (g.hn > 0) {
                double gap = st - g.ht[g.hn - 1];
                if (gap > 0 && gap < 40) g.delayWant = (float) Math.min(12, gap + 1.5);
                if (Math.hypot(x - g.hx[g.hn - 1], z - g.hz[g.hn - 1]) > 8) g.hn = 0;
            }
            if (g.hn == HIST) {
                System.arraycopy(g.ht, 1, g.ht, 0, HIST - 1); System.arraycopy(g.hx, 1, g.hx, 0, HIST - 1);
                System.arraycopy(g.hy, 1, g.hy, 0, HIST - 1); System.arraycopy(g.hz, 1, g.hz, 0, HIST - 1);
                System.arraycopy(g.hyaw, 1, g.hyaw, 0, HIST - 1); System.arraycopy(g.hs, 1, g.hs, 0, HIST - 1);
                g.hn--;
            }
            int i = g.hn++;
            g.ht[i] = st; g.hx[i] = x; g.hy[i] = y; g.hz[i] = z; g.hyaw[i] = yaw; g.hs[i] = walked;
        }

        static float lerpAngle(float f, float a, float b) {
            double e = Math.toDegrees(b - a) % 360.0;
            if (e >= 180.0) e -= 360.0;
            if (e < -180.0) e += 360.0;
            float d = (float) e;
            return a + (float) Math.toRadians(d) * f;
        }
    }

    @Test
    void playbackMatchesTheOldFigure() {
        Random r = new Random(42);
        CrowdBodies b = new CrowdBodies();
        Old.clockOff = Double.NaN;
        int slot = b.add(77, 5);
        Old old = new Old();
        double x = 10, z = -4, y = 64;
        float yaw = 0;
        int tick = 1000;
        float client = 1000 - 3.5f;
        for (int step = 0; step < 400; step++) {
            // Updates come unevenly (every 3..5 ticks), sometimes resent or out of order, now and then a jump.
            tick += 3 + r.nextInt(3);
            yaw += (r.nextFloat() - 0.5f) * 0.8f;
            double v = r.nextInt(5) == 0 ? 0 : 0.05 + r.nextDouble() * 0.2;
            x += Math.cos(yaw) * v * 4;
            z += Math.sin(yaw) * v * 4;
            if (r.nextInt(60) == 0) x += 20;
            int st = r.nextInt(25) == 0 ? tick - 7 : tick;
            double off = st - client;
            Old.clockOff = Double.isNaN(Old.clockOff) || Math.abs(off - Old.clockOff) > 60 ? off : Math.max(off, Old.clockOff - 0.02);
            b.clock(st, client);
            old.sample(st, (float) x, (float) y, (float) z, yaw);
            b.sample(slot, st, (float) x, (float) y, (float) z, yaw);
            if (r.nextInt(30) == 0) { old.sample(st, (float) x + 0.1f, (float) y, (float) z, yaw); b.sample(slot, st, (float) x + 0.1f, (float) y, (float) z, yaw); }
            // A few frames between updates.
            int frames = 2 + r.nextInt(6);
            for (int f = 0; f < frames; f++) {
                client += 4f / frames;
                old.pose(client);
                b.play(slot, client);
                assertEquals(Old.P_X, b.px[slot], 1e-9);
                assertEquals(Old.P_Y, b.py[slot], 1e-9);
                assertEquals(Old.P_Z, b.pz[slot], 1e-9);
                assertEquals(Old.P_STRIDE, b.pstride[slot], 1e-9);
                assertEquals((float) Old.P_YAW, b.pyaw[slot], 1e-6);
                assertEquals((float) Old.P_MOVING, b.pmoving[slot], 1e-6);
            }
        }
    }

    @Test
    void slotsSurviveRemovals() {
        CrowdBodies b = new CrowdBodies();
        Random r = new Random(3);
        java.util.Map<Integer, Float> want = new java.util.HashMap<>();
        for (int step = 0; step < 20_000; step++) {
            int id = 1 + r.nextInt(3000);
            if (r.nextInt(3) == 0) {
                int s = b.slot(id);
                if (s >= 0) b.remove(s);
                want.remove(id);
            } else {
                int s = b.add(id, 5);
                float v = r.nextFloat();
                b.delayWant[s] = v;
                want.put(id, v);
            }
        }
        assertEquals(want.size(), b.n);
        for (var e : want.entrySet()) {
            int s = b.slot(e.getKey());
            assertTrue(s >= 0);
            assertEquals(e.getKey(), b.id[s]);
            assertEquals(e.getValue(), b.delayWant[s]);
        }
    }

    /** A body moved server-side (3 blocks in 4 ticks, 5x a sprint) is cut there, never slid across (skedaddle). */
    @Test
    void aJumpIsCutNotSlid() {
        CrowdBodies b = new CrowdBodies();
        b.clockOff = 0;
        int slot = b.add(9, 5);
        CrowdBodies.takeJumps();
        for (int st = 0; st <= 40; st += 4) b.sample(slot, st, st * 0.1f, 64, 0, 0);
        b.sample(slot, 44, 4.0f + 3f, 64, 0, 0);
        assertEquals(1, CrowdBodies.takeJumps());
        for (float t = 40; t < 60; t += 0.5f) {
            b.play(slot, t);
            assertTrue(b.px[slot] < 4.01 || b.px[slot] > 6.99, "slid across the jump at t " + t + ": x " + b.px[slot]);
        }
        // A sprint is a walk.
        CrowdBodies c = new CrowdBodies();
        int s2 = c.add(10, 5);
        for (int st = 0; st <= 40; st += 4) c.sample(s2, st, st * 0.17f, 64, 0, 0);
        assertEquals(0, CrowdBodies.takeJumps());
    }
}
