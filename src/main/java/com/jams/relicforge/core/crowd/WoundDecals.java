package com.jams.relicforge.core.crowd;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.WoundRecord;

/**
 * Crowd wounds (R5 round 2): a crowd body's kept blows ({@link CrowdBodies#hits}, the server's {@link WoundRecord}) as
 * flat decals on its full-detail mesh: each blow's point (AgentEvents HIT, world px) put on the nearest box face of a
 * part its limb allows, in that part's own space at rest, so the decal moves with the part. Placed once per body and
 * record (lazily, on the first FULL draw after a change); drawn by {@link BodyEmitter}.
 *
 * <p>Packing, one pos and one aux int per decal: pos = part (5 bits) | face (3) << 5 | u (8) << 8 | v (8) << 16, u and v
 * the decal's middle along the face's two tangent axes in half pixels + 128 (face = axis * 2 + (positive ? 1 : 0);
 * tangents are the next two axes round). aux = kind (3) | broken (1) << 3 | turn (1) << 4 | variant (3) << 5 |
 * tilt a (4) << 8 | tilt b (4) << 12.
 */
public final class WoundDecals {
    public static final int GASH = 0, PUNCTURE = 1, BULLET = 2, BURN = 3, BORE = 4, SHAFT = 5;

    private static final WoundStyle[] STYLES = WoundStyle.values();
    private static final WoundFamily[] FAMILIES = WoundFamily.values();
    private float[] rest = new float[16 * 12];

    /** The decal kind a blow leaves, by weapon style, then by wound family. */
    public static int kind(int arg) {
        int st = AgentEvents.hitStyle(arg), fa = AgentEvents.hitFamily(arg);
        WoundStyle[] styles = STYLES;
        if (st < styles.length) {
            switch (styles[st]) {
                case BULLET, PELLETS, RIVET, EXIT -> { return BULLET; }
                case ARROW, BOLT, LODGED -> { return SHAFT; }
                case BORE -> { return BORE; }
                case STAB, PUNCTURE, TRIDENT, SPIKE, BITE -> { return PUNCTURE; }
                default -> { }
            }
        }
        WoundFamily[] fams = FAMILIES;
        if (fa < fams.length) {
            switch (fams[fa]) {
                case BURN, SHOCK, FREEZE, CORRODE -> { return BURN; }
                case PIERCE -> { return PUNCTURE; }
                default -> { }
            }
        }
        return GASH;
    }

    public static int part(int pos) { return pos & 31; }
    public static int face(int pos) { return pos >> 5 & 7; }
    /** Half pixels. */
    public static float u(int pos) { return ((pos >> 8 & 255) - 128) * 0.5f; }
    public static float v(int pos) { return ((pos >> 16 & 255) - 128) * 0.5f; }
    public static int kindOf(int aux) { return aux & 7; }
    public static boolean broken(int aux) { return (aux & 8) != 0; }
    public static boolean turned(int aux) { return (aux & 16) != 0; }
    public static int variant(int aux) { return aux >> 5 & 7; }
    /** Shaft tilt, radians, about the face's two tangents. */
    public static float tiltA(int aux) { return ((aux >> 8 & 15) - 7.5f) * 0.07f; }
    public static float tiltB(int aux) { return ((aux >> 12 & 15) - 7.5f) * 0.07f; }

    /**
     * Places slot s's kept blows on {@code body} (into decalPos/decalAux/decalN; decalFor = body). Called on the render
     * thread when {@code decalFor[s] != body}; no allocation once its scratch pose has grown.
     */
    public void place(CrowdBodies b, int s, BakedBody body) {
        int n = b.nHits[s], off = s * WoundRecord.KEEP;
        b.decalFor[s] = body;
        b.decalN[s] = 0;
        if (n == 0) return;
        if (rest.length < body.parts * 12) rest = new float[body.parts * 24];
        Pose.compute(body, body.clips, ClipSet.IDLE_STAND, 0, rest);
        BakedMesh[] meshes = BodyEmitter.meshes(body, Governor.FULL);
        int out = 0;
        for (int k = 0; k < n; k++) {
            int arg = b.hits[off + k];
            int pos = placeOne(body, meshes, rest, arg);
            if (pos < 0) continue;
            b.decalPos[off + out] = pos;
            b.decalAux[off + out] = aux(arg, b.id[s] * 31 + k);
            out++;
        }
        b.decalN[s] = (byte) out;
    }

    static int aux(int arg, int salt) {
        int h = mix(arg * 0x9E3779B1 + salt);
        int kind = kind(arg);
        return kind | (AgentEvents.hitBroken(arg) ? 8 : 0) | (h & 1) << 4 | (h >> 1 & 7) << 5 | (h >> 4 & 15) << 8
                | (h >> 8 & 15) << 12;
    }

    private static int mix(int h) {
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        return h ^ h >>> 16;
    }

    /** The decal pos for one blow on a posed body (world = parts x 12), or -1 when no part takes it. */
    public static int placeOne(BakedBody body, BakedMesh[] meshes, float[] world, int arg) {
        float sc = body.scale <= 0 ? 1 : body.scale;
        // World px about the feet (x to its left, y up, z to its front) to body px (Y up, front -Z, +X its right).
        float px = -AgentEvents.hitX(arg) / sc, py = AgentEvents.hitY(arg) / sc, pz = -AgentEvents.hitZ(arg) / sc;
        int limb = AgentEvents.hitLimb(arg);
        int best = pick(body, meshes, world, px, py, pz, limb, false);
        if (best < 0) best = pick(body, meshes, world, px, py, pz, limb, true);
        if (best < 0) return -1;
        // The point in the part's own space: R^T (p - t).
        int w = best * 12;
        float dx = px - world[w + 3], dy = py - world[w + 7], dz = pz - world[w + 11];
        float qx = world[w] * dx + world[w + 4] * dy + world[w + 8] * dz;
        float qy = world[w + 1] * dx + world[w + 5] * dy + world[w + 9] * dz;
        float qz = world[w + 2] * dx + world[w + 6] * dy + world[w + 10] * dz;
        float[] bx = meshes[best].box;
        int axis = 1;
        float most = -1;
        boolean positive = true;
        for (int a = 0; a < 3; a++) {
            float half = (bx[3 + a] - bx[a]) * 0.5f;
            if (half <= 0.01f) continue;
            float o = (at(a, qx, qy, qz) - (bx[a] + bx[3 + a]) * 0.5f) / half;
            if (Math.abs(o) > most) { most = Math.abs(o); axis = a; positive = o >= 0; }
        }
        int ua = (axis + 1) % 3, va = (axis + 2) % 3;
        float u = clamp(at(ua, qx, qy, qz), bx[ua], bx[3 + ua]), v = clamp(at(va, qx, qy, qz), bx[va], bx[3 + va]);
        int iu = Math.max(0, Math.min(255, Math.round(u * 2) + 128)), iv = Math.max(0, Math.min(255, Math.round(v * 2) + 128));
        return best | (axis * 2 + (positive ? 1 : 0)) << 5 | iu << 8 | iv << 16;
    }

    private static float at(int a, float x, float y, float z) {
        return a == 0 ? x : a == 1 ? y : z;
    }

    private static float clamp(float x, float lo, float hi) {
        return x < lo ? lo : Math.min(x, hi);
    }

    /** The part whose box is nearest the point among those the limb allows (any part when {@code any}). */
    private static int pick(BakedBody body, BakedMesh[] meshes, float[] world, float px, float py, float pz, int limb,
                            boolean any) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int p = 0; p < body.parts && p < 32; p++) {
            BakedMesh m = meshes[p];
            if (m.quads == 0) continue;
            if (!any && !allows(body.role[p], limb)) continue;
            int w = p * 12;
            float dx = px - world[w + 3], dy = py - world[w + 7], dz = pz - world[w + 11];
            float qx = world[w] * dx + world[w + 4] * dy + world[w + 8] * dz;
            float qy = world[w + 1] * dx + world[w + 5] * dy + world[w + 9] * dz;
            float qz = world[w + 2] * dx + world[w + 6] * dy + world[w + 10] * dz;
            float[] bx = m.box;
            float ex = Math.max(0, Math.max(bx[0] - qx, qx - bx[3]));
            float ey = Math.max(0, Math.max(bx[1] - qy, qy - bx[4]));
            float ez = Math.max(0, Math.max(bx[2] - qz, qz - bx[5]));
            float d = ex * ex + ey * ey + ez * ez;
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    /** Whether a part's role can take a blow on this limb (AgentEvents.LOST_* bit; 0 = the trunk). */
    static boolean allows(byte role, int limb) {
        return switch (role) {
            case BakedBody.ARM_UPPER_L, BakedBody.ARM_LOWER_L -> limb == AgentEvents.LOST_ARM_L;
            case BakedBody.ARM_UPPER_R, BakedBody.ARM_LOWER_R -> limb == AgentEvents.LOST_ARM_R;
            case BakedBody.LEG_UPPER_L, BakedBody.LEG_LOWER_L -> limb == AgentEvents.LOST_LEG_L;
            case BakedBody.LEG_UPPER_R, BakedBody.LEG_LOWER_R -> limb == AgentEvents.LOST_LEG_R;
            case BakedBody.HEAD -> limb == AgentEvents.LOST_HEAD;
            default -> limb == 0;
        };
    }
}
