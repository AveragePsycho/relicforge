package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.horde.AgentEvents;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W2: the crowd's frame math puts a body the right way up and round, and a whole frame allocates nothing. */
class CrowdFrameTest {
    private static final float[] I34 = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, I33 = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /** Collects vertices. */
    static final class Grab implements BodyEmitter.VertexSink {
        float[] v = new float[1 << 20];
        int n;

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float vv, int overlay,
                           int light, float nx, float ny, float nz) {
            if (n * 6 + 6 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
            int o = n++ * 6;
            v[o] = x; v[o + 1] = y; v[o + 2] = z; v[o + 3] = nx; v[o + 4] = ny; v[o + 5] = nz;
        }
    }

    /** Counts only. */
    static final class Count implements BodyEmitter.VertexSink {
        long n;
        float sink;

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay,
                           int light, float nx, float ny, float nz) {
            n++;
            sink += x;
        }
    }

    @Test
    void headAboveFeetAndFrontTowardTheFacing() throws IOException {
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            float[] world = new float[b.parts * 12];
            Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, world);
            for (float yaw : new float[]{0, (float) (Math.PI / 2), 2.5f}) {
                BodyEmitter e = new BodyEmitter();
                e.view(I34, I33);
                Grab g = new Grab();
                e.body(g, b, Governor.FULL, world, 0, 0, 0, yaw, 0, 0, 1, 0, false, false);
                // Head part's vertices: well above the feet.
                int headFrom = 0;
                for (int p = 0; p < b.headPart; p++) headFrom += BodyEmitter.meshes(b, Governor.FULL)[p].vertices();
                int headN = BodyEmitter.meshes(b, Governor.FULL)[b.headPart].vertices();
                double hy = 0, hx = 0, hz = 0;
                for (int k = headFrom; k < headFrom + headN; k++) { hx += g.v[k * 6]; hy += g.v[k * 6 + 1]; hz += g.v[k * 6 + 2]; }
                hy /= headN;
                hx /= headN;
                hz /= headN;
                double minY = Double.MAX_VALUE;
                for (int k = 0; k < g.n; k++) minY = Math.min(minY, g.v[k * 6 + 1]);
                assertTrue(hy > minY + 1.0, r.kind() + " head at " + hy + " feet at " + minY);
                assertTrue(minY > -0.3 && minY < 0.3, r.kind() + " feet at " + minY);
                // Face quads (body-space normal -Z = the front) now point along the facing (cos yaw, 0, sin yaw).
                double fx = Math.cos(yaw), fz = Math.sin(yaw);
                BakedMesh head = BodyEmitter.meshes(b, Governor.FULL)[b.headPart];
                double sum = 0;
                int faces = 0;
                for (int q = 0; q < head.quads; q++) {
                    // Find quads whose part-space normal is -Z (the head barely turns at rest).
                    if (head.q[q * BakedMesh.STRIDE + 2] > -0.9f) continue;
                    int k = headFrom + q * 4;
                    sum += g.v[k * 6 + 3] * fx + g.v[k * 6 + 5] * fz;
                    faces++;
                }
                assertTrue(faces > 0);
                assertTrue(sum / faces > 0.8, r.kind() + " front facing " + sum / faces);
            }
        }
    }

    @Test
    void backFacesAreCulledPastSixBlocks() throws IOException {
        BakedBody b = BakeMeshTest.refs().get(0).baked();
        float[] world = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, world);
        BodyEmitter e = new BodyEmitter();
        e.view(I34, I33);
        Count all = new Count(), culled = new Count();
        int a = e.body(all, b, Governor.MID, world, 10, -1, 3, 1f, 0, 0, 1, 0, false, false);
        int c = e.body(culled, b, Governor.MID, world, 10, -1, 3, 1f, 0, 0, 1, 0, true, false);
        assertEquals(BodyEmitter.vertices(b, Governor.MID), a);
        assertTrue(c < a * 0.7 && c > a * 0.3, "culled " + c + " of " + a);
        // A lost arm hides its parts and draws a stump.
        Count lost = new Count();
        int l = e.body(lost, b, Governor.MID, world, 10, -1, 3, 1f, 0, 0, 1, AgentEvents.LOST_ARM_L, false, true);
        int armVerts = 0;
        for (int p = 0; p < b.parts; p++)
            if (b.role[p] == BakedBody.ARM_UPPER_L || b.role[p] == BakedBody.ARM_LOWER_L) armVerts += BodyEmitter.meshes(b, Governor.MID)[p].vertices();
        assertTrue(armVerts > 0);
        assertEquals(a - armVerts + 4, l, "one flat cap quad where the arm was cut");
    }

    @Test
    void aWholeFrameAllocatesNothing() throws IOException {
        BakeCache cache = new BakeCache(512, BakeMeshTest.pool(), 2);
        CrowdFrame f = new CrowdFrame();
        f.cache(cache);
        int n = 300;
        long[] seeds = new long[BakeMeshTest.KINDS.length];
        for (int i = 0; i < seeds.length; i++) seeds[i] = BakeMeshTest.KINDS[i].stamp(7 + i);
        for (int i = 0; i < n; i++) {
            int s = f.bodies.add(i + 1, 5);
            f.bodies.seed[s] = seeds[i % seeds.length];
            f.bodies.hasSeed[s] = true;
            f.bodies.state[s] = (byte) (i % 5);
            if (i % 3 == 0) {
                // Crowd wounds: 100 wounded (kept blows as decals, a Broken arm hanging, some limbs and halves gone).
                f.bodies.setHits(s, new int[]{AgentEvents.hit(AgentEvents.LOST_ARM_L, 5, 20, 0, 1, 1, true),
                        AgentEvents.hit(0, 0, 14, -3, 13, 3, false), AgentEvents.hit(AgentEvents.LOST_LEG_R, -2, 6, 1, 30, 3, false)});
                f.bodies.broken[s] = (byte) AgentEvents.LOST_ARM_L;
                if (i % 9 == 0) f.bodies.lost[s] = AgentEvents.LOST_ARM_R;
                if (i % 27 == 0) f.bodies.lost[s] = AgentEvents.LOST_HALF;
            }
        }
        // Bake everything on this thread first (pump with a direct executor until nothing is pending).
        java.util.concurrent.Executor direct = Runnable::run;
        Count sink = new Count();
        CrowdFrame.Draw draw = new CrowdFrame.Draw() {
            @Override
            public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                             int overlay, float alpha, float mask, int lost) {
                sink.n += BodyEmitterHolder.E.body(sink, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, x * x + z * z > 36, true);
            }

            @Override
            public void wounds(int[] pos, int[] aux, int off, int nn) {
                BodyEmitterHolder.E.decals(pos, aux, off, nn);
            }
        };
        BodyEmitterHolder.E.view(I34, I33);
        CrowdFrame.Light light = (x, y, z) -> 0xF000F0;
        long gt = 1000;
        for (int warm = 0; warm < 400; warm++) {
            feed(f, gt, n);
            cache.pump(direct);
            f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, draw, light);
            gt++;
        }
        assertEquals(0, cache.pending());
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long bytes = 0;
        for (int i = 0; i < 200; i++) {
            feed(f, gt, n);   // packets: outside the measured frame, as in game
            long before = mx.getCurrentThreadAllocatedBytes();
            f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, draw, light);
            bytes += mx.getCurrentThreadAllocatedBytes() - before;
            gt++;
        }
        assertTrue(f.drawn > 100, "drawn " + f.drawn);
        assertEquals(0, bytes, "bytes allocated over 200 frames");
    }

    private static final class BodyEmitterHolder {
        static final BodyEmitter E = new BodyEmitter();
    }

    /** Every body walks a circle round the camera; samples every 4 ticks. */
    static void feed(CrowdFrame f, long gt, int n) {
        if (gt % 4 != 0) return;
        f.bodies.clock((int) gt + 2, gt);
        for (int i = 0; i < n; i++) {
            double r = 3 + (i * 37 % 120), a = i * 0.7 + gt * 0.1 / r;
            f.bodies.sample(i, (int) gt + 2, (float) (Math.cos(a) * r), 64, (float) (Math.sin(a) * r), (float) (a + Math.PI / 2));
            f.bodies.seenAt[i] = gt;
        }
    }

    // ---------------------------------------------------------------------------------------------- R4: transitions

    @Test
    void ditherMasksOfOneThresholdCoverEveryPixelOnce() {
        assertEquals(255, CrowdFrame.maskAlpha(1));
        for (int cell = 0; cell < 16; cell++) assertTrue(CrowdFrame.maskKeeps(255, cell));
        for (int k = 1; k < 16; k++) {
            float th = k / 16f;
            int in = CrowdFrame.maskAlpha(th), out = CrowdFrame.maskAlpha(-th);
            int kept = 0;
            for (int cell = 0; cell < 16; cell++) {
                boolean a = CrowdFrame.maskKeeps(in, cell), b = CrowdFrame.maskKeeps(out, cell);
                assertTrue(a ^ b, "threshold " + th + ", cell " + cell + ": in " + a + ", out " + b);
                if (a) kept++;
            }
            assertEquals(k, kept, "the in mask keeps its share");
        }
        // Anywhere between, the two masks disagree on at most one cell of the 16 (8-bit alpha).
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < 2000; i++) {
            float th = 0.01f + r.nextFloat() * 0.98f;
            int in = CrowdFrame.maskAlpha(th), out = CrowdFrame.maskAlpha(-th), bad = 0;
            for (int cell = 0; cell < 16; cell++) if (CrowdFrame.maskKeeps(in, cell) == CrowdFrame.maskKeeps(out, cell)) bad++;
            assertTrue(bad <= 1, "threshold " + th);
        }
        // A clear texel (alpha 0) never shows.
        for (int cell = 0; cell < 16; cell++) assertFalse(CrowdFrame.maskKeeps(0, cell));
    }

    /** Draws recorded for one frame: tier, alpha, mask. */
    private static final class Rec implements CrowdFrame.Draw {
        final java.util.List<float[]> calls = new java.util.ArrayList<>();

        @Override
        public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int light,
                         int overlay, float alpha, float mask, int lost) {
            calls.add(new float[]{tier, alpha, mask});
        }
    }

    private static CrowdFrame one(BakeCache cache, long seed) {
        CrowdFrame f = new CrowdFrame();
        f.cache(cache);
        int s = f.bodies.add(1, 5);
        f.bodies.seed[s] = seed;
        f.bodies.hasSeed[s] = true;
        return f;
    }

    private static void place(CrowdFrame f, long gt, float x) {
        if (gt % 4 != 0) return;
        f.bodies.clock((int) gt + 2, gt);
        f.bodies.sample(0, (int) gt + 2, x, 64, 0, 0);
        f.bodies.seenAt[0] = gt;
    }

    @Test
    void aTierChangeCrossDissolvesForSixTicks() throws IOException {
        BakeCache cache = new BakeCache(64, BakeMeshTest.pool(), 2);
        CrowdFrame f = one(cache, BakeMeshTest.KINDS[0].stamp(11));
        // The GPU path's rules: batched cuts instead where the body's mid isn't smaller than its full (same mesh).
        f.gpu = true;
        java.util.concurrent.Executor direct = Runnable::run;
        Rec rec = new Rec();
        CrowdFrame.Light light = (x, y, z) -> 0xF000F0;
        long gt = 1000;
        double camX = 0;
        // Settle at 40 blocks (FULL), well past the hold.
        for (int i = 0; i < 200; i++, gt++) {
            place(f, gt, 40);
            cache.pump(direct);
            rec.calls.clear();
            f.frame(gt, gt + 0.5f, camX, 64, 0, false, false, rec, light);
        }
        assertEquals(1, rec.calls.size());
        assertEquals(Governor.FULL, (int) rec.calls.get(0)[0]);
        // Step back past the FULL line's hysteresis: MID, the change seen as both tiers for 6 ticks.
        camX = 40 - Governor.FULL_R * (1 + Governor.HYST) - 6;
        int twice = 0, after = 0;
        float lastIn = -1;
        for (int i = 0; i < 20; i++, gt++) {
            place(f, gt, 40);
            rec.calls.clear();
            f.frame(gt, gt + 0.5f, camX, 64, 0, false, false, rec, light);
            if (rec.calls.size() == 2) {
                twice++;
                float[] nw = rec.calls.get(0), old = rec.calls.get(1);
                assertEquals(Governor.MID, (int) nw[0]);
                assertEquals(Governor.FULL, (int) old[0]);
                assertEquals(1, nw[1], "the new tier is opaque at once (blending backends)");
                assertTrue(old[1] > 0 && old[1] < 1, "the old tier fades");
                assertTrue(nw[2] >= 0 && nw[2] < 1, "an in mask");
                // The out mask of the same threshold (at threshold 0, its first frame, that is all of it).
                if (nw[2] == 0) assertEquals(1, old[2]);
                else assertEquals(nw[2], -old[2], 1e-5, "of one threshold");
                assertTrue(nw[2] > lastIn || nw[2] == 0 && lastIn < 0, "the new tier's share grows");
                lastIn = nw[2];
            } else {
                assertEquals(1, rec.calls.size());
                if (twice > 0) {
                    after++;
                    assertEquals(Governor.MID, (int) rec.calls.get(0)[0]);
                    assertEquals(1, rec.calls.get(0)[1]);
                }
            }
        }
        assertTrue(twice >= 5 && twice <= 7, "dissolve frames " + twice);
        assertTrue(after > 0);
        assertEquals(0, f.dissolving);
    }

    @Test
    void aBodyNewPastThirtyTwoBlocksFadesIn() throws IOException {
        BakeCache cache = new BakeCache(64, BakeMeshTest.pool(), 2);
        long seed = BakeMeshTest.KINDS[1].stamp(12);
        java.util.concurrent.Executor direct = Runnable::run;
        CrowdFrame.Light light = (x, y, z) -> 0xF000F0;
        for (float at : new float[]{50, 10}) {
            CrowdFrame f = one(cache, seed);
            Rec rec = new Rec();
            long gt = 2000;
            java.util.List<Float> alphas = new java.util.ArrayList<>();
            for (int i = 0; i < 40; i++, gt++) {
                place(f, gt, at);
                cache.pump(direct);
                rec.calls.clear();
                f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, rec, light);
                if (!rec.calls.isEmpty()) alphas.add(rec.calls.get(0)[1]);
            }
            assertFalse(alphas.isEmpty());
            if (at > CrowdFrame.FADE_IN_FROM) {
                assertTrue(alphas.get(0) < 0.2f, "first drawn alpha " + alphas.get(0));
                for (int i = 1; i < alphas.size(); i++) assertTrue(alphas.get(i) >= alphas.get(i - 1));
                assertEquals(1f, alphas.get(alphas.size() - 1));
                int faint = 0;
                for (float a : alphas) if (a < 1) faint++;
                assertTrue(faint >= 9 && faint <= 11, "faint frames " + faint);
            } else {
                for (float a : alphas) assertEquals(1f, a, "near bodies show at once (hand-offs from entities)");
            }
        }
    }

    @Test
    void aCulledBodyKeepsItsTier() throws IOException {
        BakeCache cache = new BakeCache(64, BakeMeshTest.pool(), 2);
        CrowdFrame f = one(cache, BakeMeshTest.KINDS[2].stamp(13));
        java.util.concurrent.Executor direct = Runnable::run;
        Rec rec = new Rec();
        CrowdFrame.Light light = (x, y, z) -> 0xF000F0;
        long gt = 3000;
        for (int i = 0; i < 100; i++, gt++) {
            place(f, gt, 30);
            cache.pump(direct);
            f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, rec, light);
        }
        byte before = f.bodies.tier[0];
        assertNotEquals(Governor.NONE, before);
        // Look away (a frustum that takes nothing): not drawn, tier kept; look back: drawn at once, no change.
        float[] none = new float[16];
        none[15] = -1;   // w = -1 everywhere: every plane test fails
        f.frustum.set(none);
        for (int i = 0; i < 30; i++, gt++) {
            place(f, gt, 30);
            rec.calls.clear();
            f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, rec, light);
            assertTrue(rec.calls.isEmpty());
            assertEquals(before, f.bodies.tier[0]);
        }
        f.frustum.all();
        place(f, gt, 30);
        rec.calls.clear();
        f.frame(gt, gt + 0.5f, 0, 64, 0, false, false, rec, light);
        assertEquals(1, rec.calls.size());
        assertEquals(before, (int) rec.calls.get(0)[0]);
        assertEquals(1, rec.calls.get(0)[1]);
        assertEquals(0, f.flips);
    }
}
