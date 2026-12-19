package com.jams.relicforge.core.crowd.hero;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;

/**
 * One hero's rig and state (horde rework W6): which parts are legs, arms and head, the probe points on them (read
 * once per baked body), what the client tick last found (ground under each foot, how far each arm and the head must
 * fold, the prey), the eased values, and where this frame drew things (for the next tick's lookups). Owned by
 * {@link HeroSet}; preallocated, reused.
 */
public final class HeroRig {
    static final int L = 0, R = 1;

    // ---- the rig (per baked body)
    BakedBody body;
    int parts;
    final int[] anc = new int[32];
    final int[] legU = new int[2], legL = new int[2], armU = new int[2], armL = new int[2];
    /** Sole (lower leg frame), elbow (upper arm frame), hand (lower arm frame, or upper's when none), head top: x, y, z. */
    final float[] sole = new float[6], elbow = new float[6], hand = new float[6], top = new float[3];
    final boolean[] handOnUpper = new boolean[2];
    /** The sole's height standing (IDLE_STAND), body pixels: a foot within 1 px of it is planted. */
    final float[] soleLow = new float[2];
    int head;
    /** The pelvis: the part with no parent (its -Z is the body's forward). */
    int root;

    // ---- who and where (this frame)
    public int agentId = -1;
    double ax, ay, az;
    float yaw, scale;
    /** Last frame it was a hero (client time, ticks); NaN when free. */
    float lastT = Float.NaN;
    /** Body-space points recorded this frame, before clearance: soles, shoulders, elbows, hands, neck, head top. */
    final float[] pSole = new float[6], pShoulder = new float[6], pElbow = new float[6], pHand = new float[6],
            pNeck = new float[3], pTop = new float[3];
    boolean legsDrawn, armsDrawn, headDrawn;

    // ---- what the tick found
    /** Ground top under each foot, world y (NaN: none in reach); under the body's middle. */
    final double[] groundT = {Double.NaN, Double.NaN};
    double centreT = Double.NaN;
    /** Steps (ArmClear.STEPS index) per arm, and the head's. */
    final int[] armStep = new int[2];
    int headStep;
    boolean hasPrey;
    double preyX, preyY, preyZ;

    // ---- eased (per frame)
    final double[] groundE = {Double.NaN, Double.NaN};
    final float[] armE = new float[2];
    float headE;
    /** The hips' drop last frame, body pixels (for tests and the report). */
    public float drop;

    /** The step (ArmClear.STEPS index) the last probes chose for arm f (0 left, 1 right), and the head's. */
    public int armStep(int f) {
        return armStep[f];
    }

    public int headStep() {
        return headStep;
    }

    /** Ground the tick found under foot f (world y, NaN for none). */
    public double ground(int f) {
        return groundT[f];
    }

    /** The parts of foot f's leg: upper, lower (-1 when it has none). */
    public int legUpper(int f) {
        return legU[f];
    }

    public int legLower(int f) {
        return legL[f];
    }

    /** Foot f's sole in its lower leg's frame, into out[0..2]. */
    public void sole(int f, float[] out) {
        System.arraycopy(sole, f * 3, out, 0, 3);
    }

    /** Arm f's upper part (-1 for none). */
    public int armUpper(int f) {
        return armU[f];
    }

    void free() {
        agentId = -1;
        body = null;
        lastT = Float.NaN;
        groundT[0] = groundT[1] = groundE[0] = groundE[1] = centreT = Double.NaN;
        armStep[0] = armStep[1] = headStep = 0;
        armE[0] = armE[1] = headE = 0;
        hasPrey = false;
        drop = 0;
    }

    /** Reads the rig of a baked body (once per body: a full bake arriving is a new body). */
    void setup(BakedBody b, float[] scratchWorld, float[] s3) {
        body = b;
        parts = b.parts;
        Rigid.ancestors(b.parent, parts, anc);
        legU[L] = b.part(BakedBody.LEG_UPPER_L);
        legL[L] = b.part(BakedBody.LEG_LOWER_L);
        legU[R] = b.part(BakedBody.LEG_UPPER_R);
        legL[R] = b.part(BakedBody.LEG_LOWER_R);
        armU[L] = b.part(BakedBody.ARM_UPPER_L);
        armL[L] = b.part(BakedBody.ARM_LOWER_L);
        armU[R] = b.part(BakedBody.ARM_UPPER_R);
        armL[R] = b.part(BakedBody.ARM_LOWER_R);
        head = b.headPart;
        root = 0;
        for (int p = 0; p < parts; p++) if (b.parent[p] < 0) { root = p; break; }
        for (int f = 0; f < 2; f++) {
            if (legL[f] < 0 || !farEnd(b, legL[f], sole, f * 3)) legL[f] = -1;
            if (armU[f] >= 0 && !farEnd(b, armU[f], elbow, f * 3)) armU[f] = -1;
            handOnUpper[f] = armL[f] < 0 || !farEnd(b, armL[f], hand, f * 3);
            if (handOnUpper[f]) System.arraycopy(elbow, f * 3, hand, f * 3, 3);
        }
        if (head >= 0 && !headTop(b, head, top)) head = -1;
        // Standing: where the soles rest.
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, scratchWorld);
        for (int f = 0; f < 2; f++) {
            if (legL[f] < 0) continue;
            Rigid.point(scratchWorld, legL[f], sole[f * 3], sole[f * 3 + 1], sole[f * 3 + 2], s3, 0);
            soleLow[f] = s3[1];
        }
    }

    /**
     * The far end of a part: the middle of the face of its mesh box farthest from its joint (a lower leg's sole, an
     * arm's elbow or hand, the top of a head). False for an empty mesh.
     */
    static boolean farEnd(BakedBody b, int p, float[] out, int o) {
        BakedMesh[] ms = b.full != null ? b.full : b.mid;
        BakedMesh m = ms[p];
        if (m.quads == 0) return false;
        float[] bx = m.box;
        float cx = (bx[0] + bx[3]) / 2, cy = (bx[1] + bx[4]) / 2, cz = (bx[2] + bx[5]) / 2;
        float best = -1;
        for (int f = 0; f < 6; f++) {
            int axis = f >> 1;
            float x = axis == 0 ? bx[(f & 1) * 3] : cx, y = axis == 1 ? bx[1 + (f & 1) * 3] : cy, z = axis == 2 ? bx[2 + (f & 1) * 3] : cz;
            float d = x * x + y * y + z * z;
            if (d > best) {
                best = d;
                out[o] = x;
                out[o + 1] = y;
                out[o + 2] = z;
            }
        }
        return true;
    }

    /** The middle of the top of the head's mesh box (what meets a ceiling: a head's far end may be a snout). */
    static boolean headTop(BakedBody b, int p, float[] out) {
        BakedMesh m = (b.full != null ? b.full : b.mid)[p];
        if (m.quads == 0) return false;
        float[] bx = m.box;
        out[0] = (bx[0] + bx[3]) / 2;
        out[1] = bx[4];
        out[2] = (bx[2] + bx[5]) / 2;
        return true;
    }

    /** A body-space point (pixels) in the world, by this frame's placement (as BodyEmitter places the body). */
    void toWorld(float px, float py, float pz, double[] out) {
        double th = Math.PI * 1.5 - yaw;
        double c = Math.cos(th), sn = Math.sin(th), s = scale / 16.0;
        out[0] = ax + (c * px + sn * pz) * s;
        out[1] = ay + py * s;
        out[2] = az + (-sn * px + c * pz) * s;
    }

    /** A world point in body space (pixels). */
    void toBody(double wx, double wy, double wz, float[] out, int o) {
        double th = Math.PI * 1.5 - yaw;
        double c = Math.cos(th), sn = Math.sin(th), s = 16.0 / scale;
        double dx = wx - ax, dz = wz - az;
        out[o] = (float) ((c * dx - sn * dz) * s);
        out[o + 1] = (float) ((wy - ay) * s);
        out[o + 2] = (float) ((sn * dx + c * dz) * s);
    }
}
