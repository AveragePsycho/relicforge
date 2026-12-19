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

    /** Arm carriages: how a body holds its arms at rest (round 2: the forward reach is a minority, not the rule). */
    public static final int ARMS_HANG = 0, ARMS_ONE_FORWARD = 1, ARMS_FORWARD = 2, ARMS_OUT = 3, ARMS_HALF = 4, CARRIAGES = 5;
    public static final String[] CARRIAGE_NAMES = {"hang", "one_forward", "forward", "out", "half"};

    /**
     * What a seed stands like.
     *
     * @param kind     one of the posture constants above
     * @param side     +1 or -1: which way a list or a dropped shoulder goes, and which arm reaches (+1 = the body's left, -X)
     * @param amount   how strongly, 0.85 .. 1.15
     * @param swing    arm swing step (0 .. SWINGS-1)
     * @param stride   how far the legs stand apart, degrees each (-1 .. 4; a wide stance more)
     * @param arms     arm carriage, one of the ARMS_ constants
     */
    public record Pick(int kind, int side, float amount, int swing, float stride, int arms) {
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

    // Carriage weights (HANG, ONE_FORWARD, FORWARD, OUT, HALF): both arms forward is the minority.
    static int[] carriageWeights(BloomStrain strain) {
        int[] w = {5, 3, 2, 2, 2};
        switch (strain) {
            case WARD -> w[ARMS_HANG] += 3;            // arms hang under the sacs
            case STACK -> w[ARMS_HALF] += 2;           // stiff, arms half up
            case BULWARK -> w[ARMS_OUT] += 3;          // club fists held wide
            case QUILLGUNNER -> w[ARMS_ONE_FORWARD] += 3;  // the barrel arm raised
            case BLIND -> {                            // feeling its way
                w[ARMS_FORWARD] += 1;
                w[ARMS_OUT] += 2;
            }
            default -> { }
        }
        return w;
    }

    private static int pick(int[] w, int r) {
        int total = 0;
        for (int x : w) total += x;
        r = Math.floorMod(r, total);
        int i = 0;
        while (r >= w[i]) r -= w[i++];
        return i;
    }

    /**
     * The idle a seed plays standing at rest (horde REST state): stand, sway, lean or slump in about equal shares, never
     * the slump for a seed already hunched or hanging its head (perf review 2026-12-19, after Jams's playtest showed
     * every resting body folded over the same way). Worked out once at bake ({@link BakedBody#restIdle}).
     */
    public static int restIdle(long seed) {
        int[] idles = {ClipSet.IDLE_STAND, ClipSet.IDLE_SWAY, ClipSet.IDLE_LEAN, ClipSet.IDLE_SLUMP};
        int idle = idles[(int) (Seeds.mix(seed ^ 0x1D1E5EEDL) >>> 40 & 3)];
        int kind = of(seed).kind();
        if (idle == ClipSet.IDLE_SLUMP && (kind == HUNCH || kind == HEAD_HANG)) return ClipSet.IDLE_STAND;
        return idle;
    }

    /** The posture of a Bloomed seed. */
    public static Pick of(long seed) {
        BloomKind k = BloomKind.of(seed);
        long h = Seeds.mix(seed ^ 0x5A17C0DE0F1E2D3BL);
        int kind = pick(weights(k.strain(), k.stage()), (int) (h & 0xFFFFF));
        int side = (h >>> 20 & 1) == 0 ? 1 : -1;
        float amount = 0.85f + 0.3f * ((h >>> 24 & 255) / 255f);
        int swing = (int) Math.floorMod(h >>> 32, (long) SWINGS);
        float stride = -1 + 5 * ((h >>> 40 & 255) / 255f);
        if (kind == WIDE) stride += 4;
        int arms = pick(carriageWeights(k.strain()), (int) (h >>> 48 & 0xFFFF));
        return new Pick(kind, side, amount, swing, stride, arms);
    }

    // Where a carriage puts each arm, degrees forward of hanging straight down in the world (the trunk's lean taken out),
    // the lower arm's bend, and how far out: {reaching arm, other arm, elbow, out}.
    private static final float[][] CARRIAGE = {
            {6, 6, 10, 4},      // hang
            {72, 4, 8, 4},      // one forward, one hanging
            {74, 74, 0, 0},     // both forward
            {16, 16, 14, 24},   // slightly out
            {40, 30, 12, 6},    // half raised
    };
    /** Trunk lean of a deep hunch, degrees from upright (at least this much past the plan's own lean). */
    static final float HUNCH_LEAN = 25, HUNCH_PAST = 12;
    /**
     * The most a posture leaves the trunk leaning forward of upright, degrees: the idles add up to about 8 on top and the
     * total must stay under 45 (a Fruiting Blind's plan alone leans 42).
     */
    public static final float TRUNK_MAX = 36;

    /**
     * The turns of a posture per part (degrees, X/Y/Z, added to the rest rotation), for a body's roles and rest turns.
     * The trunk turn goes on the chest (or the torso when there is none, the legs then turned back to stand). Trunk
     * amplitudes are totals from upright: a hunch leans 25-30 degrees (more on bodies already leaning more), an upright
     * body 0-5; the arm carriage is aimed in the world, so it holds whatever the trunk does.
     */
    public static float[] offsets(Pick p, byte[] role, float[] rest) {
        int parts = role.length;
        float[] o = new float[parts * 3];
        boolean hasChest = false;
        for (byte r : role) hasChest |= r == BakedBody.CHEST;
        byte trunk = hasChest ? BakedBody.CHEST : BakedBody.TORSO;
        // The plan's lean: the trunk parts' rest x (- leans forward).
        float lean = 0;
        for (int i = 0; i < parts; i++) if (role[i] == BakedBody.TORSO || role[i] == BakedBody.CHEST) lean -= rest[i * 3];
        float a = p.amount(), s = p.side(), t = (a - 0.85f) / 0.3f;
        // Trunk x (- leans forward), head x (- looks down, from level), trunk/head z (+ tips the top to the left).
        float tx = 0, tz = 0, hx = 0, hz = 0, dropX = 0, dropZ = 0;
        switch (p.kind()) {
            case UPRIGHT -> { tx = Math.max(0, lean - 5 * t); hx = 4; }
            case HUNCH -> tx = -(Math.max(HUNCH_LEAN + 5 * t, lean + HUNCH_PAST) - lean);
            case LIST -> { tz = (10 + 2 * t) * s; hz = -6 * s; }
            case HEAD_BACK -> { tx = 4; hx = 30 * a; }
            case HEAD_HANG -> { tx = -6; hx = -(30 + 5 * t); }
            case DROP_SHOULDER -> { tz = 9 * s; hz = -7 * s; dropX = -14; dropZ = 4; }
            case WIDE -> tx = Math.max(0, Math.min(6, lean));
            default -> { }
        }
        // No posture leaves the trunk past TRUNK_MAX (straightening the plan's own lean if that is past it).
        if (lean - tx > TRUNK_MAX) tx = lean - TRUNK_MAX;
        // Head turns are from level in the world: take the trunk's turn back out (a hunch lets the head sag 0.4 of it).
        if (p.kind() == HUNCH) hx = 0.4f * tx;
        hx -= tx;
        float trunkX = -lean + tx;   // the trunk's world turn the arms hang from
        float[] c = CARRIAGE[p.arms()];
        for (int i = 0; i < parts; i++) {
            byte r = role[i];
            int k = i * 3;
            if (r == trunk) {
                o[k] = tx;
                o[k + 2] = tz;
            } else if (r == BakedBody.HEAD) {
                o[k] = hx;
                o[k + 2] = hz;
            } else if (r == BakedBody.ARM_UPPER_L || r == BakedBody.ARM_UPPER_R) {
                boolean left = r == BakedBody.ARM_UPPER_L;
                float out = left ? -1 : 1;
                boolean reach = left == (s > 0);
                float want = reach ? c[0] : c[1];
                o[k] = want - (trunkX + rest[k]);
                o[k + 2] = c[3] * out;
                // The dropped shoulder's arm (the side the trunk tips to) hangs back and a little out.
                if (dropX != 0 && reach) {
                    o[k] += dropX;
                    o[k + 2] += dropZ * out;
                }
            } else if (r == BakedBody.ARM_LOWER_L || r == BakedBody.ARM_LOWER_R) {
                o[k] = c[2];
            } else if (r == BakedBody.LEG_UPPER_L) {
                o[k + 2] = -p.stride();
                if (!hasChest) o[k] = -tx;
            } else if (r == BakedBody.LEG_UPPER_R) {
                o[k + 2] = p.stride();
                if (!hasChest) o[k] = -tx;
            }
        }
        return o;
    }

    /** The arm parts' share of {@link #offsets}: what clips that use the arms (crawl, lunge, grab, climb, fall) take back. */
    public static float[] carry(float[] offsets, byte[] role) {
        float[] c = new float[offsets.length];
        for (int i = 0; i < role.length; i++) {
            byte r = role[i];
            if (r < BakedBody.ARM_UPPER_L || r > BakedBody.ARM_LOWER_R) continue;
            System.arraycopy(offsets, i * 3, c, i * 3, 3);
        }
        return c;
    }
}
