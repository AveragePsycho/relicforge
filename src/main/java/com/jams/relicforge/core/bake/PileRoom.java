package com.jams.relicforge.core.bake;

/**
 * Keeping piled bodies out of the wall (round 7 B1, Jams 2026-12-20: bodies were scrambling through the wall's top
 * block). The sim places a piled body's origin (its feet) by fixed rules about the wall it is piling against:
 * <ul>
 *   <li>BRACE and CLIMB: the origin {@link #BRACE_REACH} / {@link #CLIMB_REACH} blocks back from the face it leans on.</li>
 *   <li>CREST (a one-shot of ClipPick.CREST_TICKS): over the haul ({@code t < }{@link #HAUL_END}) {@link #HAUL_REACH}
 *   back from the face while lifted to {@link #CREST_LIFT} over the top; over the swing ({@code t < }{@link #SWING_END})
 *   brought in to the near top edge; then held there while it drapes over (walls up to {@link #OVER} thick).</li>
 *   <li>DROP (a one-shot): over the slide ({@code t < }{@link #DROP_SLIDE}) still {@link #CREST_LIFT} over the top,
 *   moved past the far face by {@link #DROP_BACK}; then it falls.</li>
 * </ul>
 * Bodies differ (posture, size), so each body measures at bake how far its own pose overruns that room at each phase of
 * each pile clip ({@link #fit}, from its parts' boxes), and the drawer moves the body back along its facing or up by
 * that much ({@link #offset}). The clips are authored so the moves stay small (PileRoomTest).
 */
public final class PileRoom {
    private PileRoom() {}

    public static final float BRACE_REACH = 0.5f, CLIMB_REACH = 0.85f, HAUL_REACH = 0.45f, HAUL_END = 0.45f,
            CREST_LIFT = 0.3f, OVER = 1.0f, DROP_BACK = 0.3f, SWING_END = 0.65f, DROP_SLIDE = 0.35f;

    /** Samples a one-shot is fitted at. */
    public static final int SAMPLES = 16;
    /** fit layout: brace back, climb back, then crest and drop: SAMPLES x {back, up} each. */
    static final int CREST_AT = 2, DROP_AT = CREST_AT + SAMPLES * 2, FIT_LEN = DROP_AT + SAMPLES * 2;

    /** A body's moves (blocks) to stay in the room, measured from its own posed part boxes; null without clips. */
    static float[] fit(BakedBody b) {
        if (b.clips == null) return null;
        float[] lo = new float[b.parts * 3], hi = new float[b.parts * 3];
        if (!bounds(b, lo, hi)) return null;
        float[] pose = new float[b.parts * 12], box = new float[7], out = new float[FIT_LEN];
        for (int f = 0; f < 16; f++) {
            float t = f / 16f;   // loops: the 16 keyframes
            box(b, ClipSet.PILE_BRACE, t, 0, 0, lo, hi, pose, box);
            out[0] = Math.max(out[0], -box[2] - BRACE_REACH);
            box(b, ClipSet.PILE_CLIMB, t, 0, 0, lo, hi, pose, box);
            out[1] = Math.max(out[1], -box[2] - CLIMB_REACH);
        }
        for (int k = 0; k < SAMPLES; k++) {
            float t = k / (SAMPLES - 1f);
            int c = CREST_AT + k * 2, d = DROP_AT + k * 2;
            if (t < HAUL_END) {
                box(b, ClipSet.PILE_CREST, t, 0, 0, lo, hi, pose, box);
                out[c] = Math.max(0, -box[2] - HAUL_REACH);
            } else {
                // The swing has the origin coming in from the haul's gap: all of the top under it then.
                over(b, ClipSet.PILE_CREST, t, t < SWING_END ? OVER + HAUL_REACH : OVER, 0, lo, hi, pose, box, out, c);
            }
            if (t < DROP_SLIDE) {
                over(b, ClipSet.PILE_DROP, t, OVER, OVER + DROP_BACK, lo, hi, pose, box, out, d);
            } else {
                box(b, ClipSet.PILE_DROP, t, 0, 0, lo, hi, pose, box);
                out[d] = -Math.max(0, box[5] - DROP_BACK);   // forward, away from the wall
            }
        }
        return out;
    }

    /** Largest move forward over the top, blocks, before lifting instead. */
    static final float FORWARD_MAX = 0.5f;

    /**
     * A body lying over the wall top (the top spans {@code ahead} blocks ahead of the origin to {@code behind} behind):
     * the least move forward (out[at] negative), then the least lift (out[at + 1]), that keeps it no lower than
     * {@link #CREST_LIFT} under the origin over the top. Forward first: a body bent over the far edge too soon slides on.
     */
    private static void over(BakedBody b, int clip, float t, float ahead, float behind, float[] lo, float[] hi, float[] pose,
                             float[] box, float[] out, int at) {
        float bestF = 0, bestLift = Float.MAX_VALUE;
        for (float f = 0; f <= FORWARD_MAX + 1e-4f; f += 0.05f) {
            box(b, clip, t, -ahead + f, behind + f + 0.05f, lo, hi, pose, box);
            float lift = Math.max(0, -box[6] - CREST_LIFT);
            if (lift < bestLift - 0.02f) { bestLift = lift; bestF = f; }
            if (lift == 0) break;
        }
        out[at] = -bestF;
        out[at + 1] = bestLift;
    }

    /**
     * How far to move body b's drawn origin, blocks: out[0] back along its facing (negative: forward), out[1] up, for
     * a pile clip at a phase. Zero for other clips or a body without a fit.
     */
    public static void offset(BakedBody b, int clip, float phase, float[] out) {
        out[0] = out[1] = 0;
        float[] fit = b.pileFit;
        if (fit == null) return;
        switch (clip) {
            case ClipSet.PILE_BRACE -> out[0] = fit[0];
            case ClipSet.PILE_CLIMB -> out[0] = fit[1];
            case ClipSet.PILE_CREST, ClipSet.PILE_DROP -> {
                int at = clip == ClipSet.PILE_CREST ? CREST_AT : DROP_AT;
                float f = Math.max(0, Math.min(1, phase)) * (SAMPLES - 1);
                int k = Math.min(SAMPLES - 2, (int) f);
                float w = f - k;
                out[0] = fit[at + k * 2] + (fit[at + k * 2 + 2] - fit[at + k * 2]) * w;
                out[1] = fit[at + k * 2 + 1] + (fit[at + k * 2 + 3] - fit[at + k * 2 + 1]) * w;
            }
            default -> { }
        }
    }

    /** Each part's mesh box in part space (full meshes, else far); false if the body has no quads. */
    static boolean bounds(BakedBody b, float[] lo, float[] hi) {
        BakedMesh[] meshes = b.full != null ? b.full : b.far;
        if (meshes == null) return false;
        boolean any = false;
        for (int p = 0; p < b.parts; p++) {
            for (int r = 0; r < 3; r++) { lo[p * 3 + r] = Float.MAX_VALUE; hi[p * 3 + r] = -Float.MAX_VALUE; }
            BakedMesh m = meshes[p];
            if (m == null) continue;
            for (int q = 0; q < m.quads; q++) for (int k = 0; k < 4; k++) {
                int at = q * BakedMesh.STRIDE + 3 + k * 5;
                for (int r = 0; r < 3; r++) {
                    lo[p * 3 + r] = Math.min(lo[p * 3 + r], m.q[at + r]);
                    hi[p * 3 + r] = Math.max(hi[p * 3 + r], m.q[at + r]);
                }
                any = true;
            }
        }
        return any;
    }

    /**
     * The posed part boxes' extent at one clip phase, blocks about the origin: {minX, minY, minZ, maxX, maxY, maxZ},
     * and out[6] = the lowest y of any box corner whose z lies in [z0, z1] (+inf if none).
     */
    static void box(BakedBody b, int clip, float phase, float z0, float z1, float[] lo, float[] hi, float[] pose, float[] out) {
        Pose.compute(b, b.clips, clip, phase, pose);
        float s = b.scale / 16f;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, zz0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE,
                zz1 = -Float.MAX_VALUE, low = Float.POSITIVE_INFINITY;
        for (int p = 0; p < b.parts; p++) {
            if (lo[p * 3] > hi[p * 3]) continue;
            int o = p * 12;
            for (int k = 0; k < 8; k++) {
                float lx = (k & 1) == 0 ? lo[p * 3] : hi[p * 3];
                float ly = (k & 2) == 0 ? lo[p * 3 + 1] : hi[p * 3 + 1];
                float lz = (k & 4) == 0 ? lo[p * 3 + 2] : hi[p * 3 + 2];
                float x = (pose[o] * lx + pose[o + 1] * ly + pose[o + 2] * lz + pose[o + 3]) * s;
                float y = (pose[o + 4] * lx + pose[o + 5] * ly + pose[o + 6] * lz + pose[o + 7]) * s;
                float z = (pose[o + 8] * lx + pose[o + 9] * ly + pose[o + 10] * lz + pose[o + 11]) * s;
                x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                zz0 = Math.min(zz0, z); zz1 = Math.max(zz1, z);
                if (z >= z0 && z <= z1) low = Math.min(low, y);
            }
        }
        out[0] = x0; out[1] = y0; out[2] = zz0; out[3] = x1; out[4] = y1; out[5] = zz1; out[6] = low;
    }
}
