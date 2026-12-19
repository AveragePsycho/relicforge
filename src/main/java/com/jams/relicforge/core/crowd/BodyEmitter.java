package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.horde.AgentEvents;

/**
 * Writes one posed baked body's quads as entity-format vertices (horde rework W2). All math inline on floats: one 3x4
 * body matrix per body, one 3x4 per part ({@code M x world[part]}), the normal turned once per quad, 9 multiplies and 3
 * adds per corner. No allocation.
 *
 * <p>Frames: {@code world} (Pose's output) is pixels in body space, Y up, front -Z. The body matrix is
 * {@code view x T(x, y, z) x Ry(3 pi / 2 - yaw) x S(scale / 16)}: Ry(180 - entity yaw) as a living entity's renderer
 * turns it, with the crowd's facing {@code yaw = atan2(z, x)} being entity yaw + 90 degrees; FacsimileModel undoes the
 * renderer's upside-down flip, so no flip is left here.
 */
public final class BodyEmitter {
    /** Where vertices go: BufferBuilder's one-call entity-format write in game, a byte buffer in the bench. */
    public interface VertexSink {
        void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light,
                    float nx, float ny, float nz);
    }

    public static final int FULL_BRIGHT = 0xF000F0;
    /** Stump colour: the Bloom's spore gore (GoreFluid.SPORE). */
    public static final int STUMP_RGB = 0x6E5C30;
    /** A lost-mask flag (above the AgentEvents.LOST_* bits): no stump box, the hero layer carved one (W6). */
    public static final int NO_STUMP = 1 << 8;

    // View: camera-relative world to the pose stack's space (3x4 row-major), and the normal matrix (3x3).
    private float v00 = 1, v01, v02, v03, v10, v11 = 1, v12, v13, v20, v21, v22 = 1, v23;
    private float n00 = 1, n01, n02, n10, n11 = 1, n12, n20, n21, n22 = 1;
    private boolean[] hidden = new boolean[16];

    public void view(float[] m34, float[] n33) {
        v00 = m34[0]; v01 = m34[1]; v02 = m34[2]; v03 = m34[3];
        v10 = m34[4]; v11 = m34[5]; v12 = m34[6]; v13 = m34[7];
        v20 = m34[8]; v21 = m34[9]; v22 = m34[10]; v23 = m34[11];
        n00 = n33[0]; n01 = n33[1]; n02 = n33[2];
        n10 = n33[3]; n11 = n33[4]; n12 = n33[5];
        n20 = n33[6]; n21 = n33[7]; n22 = n33[8];
    }

    /**
     * The tier a body really draws: FULL falls back to MID while the full bake is out, and MID draws the full mesh
     * when the mid isn't smaller (the lead's rule 2026-12-19: such a body has no mid).
     */
    public static int drawTier(BakedBody body, int tier) {
        if (tier == Governor.FULL && body.full == null) return Governor.MID;
        if (tier == Governor.MID && body.full != null && body.vertsMid >= body.vertsFull) return Governor.FULL;
        return tier;
    }

    /** The meshes a tier draws. */
    public static BakedMesh[] meshes(BakedBody body, int tier) {
        return switch (drawTier(body, tier)) {
            case Governor.FULL -> body.full;
            case Governor.MID -> body.mid;
            default -> body.far;
        };
    }

    /** Vertex count of a tier's meshes. */
    public static int vertices(BakedBody body, int tier) {
        return switch (tier >= Governor.SKIP ? Governor.SKIP : drawTier(body, tier)) {
            case Governor.FULL -> body.vertsFull;
            case Governor.MID -> body.vertsMid;
            case Governor.FAR -> body.vertsFar;
            default -> 0;
        };
    }

    /**
     * One body. {@code x, y, z}: its feet, camera-relative; {@code cull}: skip quads facing away (bodies past 6 blocks;
     * nearer, both sides stay because of 1-px strips); {@code stumps}: draw a stump where a lost limb was. Returns the
     * vertices written.
     */
    public int body(VertexSink sink, BakedBody body, int tier, float[] world, double x, double y, double z, float yaw,
                    int light, int overlay, float alpha, int lost, boolean cull, boolean stumps) {
        BakedMesh[] meshes = meshes(body, tier);
        float th = (float) (Math.PI * 1.5 - yaw);
        float c = (float) Math.cos(th), sn = (float) Math.sin(th);
        float s = body.scale / 16f;
        float fx = (float) x, fy = (float) y, fz = (float) z;
        // B = V3 * Ry * s, translation V3 * (x, y, z) + Vt.   Ry = [c 0 sn; 0 1 0; -sn 0 c].
        float b00 = (v00 * c - v02 * sn) * s, b01 = v01 * s, b02 = (v00 * sn + v02 * c) * s;
        float b10 = (v10 * c - v12 * sn) * s, b11 = v11 * s, b12 = (v10 * sn + v12 * c) * s;
        float b20 = (v20 * c - v22 * sn) * s, b21 = v21 * s, b22 = (v20 * sn + v22 * c) * s;
        float b03 = v00 * fx + v01 * fy + v02 * fz + v03;
        float b13 = v10 * fx + v11 * fy + v12 * fz + v13;
        float b23 = v20 * fx + v21 * fy + v22 * fz + v23;
        // N = Nview * Ry.
        float k00 = n00 * c - n02 * sn, k01 = n01, k02 = n00 * sn + n02 * c;
        float k10 = n10 * c - n12 * sn, k11 = n11, k12 = n10 * sn + n12 * c;
        float k20 = n20 * c - n22 * sn, k21 = n21, k22 = n20 * sn + n22 * c;

        int parts = body.parts;
        if ((lost & NO_STUMP) != 0) {
            stumps = false;
            lost &= ~NO_STUMP;
        }
        boolean anyLost = lost != 0;
        if (anyLost) markHidden(body, lost);
        int written = 0;
        for (int p = 0; p < parts; p++) {
            if (anyLost && hidden[p]) {
                if (stumps && (body.parent[p] < 0 || !hidden[body.parent[p]])) written += stump(sink, world, p,
                        b00, b01, b02, b03, b10, b11, b12, b13, b20, b21, b22, b23, k00, k01, k02, k10, k11, k12, k20, k21, k22,
                        light, overlay, alpha);
                continue;
            }
            BakedMesh mesh = meshes[p];
            int quads = mesh.quads;
            if (quads == 0) continue;
            int w = p * 12;
            float w00 = world[w], w01 = world[w + 1], w02 = world[w + 2], w03 = world[w + 3];
            float w10 = world[w + 4], w11 = world[w + 5], w12 = world[w + 6], w13 = world[w + 7];
            float w20 = world[w + 8], w21 = world[w + 9], w22 = world[w + 10], w23 = world[w + 11];
            // MP = B * W.
            float m00 = b00 * w00 + b01 * w10 + b02 * w20, m01 = b00 * w01 + b01 * w11 + b02 * w21, m02 = b00 * w02 + b01 * w12 + b02 * w22;
            float m10 = b10 * w00 + b11 * w10 + b12 * w20, m11 = b10 * w01 + b11 * w11 + b12 * w21, m12 = b10 * w02 + b11 * w12 + b12 * w22;
            float m20 = b20 * w00 + b21 * w10 + b22 * w20, m21 = b20 * w01 + b21 * w11 + b22 * w21, m22 = b20 * w02 + b21 * w12 + b22 * w22;
            float m03 = b00 * w03 + b01 * w13 + b02 * w23 + b03;
            float m13 = b10 * w03 + b11 * w13 + b12 * w23 + b13;
            float m23 = b20 * w03 + b21 * w13 + b22 * w23 + b23;
            // NP = N * W3.
            float q00 = k00 * w00 + k01 * w10 + k02 * w20, q01 = k00 * w01 + k01 * w11 + k02 * w21, q02 = k00 * w02 + k01 * w12 + k02 * w22;
            float q10 = k10 * w00 + k11 * w10 + k12 * w20, q11 = k10 * w01 + k11 * w11 + k12 * w21, q12 = k10 * w02 + k11 * w12 + k12 * w22;
            float q20 = k20 * w00 + k21 * w10 + k22 * w20, q21 = k20 * w01 + k21 * w11 + k22 * w21, q22 = k20 * w02 + k21 * w12 + k22 * w22;
            // The camera (v03..v23 in the pose stack's space) in this part's own space, once a part: then a quad
            // faces away when (corner - camera) . normal >= 0 in mesh space, 3 multiplies before any transform
            // (R4c). Exact for any part matrix (it is the inverse-transpose normal test); a singular part draws all.
            boolean partCull = false;
            float ex = 0, ey = 0, ez = 0;
            if (cull) {
                float c00 = m11 * m22 - m12 * m21, c01 = m02 * m21 - m01 * m22, c02 = m01 * m12 - m02 * m11;
                float det = m00 * c00 + m10 * c01 + m20 * c02;
                if (Math.abs(det) > 1e-12f) {
                    float id = 1 / det;
                    float c10 = m12 * m20 - m10 * m22, c11 = m00 * m22 - m02 * m20, c12 = m02 * m10 - m00 * m12;
                    float c20 = m10 * m21 - m11 * m20, c21 = m01 * m20 - m00 * m21, c22 = m00 * m11 - m01 * m10;
                    float dx = v03 - m03, dy = v13 - m13, dz = v23 - m23;
                    ex = (c00 * dx + c01 * dy + c02 * dz) * id;
                    ey = (c10 * dx + c11 * dy + c12 * dz) * id;
                    ez = (c20 * dx + c21 * dy + c22 * dz) * id;
                    partCull = true;
                }
            }
            float[] q = mesh.q;
            byte[] flags = mesh.flags;
            for (int i = 0, o = 0; i < quads; i++, o += BakedMesh.STRIDE) {
                float nx = q[o], ny = q[o + 1], nz = q[o + 2];
                float x0 = q[o + 3], y0 = q[o + 4], z0 = q[o + 5];
                if (partCull && nx * (x0 - ex) + ny * (y0 - ey) + nz * (z0 - ez) >= 0) continue;
                float ax = m00 * x0 + m01 * y0 + m02 * z0 + m03;
                float ay = m10 * x0 + m11 * y0 + m12 * z0 + m13;
                float az = m20 * x0 + m21 * y0 + m22 * z0 + m23;
                float tnx = q00 * nx + q01 * ny + q02 * nz, tny = q10 * nx + q11 * ny + q12 * nz, tnz = q20 * nx + q21 * ny + q22 * nz;
                int rgb = Float.floatToRawIntBits(q[o + BakedMesh.COLOUR]);
                float r = (rgb >> 16 & 255) * (1 / 255f), g = (rgb >> 8 & 255) * (1 / 255f), bl = (rgb & 255) * (1 / 255f);
                int lt = (flags[i] & BakedMesh.GLOW) != 0 ? FULL_BRIGHT : light;
                sink.vertex(ax, ay, az, r, g, bl, alpha, q[o + 6], q[o + 7], overlay, lt, tnx, tny, tnz);
                for (int k = 1; k < 4; k++) {
                    int cc = o + 3 + k * 5;
                    float px = q[cc], py = q[cc + 1], pz = q[cc + 2];
                    sink.vertex(m00 * px + m01 * py + m02 * pz + m03, m10 * px + m11 * py + m12 * pz + m13,
                            m20 * px + m21 * py + m22 * pz + m23, r, g, bl, alpha, q[cc + 3], q[cc + 4], overlay, lt, tnx, tny, tnz);
                }
                written += 4;
            }
        }
        return written;
    }

    /** Marks parts hidden by the lost mask (a lost limb takes every part hanging from it). */
    private void markHidden(BakedBody body, int lost) {
        if (hidden.length < body.parts) hidden = new boolean[body.parts * 2];
        for (int p = 0; p < body.parts; p++) {
            boolean h = lostRole(body.role[p], lost);
            int pp = body.parent[p];
            hidden[p] = h || pp >= 0 && hidden[pp];
        }
    }

    public static boolean lostRole(byte role, int lost) {
        return switch (role) {
            case BakedBody.ARM_UPPER_L, BakedBody.ARM_LOWER_L -> (lost & AgentEvents.LOST_ARM_L) != 0;
            case BakedBody.ARM_UPPER_R, BakedBody.ARM_LOWER_R -> (lost & AgentEvents.LOST_ARM_R) != 0;
            case BakedBody.LEG_UPPER_L, BakedBody.LEG_LOWER_L -> (lost & AgentEvents.LOST_LEG_L) != 0;
            case BakedBody.LEG_UPPER_R, BakedBody.LEG_LOWER_R -> (lost & AgentEvents.LOST_LEG_R) != 0;
            case BakedBody.HEAD -> (lost & AgentEvents.LOST_HEAD) != 0;
            default -> false;
        };
    }

    // A 3 x 1 x 3 pixel stump box just below the joint, six faces: normal, then four corners (x, y, z).
    private static final float[] STUMP = stumpBox();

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

    private int stump(VertexSink sink, float[] world, int p,
                      float b00, float b01, float b02, float b03, float b10, float b11, float b12, float b13,
                      float b20, float b21, float b22, float b23,
                      float k00, float k01, float k02, float k10, float k11, float k12, float k20, float k21, float k22,
                      int light, int overlay, float alpha) {
        int w = p * 12;
        float w00 = world[w], w01 = world[w + 1], w02 = world[w + 2], w03 = world[w + 3];
        float w10 = world[w + 4], w11 = world[w + 5], w12 = world[w + 6], w13 = world[w + 7];
        float w20 = world[w + 8], w21 = world[w + 9], w22 = world[w + 10], w23 = world[w + 11];
        float m00 = b00 * w00 + b01 * w10 + b02 * w20, m01 = b00 * w01 + b01 * w11 + b02 * w21, m02 = b00 * w02 + b01 * w12 + b02 * w22;
        float m10 = b10 * w00 + b11 * w10 + b12 * w20, m11 = b10 * w01 + b11 * w11 + b12 * w21, m12 = b10 * w02 + b11 * w12 + b12 * w22;
        float m20 = b20 * w00 + b21 * w10 + b22 * w20, m21 = b20 * w01 + b21 * w11 + b22 * w21, m22 = b20 * w02 + b21 * w12 + b22 * w22;
        float m03 = b00 * w03 + b01 * w13 + b02 * w23 + b03;
        float m13 = b10 * w03 + b11 * w13 + b12 * w23 + b13;
        float m23 = b20 * w03 + b21 * w13 + b22 * w23 + b23;
        float q00 = k00 * w00 + k01 * w10 + k02 * w20, q01 = k00 * w01 + k01 * w11 + k02 * w21, q02 = k00 * w02 + k01 * w12 + k02 * w22;
        float q10 = k10 * w00 + k11 * w10 + k12 * w20, q11 = k10 * w01 + k11 * w11 + k12 * w21, q12 = k10 * w02 + k11 * w12 + k12 * w22;
        float q20 = k20 * w00 + k21 * w10 + k22 * w20, q21 = k20 * w01 + k21 * w11 + k22 * w21, q22 = k20 * w02 + k21 * w12 + k22 * w22;
        float r = (STUMP_RGB >> 16 & 255) / 255f, g = (STUMP_RGB >> 8 & 255) / 255f, bl = (STUMP_RGB & 255) / 255f;
        float u = BodyBaker.WHITE_U, v = BodyBaker.WHITE_V;
        float[] t = STUMP;
        for (int f = 0; f < 6; f++) {
            int o = f * 15;
            float nx = t[o], ny = t[o + 1], nz = t[o + 2];
            float tnx = q00 * nx + q01 * ny + q02 * nz, tny = q10 * nx + q11 * ny + q12 * nz, tnz = q20 * nx + q21 * ny + q22 * nz;
            for (int k = 0; k < 4; k++) {
                int cc = o + 3 + k * 3;
                float px = t[cc], py = t[cc + 1], pz = t[cc + 2];
                sink.vertex(m00 * px + m01 * py + m02 * pz + m03, m10 * px + m11 * py + m12 * pz + m13,
                        m20 * px + m21 * py + m22 * pz + m23, r, g, bl, alpha, u, v, overlay, light, tnx, tny, tnz);
            }
        }
        return 24;
    }
}
