package com.jams.relicforge.core.bake;

/**
 * Which coat quads (the Bloom's mould patches and the plain head's eyes and mouth, {@link BakedMesh#MOULD}) stay on a
 * carved cube. A carve re-meshes the whole cube it touches, so the coat that lay on it has to be put back: a quad stays
 * when the carved surface still runs under every part of it, at the face it lay on; a quad over any part of a wound is
 * left out. So a blow to the face takes the patch or the eye it opened and nothing else (Jams's playtest 2026-12-20:
 * a hit on the head blanked the whole face).
 */
public final class CoatCover {
    private CoatCover() {}

    /** Sample spacing over a coat quad, pixels. */
    static final float STEP = 0.5f;
    /** How far off the face plane a surface quad may lie and still carry the coat, pixels. */
    static final float PLANE_TOL = 0.05f;

    /**
     * The coat quads of {@code coat} (quad indices whose flag has MOULD) that lie wholly over the surface quads of
     * {@code surface} (same space), as a new mesh. Quads without the MOULD flag in {@code coat} are skipped.
     */
    public static BakedMesh kept(BakedMesh coat, BakedMesh surface) {
        BakedMesh.Builder b = new BakedMesh.Builder();
        for (int i = 0; i < coat.quads; i++) {
            if ((coat.flags[i] & BakedMesh.MOULD) == 0) continue;
            if (covered(coat, i, surface)) b.copy(coat, i);
        }
        return b.build();
    }

    /** Whether coat quad i lies wholly over surface quads coplanar with the face under it. */
    public static boolean covered(BakedMesh coat, int i, BakedMesh surface) {
        float[] q = coat.q;
        int o = i * BakedMesh.STRIDE;
        float nx = q[o], ny = q[o + 1], nz = q[o + 2];
        float lift = (coat.flags[i] & BakedMesh.DECAL) != 0 ? BodyBaker.DECAL_LIFT : BodyBaker.MOULD_LIFT;
        float c0x = q[o + 3] - nx * lift, c0y = q[o + 4] - ny * lift, c0z = q[o + 5] - nz * lift;
        float c1x = q[o + 8] - nx * lift, c1y = q[o + 9] - ny * lift, c1z = q[o + 10] - nz * lift;
        float c3x = q[o + 18] - nx * lift, c3y = q[o + 19] - ny * lift, c3z = q[o + 20] - nz * lift;
        float plane = nx * c0x + ny * c0y + nz * c0z;
        // The surface quads in that plane, facing the same way.
        int[] on = new int[Math.max(1, surface.quads)];
        int n = 0;
        float[] s = surface.q;
        for (int k = 0; k < surface.quads; k++) {
            int so = k * BakedMesh.STRIDE;
            if ((surface.flags[k] & BakedMesh.MOULD) != 0) continue;
            if (s[so] * nx + s[so + 1] * ny + s[so + 2] * nz < 0.99f) continue;
            float d = s[so + 3] * nx + s[so + 4] * ny + s[so + 5] * nz;
            if (Math.abs(d - plane) > PLANE_TOL) continue;
            on[n++] = k;
        }
        if (n == 0) return false;
        float ax = c1x - c0x, ay = c1y - c0y, az = c1z - c0z, bx = c3x - c0x, by = c3y - c0y, bz = c3z - c0z;
        int na = Math.max(1, (int) Math.ceil(Math.sqrt(ax * ax + ay * ay + az * az) / STEP));
        int nb = Math.max(1, (int) Math.ceil(Math.sqrt(bx * bx + by * by + bz * bz) / STEP));
        for (int u = 0; u < na; u++) {
            float fu = (u + 0.5f) / na;
            for (int v = 0; v < nb; v++) {
                float fv = (v + 0.5f) / nb;
                float px = c0x + ax * fu + bx * fv, py = c0y + ay * fu + by * fv, pz = c0z + az * fu + bz * fv;
                boolean inside = false;
                for (int k = 0; k < n && !inside; k++) inside = inQuad(s, on[k] * BakedMesh.STRIDE, px, py, pz, nx, ny, nz);
                if (!inside) return false;
            }
        }
        return true;
    }

    /** Point p (in the quad's plane) inside the convex quad at offset so, either winding. */
    private static boolean inQuad(float[] s, int so, float px, float py, float pz, float nx, float ny, float nz) {
        int sign = 0;
        for (int k = 0; k < 4; k++) {
            int a = so + 3 + k * 5, b = so + 3 + ((k + 1) & 3) * 5;
            float ex = s[b] - s[a], ey = s[b + 1] - s[a + 1], ez = s[b + 2] - s[a + 2];
            float wx = px - s[a], wy = py - s[a + 1], wz = pz - s[a + 2];
            // (e x w) . n
            float c = (ey * wz - ez * wy) * nx + (ez * wx - ex * wz) * ny + (ex * wy - ey * wx) * nz;
            if (Math.abs(c) < 1e-4f) continue;   // on the edge: counts as inside
            int sg = c > 0 ? 1 : -1;
            if (sign == 0) sign = sg;
            else if (sg != sign) return false;
        }
        return true;
    }
}
