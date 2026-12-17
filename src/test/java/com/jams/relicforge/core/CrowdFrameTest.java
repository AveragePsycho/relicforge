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
        assertEquals(b.vertsMid, a);
        assertTrue(c < a * 0.7 && c > a * 0.3, "culled " + c + " of " + a);
        // A lost arm hides its parts and draws a stump.
        Count lost = new Count();
        int l = e.body(lost, b, Governor.MID, world, 10, -1, 3, 1f, 0, 0, 1, AgentEvents.LOST_ARM_L, false, true);
        int armVerts = 0;
        for (int p = 0; p < b.parts; p++)
            if (b.role[p] == BakedBody.ARM_UPPER_L || b.role[p] == BakedBody.ARM_LOWER_L) armVerts += b.mid[p].vertices();
        assertTrue(armVerts > 0);
        assertEquals(a - armVerts + 24, l);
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
        }
        // Bake everything on this thread first (pump with a direct executor until nothing is pending).
        java.util.concurrent.Executor direct = Runnable::run;
        Count sink = new Count();
        CrowdFrame.Draw draw = (body, tier, world, x, y, z, yaw, light, overlay, alpha, lost) -> {
            sink.n += BodyEmitterHolder.E.body(sink, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, x * x + z * z > 36, true);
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
}
