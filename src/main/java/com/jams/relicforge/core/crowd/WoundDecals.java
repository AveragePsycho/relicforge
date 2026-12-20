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
 * tilt a (4) << 8 | tilt b (4) << 12 | deep (1) << 16.
 */
public final class WoundDecals {
    public static final int GASH = WoundRecord.GASH, PUNCTURE = WoundRecord.PUNCTURE, BULLET = WoundRecord.BULLET,
            BURN = WoundRecord.BURN, BORE = WoundRecord.BORE, SHAFT = WoundRecord.SHAFT;

    private float[] rest = new float[16 * 12];

    /** The decal kind a blow leaves (WoundRecord.kind). */
    public static int kind(int arg) {
        return WoundRecord.kind(arg);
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
            b.decalAux[off + out] = aux(arg, b.id[s]);
            out++;
        }
        b.decalN[s] = (byte) out;
    }

    /**
     * A decal's look, from the blow itself and the body (never from where it sits in the record): a kept blow keeps its
     * turn, variant and tilt bit for bit while other blows come and go; deepening changes only its size (bit 16).
     */
    static int aux(int arg, int id) {
        int h = mix(WoundRecord.look(arg) * 0x9E3779B1 + id * 0x85EBCA6B);
        int kind = kind(arg);
        return kind | (AgentEvents.hitBroken(arg) ? 8 : 0) | (h & 1) << 4 | (h >> 1 & 7) << 5 | (h >> 4 & 15) << 8
                | (h >> 8 & 15) << 12 | ((arg & WoundRecord.DEEP) != 0 ? DEEP_AUX : 0);
    }

    /** aux bit: the blow was deepened by later ones on the same spot (drawn a size up). */
    public static final int DEEP_AUX = 1 << 16;

    public static boolean deep(int aux) { return (aux & DEEP_AUX) != 0; }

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
        // The face it lies farthest out toward (in half-sizes; tops and bottoms count a little less: a blow near a
        // shoulder or the waist is on the front or side, not on a face a neighbour part covers). A face another part
        // covers where the decal would sit is passed over for the next.
        int axis = -1;
        boolean positive = true;
        float u = 0, v = 0;
        int tried = 0, skip = 0;
        while (tried++ < 6) {
            int ba = -1;
            float most = -Float.MAX_VALUE;
            boolean bp = true;
            for (int a = 0; a < 3; a++) {
                float half = (bx[3 + a] - bx[a]) * 0.5f;
                if (half <= 0.01f) continue;
                float o = (at(a, qx, qy, qz) - (bx[a] + bx[3 + a]) * 0.5f) / half * (a == 1 ? 0.8f : 1f);
                for (int sg = 0; sg < 2; sg++) {
                    float sv = sg == 1 ? o : -o;
                    int bit = 1 << (a * 2 + sg);
                    if ((skip & bit) != 0) continue;
                    if (sv > most) { most = sv; ba = a; bp = sg == 1; }
                }
            }
            if (ba < 0) break;
            int ua = (ba + 1) % 3, va = (ba + 2) % 3;
            u = clamp(at(ua, qx, qy, qz), bx[ua], bx[3 + ua]);
            v = clamp(at(va, qx, qy, qz), bx[va], bx[3 + va]);
            axis = ba;
            positive = bp;
            // Half a pixel out from the face there, in body space: inside another part's box = covered.
            float f = (bp ? bx[3 + ba] : bx[ba]) + (bp ? 0.5f : -0.5f);
            float lx = ba == 0 ? f : ua == 0 ? u : v, ly = ba == 1 ? f : ua == 1 ? u : v, lz = ba == 2 ? f : ua == 2 ? u : v;
            if (!covered(body, meshes, world, best, lx, ly, lz)) break;
            skip |= 1 << (ba * 2 + (bp ? 1 : 0));
        }
        if (axis < 0) return -1;
        int iu = Math.max(0, Math.min(255, Math.round(u * 2) + 128)), iv = Math.max(0, Math.min(255, Math.round(v * 2) + 128));
        return best | (axis * 2 + (positive ? 1 : 0)) << 5 | iu << 8 | iv << 16;
    }

    /** Whether part-space point (x, y, z) of part p lies inside another part's box (at the same pose). */
    private static boolean covered(BakedBody body, BakedMesh[] meshes, float[] world, int p, float x, float y, float z) {
        int w = p * 12;
        float bx = world[w] * x + world[w + 1] * y + world[w + 2] * z + world[w + 3];
        float by = world[w + 4] * x + world[w + 5] * y + world[w + 6] * z + world[w + 7];
        float bz = world[w + 8] * x + world[w + 9] * y + world[w + 10] * z + world[w + 11];
        for (int o = 0; o < body.parts && o < 32; o++) {
            if (o == p || meshes[o].quads == 0) continue;
            int k = o * 12;
            float dx = bx - world[k + 3], dy = by - world[k + 7], dz = bz - world[k + 11];
            float qx = world[k] * dx + world[k + 4] * dy + world[k + 8] * dz;
            float qy = world[k + 1] * dx + world[k + 5] * dy + world[k + 9] * dz;
            float qz = world[k + 2] * dx + world[k + 6] * dy + world[k + 10] * dz;
            float[] b = meshes[o].box;
            if (qx > b[0] && qx < b[3] && qy > b[1] && qy < b[4] && qz > b[2] && qz < b[5]) return true;
        }
        return false;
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
