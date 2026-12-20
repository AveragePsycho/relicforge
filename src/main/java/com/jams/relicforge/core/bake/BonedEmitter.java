package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.crowd.BodyEmitter;

/**
 * Writes one bone's baked mesh as entity-format vertices (horde rework W7, for {@link BonedBody}): the crowd emitter's
 * loop (W2) with the bone's frame given whole. One 3x4 position matrix and one 3x3 normal matrix per bone, the normal
 * turned once per quad, 9 multiplies and 3 adds per corner, no allocation.
 */
public final class BonedEmitter {
    private BonedEmitter() {}

    public static final int FULL_BRIGHT = 0xF000F0;

    /**
     * @param m   3x4 row-major: bone space (pixels) to the pose stack's space
     * @param n   3x3 row-major normal matrix for the bone
     * @param r   the colour non-skin quads are multiplied by (the renderer's), likewise g, b; {@code a} alpha
     * @param sr  the colour skin quads are multiplied by (renderer's colour times the body's skin colour), likewise sg, sb
     * @return vertices written
     */
    public static int mesh(BodyEmitter.VertexSink sink, BakedMesh mesh, float[] m, float[] n, int light, int overlay,
                           float r, float g, float b, float a, float sr, float sg, float sb) {
        return mesh(sink, mesh, m, n, light, overlay, r, g, b, a, sr, sg, sb, false);
    }

    /**
     * As above; with {@code cull}, quads facing away from the camera (at the origin of the pose space: a perspective
     * view) are skipped. Only for an opaque body seen from outside it: every atlas texel is opaque and every box is
     * closed, so a face turned away is always behind the box's own front (faces on inverted axes and carved quads,
     * flagged NOCULL, are always drawn).
     */
    public static int mesh(BodyEmitter.VertexSink sink, BakedMesh mesh, float[] m, float[] n, int light, int overlay,
                           float r, float g, float b, float a, float sr, float sg, float sb, boolean cull) {
        int quads = mesh.quads;
        if (quads == 0) return 0;
        float m00 = m[0], m01 = m[1], m02 = m[2], m03 = m[3];
        float m10 = m[4], m11 = m[5], m12 = m[6], m13 = m[7];
        float m20 = m[8], m21 = m[9], m22 = m[10], m23 = m[11];
        float n00 = n[0], n01 = n[1], n02 = n[2], n10 = n[3], n11 = n[4], n12 = n[5], n20 = n[6], n21 = n[7], n22 = n[8];
        float[] q = mesh.q;
        byte[] flags = mesh.flags;
        int written = 0;
        // Mould and decals come in toward their face close by (camera at the origin here): BodyBaker.liftBack.
        float liftScale = BodyBaker.liftScale(Math.sqrt(m03 * m03 + m13 * m13 + m23 * m23));
        for (int i = 0, o = 0; i < quads; i++, o += BakedMesh.STRIDE) {
            float nx = q[o], ny = q[o + 1], nz = q[o + 2];
            float tnx = n00 * nx + n01 * ny + n02 * nz, tny = n10 * nx + n11 * ny + n12 * nz, tnz = n20 * nx + n21 * ny + n22 * nz;
            int fl = flags[i];
            if (cull && (fl & BakedMesh.NOCULL) == 0) {
                float x0 = q[o + 3], y0 = q[o + 4], z0 = q[o + 5];
                float ax = m00 * x0 + m01 * y0 + m02 * z0 + m03, ay = m10 * x0 + m11 * y0 + m12 * z0 + m13, az = m20 * x0 + m21 * y0 + m22 * z0 + m23;
                if (tnx * ax + tny * ay + tnz * az >= 0) continue;
            }
            int rgb = Float.floatToRawIntBits(q[o + BakedMesh.COLOUR]);
            boolean skin = (fl & BakedMesh.SKIN) != 0;
            float cr = (rgb >> 16 & 255) * (1 / 255f) * (skin ? sr : r);
            float cg = (rgb >> 8 & 255) * (1 / 255f) * (skin ? sg : g);
            float cb = (rgb & 255) * (1 / 255f) * (skin ? sb : b);
            int lt = (fl & BakedMesh.GLOW) != 0 ? FULL_BRIGHT : light;
            written += 4;
            float back = BodyBaker.liftBack(fl, liftScale);
            for (int k = 0; k < 4; k++) {
                int cc = o + 3 + k * 5;
                float px = q[cc] - nx * back, py = q[cc + 1] - ny * back, pz = q[cc + 2] - nz * back;
                sink.vertex(m00 * px + m01 * py + m02 * pz + m03, m10 * px + m11 * py + m12 * pz + m13,
                        m20 * px + m21 * py + m22 * pz + m23, cr, cg, cb, a, q[cc + 3], q[cc + 4], overlay, lt, tnx, tny, tnz);
            }
        }
        return written;
    }
}
