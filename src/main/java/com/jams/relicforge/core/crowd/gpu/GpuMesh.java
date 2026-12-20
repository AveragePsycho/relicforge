package com.jams.relicforge.core.crowd.gpu;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.crowd.BodyEmitter;

/**
 * One body's meshes at one tier as a single vertex list for the GPU path (horde rework W3): every part's quads in part
 * space (pixels), each vertex tagged with its part so the vertex shader picks that part's matrix from the {@link Palette},
 * and after each part that can be lost, its stump box (shown only while the part is lost). Written once when the mesh is
 * uploaded, never per frame.
 *
 * <p>Order matches {@link BodyEmitter} with culling off: part by part, quads in mesh order, then the part's stump. Drop
 * the vertices of hidden parts and of stumps not shown and what is left is the emitter's output, vertex for vertex.
 */
public final class GpuMesh {
    /** The part tag: part index in the low 5 bits, STUMP set on stump vertices. */
    public static final int PART_MASK = 31, STUMP = 32;
    /**
     * Tag bits on a mould quad's vertices, and on a face decal's (with MOULD): the shader brings them in toward their
     * face by the instance's lift scale (BodyBaker.liftBack), as the CPU drawers do.
     */
    public static final int MOULD = 64, DECAL = 128;
    /** Vertices of one stump box (6 faces). */
    public static final int STUMP_VERTICES = 24;

    /** Where vertices go (Flywheel's vertex list in game, arrays in tests). {@code rgb} 0xRRGGBB, alpha is 255. */
    public interface Out {
        void vertex(int i, float x, float y, float z, int rgb, float u, float v, int part, boolean glow,
                    float nx, float ny, float nz);
    }

    private GpuMesh() {}

    /** Whether a part gets a stump box (it can be lost: a limb or the head). */
    public static boolean losable(BakedBody body, int p) {
        return BodyEmitter.lostRole(body.role[p], -1);
    }

    public static int vertices(BakedBody body, int tier) {
        BakedMesh[] meshes = BodyEmitter.meshes(body, tier);
        int n = 0;
        int parts = Math.min(body.parts, Palette.MAX_PARTS);
        for (int p = 0; p < parts; p++) {
            n += meshes[p].quads * 4;
            if (losable(body, p)) n += STUMP_VERTICES;
        }
        return n;
    }

    /** Writes every vertex of the tier's meshes; returns the count (= {@link #vertices}). */
    public static int write(BakedBody body, int tier, Out out) {
        BakedMesh[] meshes = BodyEmitter.meshes(body, tier);
        int parts = Math.min(body.parts, Palette.MAX_PARTS);
        int n = 0;
        for (int p = 0; p < parts; p++) {
            BakedMesh mesh = meshes[p];
            float[] q = mesh.q;
            for (int i = 0, o = 0; i < mesh.quads; i++, o += BakedMesh.STRIDE) {
                float nx = q[o], ny = q[o + 1], nz = q[o + 2];
                int rgb = Float.floatToRawIntBits(q[o + BakedMesh.COLOUR]) & 0xFFFFFF;
                int fl = mesh.flags[i];
                boolean glow = (fl & BakedMesh.GLOW) != 0;
                int tag = p | ((fl & BakedMesh.MOULD) != 0 ? MOULD : 0) | ((fl & BakedMesh.DECAL) != 0 ? DECAL : 0);
                for (int k = 0; k < 4; k++) {
                    int cc = o + 3 + k * 5;
                    out.vertex(n++, q[cc], q[cc + 1], q[cc + 2], rgb, q[cc + 3], q[cc + 4], tag, glow, nx, ny, nz);
                }
            }
            if (losable(body, p)) {
                float[] t = STUMP_BOX;
                for (int f = 0; f < 6; f++) {
                    int o = f * 15;
                    for (int k = 0; k < 4; k++) {
                        int cc = o + 3 + k * 3;
                        out.vertex(n++, t[cc], t[cc + 1], t[cc + 2], BodyEmitter.STUMP_RGB, BodyBaker.WHITE_U, BodyBaker.WHITE_V,
                                p | STUMP, false, t[o], t[o + 1], t[o + 2]);
                    }
                }
            }
        }
        return n;
    }

    /** BodyEmitter's stump: a 3 x 1 x 3 pixel box just below the joint, six faces: normal, then four corners. */
    static final float[] STUMP_BOX = stumpBox();

    private static float[] stumpBox() {
        float x0 = -1.5f, x1 = 1.5f, y0 = -1f, y1 = 0f, z0 = -1.5f, z1 = 1.5f;
        return new float[]{
                -1, 0, 0, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1,
                1, 0, 0, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0,
                0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1,
                0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0,
                0, 0, -1, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0,
                0, 0, 1, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1};
    }
}
