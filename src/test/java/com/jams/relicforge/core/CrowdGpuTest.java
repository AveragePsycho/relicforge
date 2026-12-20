package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import com.jams.relicforge.core.crowd.gpu.Palette;
import com.jams.relicforge.core.horde.AgentEvents;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Horde rework W3: the GPU path (meshes uploaded once, a matrix palette a frame) draws the same vertices as the batched
 * emitter, lost limbs and stumps included, and its per-frame math allocates nothing.
 */
class CrowdGpuTest {
    private static final float[] I34 = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, I33 = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private static final int LIGHT = 0x00A000B0;

    /** x, y, z, u, v, nx, ny, nz, light, rgb per vertex. */
    static final class Rec implements BodyEmitter.VertexSink {
        float[] v = new float[10 << 16];
        int n;

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float vv, int overlay,
                           int light, float nx, float ny, float nz) {
            if (n * 10 + 10 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
            int o = n++ * 10;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            v[o] = x; v[o + 1] = y; v[o + 2] = z; v[o + 3] = u; v[o + 4] = vv;
            v[o + 5] = nx / len; v[o + 6] = ny / len; v[o + 7] = nz / len;
            v[o + 8] = Float.intBitsToFloat(light);
            v[o + 9] = Float.intBitsToFloat(Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255));
        }
    }

    /** What the vertex shader does: palette, masks, glow; vertices it collapses are left out. */
    static Rec gpu(BakedBody body, int tier, float[] rows, int hidden, int stumps) {
        return gpu(body, tier, rows, hidden, stumps, 1);
    }

    /** @param liftScale the instance's mould lift scale (BodyBaker.liftScale of its distance) */
    static Rec gpu(BakedBody body, int tier, float[] rows, int hidden, int stumps, float liftScale) {
        Rec out = new Rec();
        GpuMesh.write(body, tier, (i, x0, y0, z0, rgb, u, v, part, glow, nx, ny, nz) -> {
            // The shader brings mould and decals in toward their face (BodyBaker.liftBack).
            float back = (part & GpuMesh.MOULD) == 0 ? 0
                    : ((part & GpuMesh.DECAL) != 0 ? BodyBaker.DECAL_LIFT : BodyBaker.MOULD_LIFT) * (1 - liftScale);
            float x = x0 - nx * back, y = y0 - ny * back, z = z0 - nz * back;
            int p = part & GpuMesh.PART_MASK;
            boolean stump = (part & GpuMesh.STUMP) != 0;
            boolean show = stump ? (stumps >>> p & 1) != 0 : (hidden >>> p & 1) == 0;
            if (!show) return;
            int o = p * 12;
            float px = rows[o] * x + rows[o + 1] * y + rows[o + 2] * z + rows[o + 3];
            float py = rows[o + 4] * x + rows[o + 5] * y + rows[o + 6] * z + rows[o + 7];
            float pz = rows[o + 8] * x + rows[o + 9] * y + rows[o + 10] * z + rows[o + 11];
            float tx = rows[o] * nx + rows[o + 1] * ny + rows[o + 2] * nz;
            float ty = rows[o + 4] * nx + rows[o + 5] * ny + rows[o + 6] * nz;
            float tz = rows[o + 8] * nx + rows[o + 9] * ny + rows[o + 10] * nz;
            int light = glow ? BodyEmitter.FULL_BRIGHT : LIGHT;
            out.vertex(px, py, pz, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1, u, v, 0, light,
                    tx, ty, tz);
        });
        return out;
    }

    @Test
    void samePictureAsTheBatchedEmitter() throws IOException {
        int[] losts = {0, AgentEvents.LOST_ARM_L, AgentEvents.LOST_HEAD | AgentEvents.LOST_LEG_R,
                AgentEvents.LOST_ARM_R | AgentEvents.LOST_LEG_L | AgentEvents.LOST_ARM_L};
        int[] tiers = {Governor.FULL, Governor.MID, Governor.FAR};
        float[] rows = new float[Palette.FLOATS];
        int checked = 0;
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            assertTrue(b.parts <= Palette.MAX_PARTS, r.kind().key() + " has " + b.parts + " parts");
            float[] world = new float[b.parts * 12];
            Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, world);
            for (int tier : tiers) {
                assertEquals(GpuMesh.vertices(b, tier), GpuMesh.write(b, tier, (i, x, y, z, rgb, u, v, p, g, nx, ny, nz) -> { }));
                for (int lost : losts) {
                    double x = 3.25, y = -1.5, z = 7.75;
                    float yaw = 2.1f;
                    BodyEmitter e = new BodyEmitter();
                    e.view(I34, I33);
                    Rec want = new Rec();
                    // (Crowd wounds: the GPU draws the meshes; caps and decals go through the CPU emitter's extras.)
                    e.body(want, b, tier, world, x, y, z, yaw, LIGHT, 0, 1, lost, false, false);
                    Palette.compute(b, world, x, y, z, yaw, rows);
                    int hidden = Palette.hiddenMask(b, lost), stumps = Palette.stumpMask(b, hidden);
                    double my = y + b.height * 0.5;
                    Rec got = gpu(b, tier, rows, hidden, 0, BodyBaker.liftScale(Math.sqrt(x * x + my * my + z * z)));
                    assertEquals(4 * Integer.bitCount(stumps), e.extras(new Rec(), b, tier, world, x, y, z, yaw, LIGHT, 0, 1, lost));
                    String at = r.kind().key() + " tier " + tier + " lost " + lost;
                    assertEquals(want.n, got.n, at + ": vertex count");
                    for (int i = 0; i < want.n * 10; i++) {
                        int k = i % 10;
                        if (k >= 8) {
                            assertEquals(Float.floatToRawIntBits(want.v[i]), Float.floatToRawIntBits(got.v[i]),
                                    at + ": vertex " + i / 10 + (k == 8 ? " light" : " colour"));
                        } else {
                            assertEquals(want.v[i], got.v[i], k < 3 ? 2e-4 : 1e-4, at + ": vertex " + i / 10 + " value " + k);
                        }
                    }
                    checked += want.n;
                }
            }
        }
        assertTrue(checked > 10000, "checked " + checked);
    }

    @Test
    void masksFollowTheBodyTree() throws IOException {
        BakedBody b = BakeMeshTest.refs().get(0).baked();
        assertEquals(0, Palette.hiddenMask(b, 0));
        int hidden = Palette.hiddenMask(b, AgentEvents.LOST_ARM_L);
        int upper = b.part(BakedBody.ARM_UPPER_L), lower = b.part(BakedBody.ARM_LOWER_L);
        assertTrue((hidden >>> upper & 1) != 0 && (hidden >>> lower & 1) != 0);
        int stumps = Palette.stumpMask(b, hidden);
        assertEquals(1 << upper, stumps, "one stump, at the shoulder");
    }

    @Test
    void paletteAllocatesNothing() throws IOException {
        BakedBody b = BakeMeshTest.refs().get(0).baked();
        float[] world = new float[b.parts * 12], rows = new float[Palette.FLOATS];
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, world);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        int sink = 0;
        for (int i = 0; i < 20000; i++) {
            Palette.compute(b, world, i, 1, 2, i * 0.01f, rows);
            sink += Palette.stumpMask(b, Palette.hiddenMask(b, i & 31));
        }
        long a0 = mx.getCurrentThreadAllocatedBytes();
        long t0 = System.nanoTime();
        for (int i = 0; i < 100000; i++) {
            Palette.compute(b, world, i, 1, 2, i * 0.01f, rows);
            sink += Palette.stumpMask(b, Palette.hiddenMask(b, i & 31));
        }
        long ns = System.nanoTime() - t0;
        long bytes = mx.getCurrentThreadAllocatedBytes() - a0;
        System.out.printf("palette + masks: %.0f ns a body (%d)%n", ns / 1e5, sink);
        assertEquals(0, bytes);
    }

    /** Face culling (R4c: tested in part space) drops exactly the quads that face away from the camera. */
    @Test
    void culledQuadsAreTheOnesFacingAway() throws Exception {
        int[] tiers = {Governor.FULL, Governor.MID, Governor.FAR};
        int checked = 0;
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) {
            BakedBody b = r.baked();
            float[] world = new float[b.parts * 12];
            Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, world);
            for (int tier : tiers) {
                double x = 9.25, y = -1.5, z = 7.75;
                BodyEmitter e = new BodyEmitter();
                e.view(I34, I33);
                Rec all = new Rec();
                e.body(all, b, tier, world, x, y, z, 2.1f, LIGHT, 0, 1, 0, false, true);
                int front = 0, edge = 0;
                for (int q = 0; q < all.n / 4; q++) {
                    int o = q * 40;
                    // The camera is at the origin: a quad faces it when (corner . normal) < 0.
                    double dot = all.v[o] * all.v[o + 5] + all.v[o + 1] * all.v[o + 6] + all.v[o + 2] * all.v[o + 7];
                    if (Math.abs(dot) < 1e-3) edge++;
                    else if (dot < 0) front++;
                }
                Rec culled = new Rec();
                e.body(culled, b, tier, world, x, y, z, 2.1f, LIGHT, 0, 1, 0, true, true);
                String at = r.kind().key() + " tier " + tier;
                assertTrue(culled.n / 4 >= front && culled.n / 4 <= front + edge,
                        at + ": " + culled.n / 4 + " quads kept, " + front + " face the camera (+" + edge + " edge-on)");
                assertTrue(culled.n < all.n, at + ": nothing culled");
                checked++;
            }
        }
        assertTrue(checked > 0);
    }
}
