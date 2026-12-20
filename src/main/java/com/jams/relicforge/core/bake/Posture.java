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
    /** The most a posture bends the chest over the hips, degrees; and the hips' share of a hunch. */
    public static final float BEND_MAX = 30, HUNCH_HIPS = 0.4f;

    /**
     * The turns of a posture per part (degrees, X/Y/Z, added to the rest rotation), for a body's roles and rest turns.
     * The trunk is set by targets in the world for the hips (torso) and the chest, the legs turned back under the hips:
     * an upright body straightens at the hips (0-5 degrees, chest in line), a hunch leans 25-36 at the chest with 40% of
     * it at the hips so the back curves; the chest never bends more than BEND_MAX over the hips. The head is turned from
     * level and the arm carriage aimed in the world, so both hold whatever the trunk does.
     */
    public static float[] offsets(Pick p, byte[] role, float[] rest) {
        int parts = role.length;
        float[] o = new float[parts * 3];
        boolean hasChest = false;
        for (byte r : role) hasChest |= r == BakedBody.CHEST;
        byte trunk = hasChest ? BakedBody.CHEST : BakedBody.TORSO;
        // The plan's lean (degrees forward of upright): at the hips (torso rest x) and the chest on top (chest rest x).
        float pt = 0, pc = 0;
        for (int i = 0; i < parts; i++) {
            if (role[i] == BakedBody.TORSO) pt -= rest[i * 3];
            else if (role[i] == BakedBody.CHEST) pc -= rest[i * 3];
        }
        float lean = pt + pc;
        float a = p.amount(), s = p.side(), t = (a - 0.85f) / 0.3f;
        // Targets in the world (Jams's playtest 2026-12-20: an upright chest turned back on hips still leaning stuck the
        // tailbone out, and a hunch all at the waist folded the body like a hinge): the hips' lean lt and the chest's lc,
        // both from upright; the head's turn from level hxW (- looks down); trunk/head z (+ tips the top to the left).
        float lt = pt, lc = lean, tz = 0, hxW = 0, hz = 0, dropX = 0, dropZ = 0;
        switch (p.kind()) {
            case UPRIGHT -> { lc = lt = 5 * t; hxW = 4; }
            case HUNCH -> {
                // A curved back: about 40% of it at the hips (the legs turned back under them), the rest at the chest.
                lc = Math.min(TRUNK_MAX, Math.max(HUNCH_LEAN + 5 * t, lean + HUNCH_PAST));
                lt = HUNCH_HIPS * lc;
                hxW = -0.4f * Math.max(0, lc - lean);
            }
            case LIST -> { tz = (10 + 2 * t) * s; hz = -6 * s; }
            case HEAD_BACK -> { lc = lean - 4; hxW = 30 * a; }
            case HEAD_HANG -> { lc = lean + 6; hxW = -(30 + 5 * t); }
            case DROP_SHOULDER -> { tz = 9 * s; hz = -7 * s; dropX = -14; dropZ = 4; }
            case WIDE -> lc = lean - Math.min(6, lean);
            default -> { }
        }
        // No posture leans the chest past TRUNK_MAX, the hips past the chest, or bends the waist past BEND_MAX.
        lc = Math.min(lc, TRUNK_MAX);
        lt = Math.min(lt, lc);
        if (lc - lt > BEND_MAX) lt = lc - BEND_MAX;
        if (!hasChest) lt = lc;   // one trunk part: it all goes there
        float dt = pt - lt;                    // torso turn (+ back): the hips' lean taken to lt
        float dc = pc - (lc - lt);             // chest turn: the bend over the hips taken to lc - lt
        float hx = hxW + (lc - lean);          // head: from level in the world, the trunk's change taken back out
        float trunkX = -lc;                    // the chest's world turn the arms hang from
        float[] c = CARRIAGE[p.arms()];
        for (int i = 0; i < parts; i++) {
            byte r = role[i];
            int k = i * 3;
            if (r == BakedBody.TORSO) o[k] = dt;
            if (r == BakedBody.CHEST) o[k] = dc;
            if (r == trunk) {
                o[k + 2] = tz;   // the list and dropped shoulder tip the trunk's top part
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
            } else if (r == BakedBody.LEG_UPPER_L || r == BakedBody.LEG_UPPER_R) {
                // The legs turned back by the hips' turn, so the feet stay under them.
                o[k] = -dt;
                o[k + 2] = r == BakedBody.LEG_UPPER_L ? -p.stride() : p.stride();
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
