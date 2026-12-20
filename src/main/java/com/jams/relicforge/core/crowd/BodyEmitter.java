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
        B[0] = b00; B[1] = b01; B[2] = b02; B[3] = b03; B[4] = b10; B[5] = b11; B[6] = b12; B[7] = b13;
        B[8] = b20; B[9] = b21; B[10] = b22; B[11] = b23;
        K[0] = k00; K[1] = k01; K[2] = k02; K[3] = k10; K[4] = k11; K[5] = k12; K[6] = k20; K[7] = k21; K[8] = k22;

        int parts = body.parts;
        boolean limbCaps = stumps;
        if ((lost & NO_STUMP) != 0) {
            limbCaps = false;
            lost &= ~NO_STUMP;
        }
        boolean anyLost = lost != 0;
        if (anyLost) markHidden(body, lost);
        int written = 0;
        // Mould and decals come in toward their face close by (BodyBaker.liftBack): x, y, z are camera-relative.
        double my = y + body.height * 0.5;
        float liftScale = BodyBaker.liftScale(Math.sqrt(x * x + my * my + z * z));
        for (int p = 0; p < parts; p++) {
            if (anyLost && hidden[p]) {
                if (stumps && (body.parent[p] < 0 || !hidden[body.parent[p]])
                        && (limbCaps || body.role[p] == BakedBody.CHEST)) {
                    written += cap(sink, body, tier, world, p, light, overlay, alpha);
                }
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
                float back = BodyBaker.liftBack(flags[i], liftScale);
                float bx = nx * back, by = ny * back, bz = nz * back;
                float x0 = q[o + 3] - bx, y0 = q[o + 4] - by, z0 = q[o + 5] - bz;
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
                    float px = q[cc] - bx, py = q[cc + 1] - by, pz = q[cc + 2] - bz;
                    sink.vertex(m00 * px + m01 * py + m02 * pz + m03, m10 * px + m11 * py + m12 * pz + m13,
                            m20 * px + m21 * py + m22 * pz + m23, r, g, bl, alpha, q[cc + 3], q[cc + 4], overlay, lt, tnx, tny, tnz);
                }
                written += 4;
            }
        }
        if (decalN > 0) {
            if (tier == Governor.FULL) written += decals(sink, body, world, light, overlay, alpha, anyLost);
            decalN = 0;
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
            case BakedBody.CHEST -> (lost & AgentEvents.LOST_HALF) != 0;
            default -> false;
        };
    }

    // ------------------------------------------------------------------------------------------------- wounds

    /** The body matrix and normal matrix of the body being drawn (row-major 3x4 and 3x3), and of the part. */
    private final float[] B = new float[12], K = new float[9], M = new float[12], Q = new float[9];
    private int[] decalPos, decalAux;
    private int decalOff, decalN;

    /**
     * The next body's wound decals ({@link WoundDecals} packing; {@code n} = 0 for none): drawn after its meshes if it
     * is drawn at FULL, then forgotten.
     */
    public void decals(int[] pos, int[] aux, int off, int n) {
        decalPos = pos;
        decalAux = aux;
        decalOff = off;
        decalN = pos == null ? 0 : n;
    }

    /**
     * Only a body's caps and wound decals, none of its meshes (the GPU path draws those): the same quads
     * {@link #body} would add. Returns the vertices written.
     */
    public int extras(VertexSink sink, BakedBody body, int tier, float[] world, double x, double y, double z, float yaw,
                      int light, int overlay, float alpha, int lost) {
        float th = (float) (Math.PI * 1.5 - yaw);
        float c = (float) Math.cos(th), sn = (float) Math.sin(th);
        float s = body.scale / 16f;
        float fx = (float) x, fy = (float) y, fz = (float) z;
        B[0] = (v00 * c - v02 * sn) * s; B[1] = v01 * s; B[2] = (v00 * sn + v02 * c) * s;
        B[4] = (v10 * c - v12 * sn) * s; B[5] = v11 * s; B[6] = (v10 * sn + v12 * c) * s;
        B[8] = (v20 * c - v22 * sn) * s; B[9] = v21 * s; B[10] = (v20 * sn + v22 * c) * s;
        B[3] = v00 * fx + v01 * fy + v02 * fz + v03;
        B[7] = v10 * fx + v11 * fy + v12 * fz + v13;
        B[11] = v20 * fx + v21 * fy + v22 * fz + v23;
        K[0] = n00 * c - n02 * sn; K[1] = n01; K[2] = n00 * sn + n02 * c;
        K[3] = n10 * c - n12 * sn; K[4] = n11; K[5] = n10 * sn + n12 * c;
        K[6] = n20 * c - n22 * sn; K[7] = n21; K[8] = n20 * sn + n22 * c;
        boolean limbCaps = (lost & NO_STUMP) == 0;
        lost &= ~NO_STUMP;
        int written = 0;
        boolean anyLost = lost != 0;
        if (anyLost) {
            markHidden(body, lost);
            for (int p = 0; p < body.parts; p++) {
                if (!hidden[p] || body.parent[p] >= 0 && hidden[body.parent[p]]) continue;
                if (limbCaps || body.role[p] == BakedBody.CHEST) written += cap(sink, body, tier, world, p, light, overlay, alpha);
            }
        }
        if (decalN > 0) {
            if (tier == Governor.FULL) written += decals(sink, body, world, light, overlay, alpha, anyLost);
            decalN = 0;
        }
        return written;
    }

    /** Whether {@link #extras} would draw anything for this body. */
    public boolean hasExtras(int tier, int lost) {
        return (lost & ~NO_STUMP) != 0 || decalN > 0 && tier == Governor.FULL;
    }

    /** Sets M = B * world[p] and Q = K * world3[p]. */
    private void part(float[] world, int p) {
        int w = p * 12;
        for (int r = 0; r < 3; r++) {
            float a0 = B[r * 4], a1 = B[r * 4 + 1], a2 = B[r * 4 + 2];
            M[r * 4] = a0 * world[w] + a1 * world[w + 4] + a2 * world[w + 8];
            M[r * 4 + 1] = a0 * world[w + 1] + a1 * world[w + 5] + a2 * world[w + 9];
            M[r * 4 + 2] = a0 * world[w + 2] + a1 * world[w + 6] + a2 * world[w + 10];
            M[r * 4 + 3] = a0 * world[w + 3] + a1 * world[w + 7] + a2 * world[w + 11] + B[r * 4 + 3];
            float k0 = K[r * 3], k1 = K[r * 3 + 1], k2 = K[r * 3 + 2];
            Q[r * 3] = k0 * world[w] + k1 * world[w + 4] + k2 * world[w + 8];
            Q[r * 3 + 1] = k0 * world[w + 1] + k1 * world[w + 5] + k2 * world[w + 9];
            Q[r * 3 + 2] = k0 * world[w + 2] + k1 * world[w + 6] + k2 * world[w + 10];
        }
    }

    // Atlas materials (x, y, w, h in texels): muscle, dark, bone, the wound rim tile, the wound cap tile.
    static final int MUSCLE = 0, DARK = 1, BONE = 2, RIM = 3, CAP = 4;
    private static final int[] MAT = materials();

    private static int[] materials() {
        String[] names = {"muscle", "dark", "bone", "inf_wound_rim", "inf_wound_cap"};
        String[] fallback = {"muscle", "dark", "bone", "dark", "muscle"};
        int[] m = new int[names.length * 4];
        for (int i = 0; i < names.length; i++) {
            com.jams.relicforge.core.facsimile.FacsimileAtlas.Region r = com.jams.relicforge.core.facsimile.FacsimileAtlas.get(names[i]);
            if (r == null) r = com.jams.relicforge.core.facsimile.FacsimileAtlas.get(fallback[i]);
            m[i * 4] = r.x(); m[i * 4 + 1] = r.y(); m[i * 4 + 2] = r.w(); m[i * 4 + 3] = r.h();
        }
        return m;
    }

    /** Depth pulls toward the camera (share of the distance): decals ride over the skin and its mould at any range. */
    static final float PULL_CAP = 2e-4f, PULL_RIM = 2e-4f, PULL_INNER = 3e-4f, PULL_EXTRA = 4e-4f;
    /** Lifts off the face, pixels (the mould sits at 0.15). */
    static final float LIFT_CAP = 0.15f, LIFT_RIM = 0.25f, LIFT_INNER = 0.3f, LIFT_EXTRA = 0.35f;
    /** Inner sizes (pixels, along the face's u and v) of each kind, then the same Broken. */
    private static final float[] SIZE = {3, 1, 1, 1, 1, 1, 2, 2, 2, 2, 1, 1,
            5, 2, 2, 2, 2, 2, 3, 3, 3, 3, 1, 1};
    private static final int[] INNER = {MUSCLE, DARK, DARK, MUSCLE, DARK, DARK};
    private static final float SHAFT_LEN = 5, SHAFT_RGB_R = 0.62f, SHAFT_RGB_G = 0.48f, SHAFT_RGB_B = 0.3f;

    private int decals(VertexSink sink, BakedBody body, float[] world, int light, int overlay, float alpha, boolean anyLost) {
        BakedMesh[] meshes = meshes(body, Governor.FULL);
        int written = 0;
        for (int k = 0; k < decalN; k++) {
            int pos = decalPos[decalOff + k], aux = decalAux[decalOff + k];
            int p = WoundDecals.part(pos);
            if (p >= body.parts || anyLost && hidden[p]) continue;
            float[] bx = meshes[p].box;
            int f = WoundDecals.face(pos), a = f >> 1, ua = (a + 1) % 3, va = (a + 2) % 3;
            float sg = (f & 1) != 0 ? 1 : -1;
            float plane = (f & 1) != 0 ? bx[3 + a] : bx[a];
            int kind = WoundDecals.kindOf(aux);
            boolean broken = WoundDecals.broken(aux);
            // (Broken or deepened by later blows on the same spot: a size up; only Broken shows bone.)
            int si = ((broken || WoundDecals.deep(aux) ? 6 : 0) + kind) * 2;
            float iw = SIZE[si], ih = SIZE[si + 1];
            if (WoundDecals.turned(aux)) { float t = iw; iw = ih; ih = t; }
            float rw = iw + 1, rh = ih + 1;
            // Keep it on the face: shrink to fit, then slide in.
            float fu0 = bx[ua], fu1 = bx[3 + ua], fv0 = bx[va], fv1 = bx[3 + va];
            float shrink = Math.min(1, Math.min((fu1 - fu0) / rw, (fv1 - fv0) / rh));
            if (shrink <= 0) continue;
            rw *= shrink; rh *= shrink; iw *= shrink; ih *= shrink;
            float cu = Math.max(fu0 + rw / 2, Math.min(fu1 - rw / 2, WoundDecals.u(pos)));
            float cv = Math.max(fv0 + rh / 2, Math.min(fv1 - rh / 2, WoundDecals.v(pos)));
            part(world, p);
            int var = WoundDecals.variant(aux);
            written += faceQuad(sink, a, sg, plane + sg * LIFT_RIM, cu, cv, rw / 2, rh / 2, RIM, var, 1, 1, 1, alpha, light, overlay, PULL_RIM);
            if (kind == WoundDecals.SHAFT) {
                written += shaft(sink, a, sg, plane + sg * LIFT_INNER, cu, cv, aux, alpha, light, overlay);
                continue;
            }
            written += faceQuad(sink, a, sg, plane + sg * LIFT_INNER, cu, cv, iw / 2, ih / 2, INNER[kind], var, 1, 1, 1, alpha,
                    light, overlay, PULL_INNER);
            if (broken) written += faceQuad(sink, a, sg, plane + sg * LIFT_EXTRA, cu, cv, 0.5f * shrink, 0.5f * shrink, BONE, var,
                    1, 1, 1, alpha, light, overlay, PULL_EXTRA);
        }
        return written;
    }

    /** A lodged shaft: two crossed one-pixel planes standing out of the face, tilted by the decal's tilts. */
    private int shaft(VertexSink sink, int a, float sg, float plane, float cu, float cv, int aux, float alpha, int light,
                      int overlay) {
        float ta = WoundDecals.tiltA(aux), tb = WoundDecals.tiltB(aux);
        // Direction in (axis, u, v) terms, then to x, y, z.
        float dn = sg, du = ta, dv = tb;
        float len = (float) Math.sqrt(dn * dn + du * du + dv * dv);
        dn /= len; du /= len; dv /= len;
        float h = SHAFT_LEN / 2;
        float mn = plane + dn * h, mu = cu + du * h, mv = cv + dv * h;
        int ua = (a + 1) % 3, va = (a + 2) % 3;
        float[] c = tmp3a, d = tmp3b, e = tmp3c;
        set3(c, a, ua, va, mn, mu, mv);
        set3(d, a, ua, va, dn * h, du * h, dv * h);
        int w = 0;
        set3(e, a, ua, va, 0, 0.5f, 0);
        w += quad(sink, c, d, e, BONE, 0, SHAFT_RGB_R, SHAFT_RGB_G, SHAFT_RGB_B, alpha, light, overlay, PULL_EXTRA);
        set3(e, a, ua, va, 0, 0, 0.5f);
        w += quad(sink, c, d, e, BONE, 1, SHAFT_RGB_R, SHAFT_RGB_G, SHAFT_RGB_B, alpha, light, overlay, PULL_EXTRA);
        return w;
    }

    private final float[] tmp3a = new float[3], tmp3b = new float[3], tmp3c = new float[3];

    private static void set3(float[] o, int a, int ua, int va, float n, float u, float v) {
        o[a] = n;
        o[ua] = u;
        o[va] = v;
    }

    /** A quad lying on an axis plane of the current part: axis a at {@code at}, middle (cu, cv), half sizes hu, hv. */
    private int faceQuad(VertexSink sink, int a, float sg, float at, float cu, float cv, float hu, float hv, int mat, int var,
                         float r, float g, float b, float alpha, int light, int overlay, float pull) {
        int ua = (a + 1) % 3, va = (a + 2) % 3;
        float[] c = tmp3a, d = tmp3b, e = tmp3c;
        set3(c, a, ua, va, at, cu, cv);
        // d x e is +a: on a face toward -a flip d, so the quad winds and lights outward (else lit as the far side).
        set3(d, a, ua, va, 0, sg < 0 ? -hu : hu, 0);
        set3(e, a, ua, va, 0, 0, hv);
        return quad(sink, c, d, e, mat, var, r, g, b, alpha, light, overlay, pull);
    }

    /**
     * One quad, part space: middle c, half axes d and e (corners c -d -e, c +d -e, c +d +e, c -d +e), through the
     * current part matrix, pulled toward the camera by {@code pull} of its distance. UVs: a sub-rect of the material
     * as many texels as the quad is pixels (a small tile is stretched whole).
     */
    private int quad(VertexSink sink, float[] c, float[] d, float[] e, int mat, int var, float r, float g, float b, float alpha,
                     int light, int overlay, float pull) {
        float dl = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]) * 2;
        float el = (float) Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]) * 2;
        int mx = MAT[mat * 4], my = MAT[mat * 4 + 1], mw = MAT[mat * 4 + 2], mh = MAT[mat * 4 + 3];
        float tw = mw <= 4 ? mw : Math.max(1, Math.min(mw, Math.round(dl)));
        float tht = mh <= 4 ? mh : Math.max(1, Math.min(mh, Math.round(el)));
        float ox = mw <= 4 ? 0 : (var * 5) % Math.max(1, (int) (mw - tw) + 1);
        float oy = mh <= 4 ? 0 : (var * 3) % Math.max(1, (int) (mh - tht) + 1);
        float inv = 1f / com.jams.relicforge.core.facsimile.FacsimileAtlas.SIZE;
        float u0 = (mx + ox) * inv, v0 = (my + oy) * inv, u1 = u0 + tw * inv, v1 = v0 + tht * inv;
        // Normal: d x e.
        float nx = d[1] * e[2] - d[2] * e[1], ny = d[2] * e[0] - d[0] * e[2], nz = d[0] * e[1] - d[1] * e[0];
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl > 0) { nx /= nl; ny /= nl; nz /= nl; }
        float tnx = Q[0] * nx + Q[1] * ny + Q[2] * nz, tny = Q[3] * nx + Q[4] * ny + Q[5] * nz, tnz = Q[6] * nx + Q[7] * ny + Q[8] * nz;
        corner(sink, c[0] - d[0] - e[0], c[1] - d[1] - e[1], c[2] - d[2] - e[2], r, g, b, alpha, u0, v1, overlay, light, tnx, tny, tnz, pull);
        corner(sink, c[0] + d[0] - e[0], c[1] + d[1] - e[1], c[2] + d[2] - e[2], r, g, b, alpha, u1, v1, overlay, light, tnx, tny, tnz, pull);
        corner(sink, c[0] + d[0] + e[0], c[1] + d[1] + e[1], c[2] + d[2] + e[2], r, g, b, alpha, u1, v0, overlay, light, tnx, tny, tnz, pull);
        corner(sink, c[0] - d[0] + e[0], c[1] - d[1] + e[1], c[2] - d[2] + e[2], r, g, b, alpha, u0, v0, overlay, light, tnx, tny, tnz, pull);
        return 4;
    }

    private void corner(VertexSink sink, float px, float py, float pz, float r, float g, float b, float alpha, float u, float v,
                        int overlay, int light, float nx, float ny, float nz, float pull) {
        float x = M[0] * px + M[1] * py + M[2] * pz + M[3];
        float y = M[4] * px + M[5] * py + M[6] * pz + M[7];
        float z = M[8] * px + M[9] * py + M[10] * pz + M[11];
        x += (v03 - x) * pull;
        y += (v13 - y) * pull;
        z += (v23 - z) * pull;
        sink.vertex(x, y, z, r, g, b, alpha, u, v, overlay, light, nx, ny, nz);
    }

    /**
     * The cap where a lost part was cut (at its pivot, the joint): one flat quad over the part's cross-section on the
     * box face nearest the joint, along the part's long axis, facing into where the part was. Every tier.
     */
    private int cap(VertexSink sink, BakedBody body, int tier, float[] world, int p, int light, int overlay, float alpha) {
        BakedMesh m = meshes(body, tier)[p];
        if (m.quads == 0) m = body.mid[p];
        if (m.quads == 0) return 0;
        float[] bx = m.box;
        int a = 1;
        float ext = bx[4] - bx[1];
        for (int k = 0; k < 3; k += 2) {
            float x = bx[3 + k] - bx[k];
            if (x > ext + 0.5f) { ext = x; a = k; }
        }
        boolean nearMax = Math.abs(bx[3 + a]) < Math.abs(bx[a]);
        float sg = nearMax ? -1 : 1;   // facing into where the part was
        float plane = nearMax ? bx[3 + a] : bx[a];
        int ua = (a + 1) % 3, va = (a + 2) % 3;
        float cu = (bx[ua] + bx[3 + ua]) / 2, cv = (bx[va] + bx[3 + va]) / 2;
        float hu = (bx[3 + ua] - bx[ua]) / 2, hv = (bx[3 + va] - bx[va]) / 2;
        part(world, p);
        return faceQuad(sink, a, sg, plane + sg * LIFT_CAP, cu, cv, hu, hv, CAP, 0, 1, 1, 1, alpha, light, overlay, PULL_CAP);
    }
}
