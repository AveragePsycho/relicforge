package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.core.random.Seeds;

/**
 * A body's own way of standing (horde rework R3): every Bloomed used to share the clips' one stance. A posture is a few
 * fixed turns on the trunk, head, shoulders and legs, picked from the seed and weighted by strain and stage, added to
 * the parts' rest rotations at bake time, so {@link Pose} does exactly the work it did before and the clips play on
 * top. A per-seed arm swing (0.7 to 1.15 of the clips') and stride width come with it.
 */
public final class Posture {
    private Posture() {}

    public static final int NEUTRAL = 0, UPRIGHT = 1, HUNCH = 2, LIST = 3, HEAD_BACK = 4, HEAD_HANG = 5, DROP_SHOULDER = 6,
            WIDE = 7, COUNT = 8;
    public static final String[] NAMES = {"neutral", "upright", "hunch", "list", "head_back", "head_hang", "drop_shoulder", "wide"};
    /** Arm swing scale steps: 0.7 + 0.075 * step, step 0..6 (0.7 .. 1.15). */
    public static final int SWINGS = 7;

    /**
     * What a seed stands like.
     *
     * @param kind    one of the constants above
     * @param side    +1 or -1: which way a list or a dropped shoulder goes (+1 = to the body's left, -X)
     * @param amount  how strongly, 0.7 .. 1.2
     * @param swing   arm swing step (0 .. SWINGS-1)
     * @param stride  how far the legs stand apart, degrees each (-1 .. 4)
     */
    public record Pick(int kind, int side, float amount, int swing, float stride) {
        public float swingScale() {
            return Posture.swingScale(swing);
        }
    }

    public static float swingScale(int step) {
        return 0.7f + 0.075f * step;
    }

    // Weights per posture (NEUTRAL .. WIDE) by stage: Turned mostly upright, later stages hunch and sag more.
    private static final int[][] STAGE = {
            {2, 5, 1, 2, 1, 2, 1, 1},
            {2, 2, 2, 2, 1, 2, 2, 1},
            {2, 1, 3, 2, 1, 2, 2, 2},
    };

    static int[] weights(BloomStrain strain, int stage) {
        int[] w = STAGE[Math.max(1, Math.min(3, stage)) - 1].clone();
        // The body design thread's wishes per strain (round2/R6/R6-mockups-notes.md).
        switch (strain) {
            case DWELLER -> {   // Turned stiff or hanging its head; later the forced-open jaw thrown back
                if (stage == 1) {
                    w[UPRIGHT] += 3;
                    w[HEAD_HANG] += 3;
                } else {
                    w[HEAD_BACK] += 4;
                }
            }
            case WARD -> {      // the sac hunch stays hunched, a shoulder dropped under the sacs
                w[UPRIGHT] = 0;
                w[HEAD_BACK] = 0;
                w[WIDE] = 0;
                w[HUNCH] += 6;
                w[DROP_SHOULDER] += 3;
            }
            case STACK -> {     // stiff back (stalks up the spine), a slight list
                w[HEAD_BACK] = 0;
                w[HUNCH] = 0;
                w[UPRIGHT] += 4;
                w[LIST] += 3;
            }
            case BULWARK -> {   // shoulders forward under the shell, head low, club fists held wide
                w[HEAD_BACK] = 0;
                w[UPRIGHT] = 0;
                w[HEAD_HANG] += 3;
                w[HUNCH] += 2;
                w[WIDE] += 4;
            }
            case QUILLGUNNER -> {   // leans to the barrel side, the barrel arm hanging heavy
                w[LIST] += 3;
                w[DROP_SHOULDER] += 3;
            }
            case BLIND -> {     // carries the bloom skull up and back, arms out feeling
                w[HEAD_HANG] = 0;
                w[HUNCH] = 0;
                w[HEAD_BACK] += 5;
                w[WIDE] += 3;
            }
        }
        return w;
    }

    /** The posture of a Bloomed seed. */
    public static Pick of(long seed) {
        BloomKind k = BloomKind.of(seed);
        long h = Seeds.mix(seed ^ 0x5A17C0DE0F1E2D3BL);
        int[] w = weights(k.strain(), k.stage());
        int total = 0;
        for (int x : w) total += x;
        int r = (int) Math.floorMod(h, (long) total), kind = 0;
        while (r >= w[kind]) r -= w[kind++];
        int side = (h >>> 20 & 1) == 0 ? 1 : -1;
        float amount = 0.7f + 0.5f * ((h >>> 24 & 255) / 255f);
        int swing = (int) Math.floorMod(h >>> 32, (long) SWINGS);
        float stride = -1 + 5 * ((h >>> 40 & 255) / 255f);
        return new Pick(kind, side, amount, swing, stride);
    }

    /**
     * The turns of a posture per part (degrees, X/Y/Z, added to the rest rotation), for a body's roles. The trunk turn
     * goes on the chest (or the torso when there is none), as the clips move the trunk.
     */
    public static float[] offsets(Pick p, byte[] role) {
        int parts = role.length;
        float[] o = new float[parts * 3];
        boolean hasChest = false;
        for (byte r : role) hasChest |= r == BakedBody.CHEST;
        byte trunk = hasChest ? BakedBody.CHEST : BakedBody.TORSO;
        float a = p.amount(), s = p.side();
        // Trunk x (- leans forward), head x (- looks down), trunk/head z (+ tips the top to the left), arms x (+ forward),
        // arm z (outward: - for the left arm, + for the right).
        float tx = 0, tz = 0, hx = 0, hz = 0, ax = 0, az = 0, dropX = 0, dropZ = 0;
        switch (p.kind()) {
            case UPRIGHT -> { tx = 10; hx = 4; ax = -4; }
            case HUNCH -> { tx = -18; hx = 14; ax = 10; }
            case LIST -> { tz = 9 * s; hz = -5 * s; }
            case HEAD_BACK -> { tx = 4; hx = 28; }
            case HEAD_HANG -> { tx = -4; hx = -30; }
            case DROP_SHOULDER -> { tz = 7 * s; hz = -6 * s; dropX = -12; dropZ = 3; }
            case WIDE -> { ax = 8; az = 16; }
            default -> { }
        }
        for (int i = 0; i < parts; i++) {
            byte r = role[i];
            int k = i * 3;
            if (r == trunk) {
                o[k] = tx * a;
                o[k + 2] = tz * a;
            } else if (r == BakedBody.HEAD) {
                o[k] = hx * a;
                o[k + 2] = hz * a;
            } else if (r == BakedBody.ARM_UPPER_L || r == BakedBody.ARM_UPPER_R) {
                boolean left = r == BakedBody.ARM_UPPER_L;
                float out = left ? -1 : 1;
                o[k] = ax * a;
                o[k + 2] = az * a * out;
                // The dropped shoulder's arm (the side the trunk tips to) hangs back and a little out.
                if (dropX != 0 && left == (s > 0)) {
                    o[k] += dropX * a;
                    o[k + 2] += dropZ * a * out;
                }
            } else if (r == BakedBody.LEG_UPPER_L) {
                o[k + 2] = -p.stride();
            } else if (r == BakedBody.LEG_UPPER_R) {
                o[k + 2] = p.stride();
            }
        }
        return o;
    }
}
