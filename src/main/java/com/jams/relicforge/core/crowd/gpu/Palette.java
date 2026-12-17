package com.jams.relicforge.core.crowd.gpu;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.BodyEmitter;

/**
 * The per-frame data of one body on the GPU path (horde rework W3): a palette of part matrices (row-major 3x4 each,
 * {@code B x world[part]} with {@code B = T(x, y, z) x Ry(3 pi / 2 - yaw) x S(scale / 16)}, the same body matrix as
 * {@link BodyEmitter} without the view), the hidden and stump part masks for lost limbs, and a bounding sphere. The
 * vertex shader picks a matrix by the part index each vertex carries ({@link GpuMesh}), so a body's meshes are uploaded
 * once and a frame sends 12 floats a part. All math inline on floats, no allocation.
 */
public final class Palette {
    /** Parts a palette holds. Every Bloomed has 11, stand-ins 6; a body with more draws on the batched path. */
    public static final int MAX_PARTS = 12;
    /** Floats in a palette (3 rows of 4 a part). */
    public static final int FLOATS = MAX_PARTS * 12;

    private Palette() {}

    /**
     * Writes {@code body.parts} matrices into {@code out} (12 floats each, row-major 3x4) and leaves the rest of it as
     * it was. {@code x, y, z}: the feet relative to the drawing origin (blocks); {@code yaw} as the crowd keeps it.
     */
    public static void compute(BakedBody body, float[] world, double x, double y, double z, float yaw, float[] out) {
        float th = (float) (Math.PI * 1.5 - yaw);
        float c = (float) Math.cos(th), sn = (float) Math.sin(th);
        float s = body.scale / 16f;
        // B = Ry * s (rows), translation (x, y, z).   Ry = [c 0 sn; 0 1 0; -sn 0 c].
        float b00 = c * s, b02 = sn * s, b11 = s, b20 = -sn * s, b22 = c * s;
        float b03 = (float) x, b13 = (float) y, b23 = (float) z;
        int parts = Math.min(body.parts, MAX_PARTS);
        for (int p = 0, w = 0; p < parts; p++, w += 12) {
            float w00 = world[w], w01 = world[w + 1], w02 = world[w + 2], w03 = world[w + 3];
            float w10 = world[w + 4], w11 = world[w + 5], w12 = world[w + 6], w13 = world[w + 7];
            float w20 = world[w + 8], w21 = world[w + 9], w22 = world[w + 10], w23 = world[w + 11];
            out[w] = b00 * w00 + b02 * w20;
            out[w + 1] = b00 * w01 + b02 * w21;
            out[w + 2] = b00 * w02 + b02 * w22;
            out[w + 3] = b00 * w03 + b02 * w23 + b03;
            out[w + 4] = b11 * w10;
            out[w + 5] = b11 * w11;
            out[w + 6] = b11 * w12;
            out[w + 7] = b11 * w13 + b13;
            out[w + 8] = b20 * w00 + b22 * w20;
            out[w + 9] = b20 * w01 + b22 * w21;
            out[w + 10] = b20 * w02 + b22 * w22;
            out[w + 11] = b20 * w03 + b22 * w23 + b23;
        }
    }

    /** Parts the lost mask hides (bit per part): a lost limb takes every part hanging from it, as BodyEmitter draws it. */
    public static int hiddenMask(BakedBody body, int lost) {
        if (lost == 0) return 0;
        int mask = 0;
        int parts = Math.min(body.parts, MAX_PARTS);
        for (int p = 0; p < parts; p++) {
            int pp = body.parent[p];
            if (BodyEmitter.lostRole(body.role[p], lost) || pp >= 0 && (mask >>> pp & 1) != 0) mask |= 1 << p;
        }
        return mask;
    }

    /** Hidden parts that show a stump: their parent is still there (or they are the root). */
    public static int stumpMask(BakedBody body, int hidden) {
        if (hidden == 0) return 0;
        int mask = 0;
        int parts = Math.min(body.parts, MAX_PARTS);
        for (int p = 0; p < parts; p++) {
            if ((hidden >>> p & 1) == 0) continue;
            int pp = body.parent[p];
            if (pp < 0 || (hidden >>> pp & 1) == 0) mask |= 1 << p;
        }
        return mask;
    }

    /** Radius (blocks) of a sphere round a body's middle that holds it in any pose. */
    public static float radius(BakedBody body) {
        return Math.max(body.height, body.width) * 0.75f + 0.5f;
    }
}
