package com.jams.relicforge.core.bake;

/**
 * How far a body's moving clips carry it (horde rework A1, Jams's playtest 2026-12-20: walks looked slow-motion and the
 * feet didn't match the ground). The crowd used a fixed 2.36 blocks a walk loop (Minecraft's limb swing constant); a
 * Bloomed's baked walk really covers about 1.1, so the feet slid back half the way and stepped at half the cadence.
 * Measured once at bake from the body's own pose: over one loop, the backward travel of the foot standing on the
 * ground (hand, crawling), the one sweeping back (the baked legs swing like pendulums and barely lift, so the lower
 * foot is not the standing one: the swinging foot passes lowest under the hip).
 */
public final class Stride {
    private Stride() {}

    /** Samples a loop is measured over. */
    static final int SAMPLES = 64;
    static final int[] MOVING = {ClipSet.WALK, ClipSet.LIMP, ClipSet.SPRINT, ClipSet.CRAWL, ClipSet.HUNT, ClipSet.HUNT_DRAG,
            ClipSet.SCRAMBLE, ClipSet.SCRAMBLE_LOW, ClipSet.CLAMBER, ClipSet.CLAW_CRAWL, ClipSet.PILE_CLIMB};
    /**
     * How much of the phase follows the standing foot rather than running evenly. The baked legs swing as pendulums:
     * run evenly by distance, the standing foot sweeps back fast mid-step and slowly at the ends, sliding about 40%
     * against the ground. Fully warped (the phase runs quicker through a step's ends, where the swinging foot then
     * moves faster, as real feet do) the slip is about 6% (CrowdStrideTest).
     */
    static final float WARP = 1f;

    /** What {@link #measure} finds: blocks a loop and, per clip, the phase at each 1/SAMPLES of the loop's distance. */
    record Measure(float[] loopBlocks, float[][] warp) {}

    /** The phase of clip {@code clip} at {@code u} (0..1) of its loop's distance: as warped for b's feet, or u. */
    public static float phase(BakedBody b, int clip, float u) {
        return phase(b, clip, u, 0);
    }

    /**
     * As {@link #phase(BakedBody, int, float)}, the full warp mixed with an even one by {@code even} (0..1). The full
     * warp plants the feet best but runs the phase up to 20x its mean through the change of feet: fine on a slow loop,
     * a visible leap at a quick cadence (Jams's playtest 2026-12-20, "stuttering"). ClipPick evens it as the cadence
     * quickens.
     */
    public static float phase(BakedBody b, int clip, float u, float even) {
        float[] w = b == null || b.strideWarp == null ? null : b.strideWarp[clip];
        if (w == null) return u;
        float x = u * SAMPLES;
        int k = Math.max(0, Math.min(SAMPLES - 1, (int) x));
        float f = x - k;
        float p = w[k] + (w[k + 1] - w[k]) * f;
        if (even > 0 && w.length > 2 * (SAMPLES + 1) - 1) {
            int o = SAMPLES + 1;
            float q = w[o + k] + (w[o + k + 1] - w[o + k]) * f;
            p += (q - p) * even;
        }
        return p - (float) Math.floor(p);
    }

    static Measure measure(BakedBody b) {
        float[] out = new float[ClipSet.COUNT];
        float[][] warp = new float[ClipSet.COUNT][];
        int ll = b.part(BakedBody.LEG_LOWER_L), lr = b.part(BakedBody.LEG_LOWER_R);
        int al = b.part(BakedBody.ARM_LOWER_L), ar = b.part(BakedBody.ARM_LOWER_R);
        float[] w = new float[b.parts * 12];
        for (int clip : MOVING) {
            boolean hands = clip == ClipSet.CRAWL || clip == ClipSet.CLAW_CRAWL || clip == ClipSet.CLAMBER || clip == ClipSet.PILE_CLIMB;
            int l = hands ? al : ll, r = hands ? ar : lr;
            if (l < 0 || r < 0) continue;
            float[] pl = end(b, l), pr = end(b, r);
            if (pl == null || pr == null) continue;
            float sum = 0, lastLz = 0, lastRz = 0;
            float[] cum = new float[SAMPLES + 1];
            for (int f = 0; f <= SAMPLES; f++) {
                Pose.compute(b, b.clips, clip, (f % SAMPLES) / (float) SAMPLES, w);
                float lz = z(w, l, pl), rz = z(w, r, pr);
                // The standing foot slides back (+Z) under the body as it goes forward: the one going back the faster.
                if (f > 0) sum += Math.max(0, Math.max(lz - lastLz, rz - lastRz));
                cum[f] = sum;
                lastLz = lz;
                lastRz = rz;
            }
            out[clip] = sum * b.scale / 16f;
            if (sum <= 1e-3f) continue;
            // Inverse of the distance the standing foot has swept: the phase at each 1/SAMPLES of the loop's distance.
            float[] inv = new float[SAMPLES + 1];
            int f = 0;
            for (int j = 0; j <= SAMPLES; j++) {
                float want = sum * j / SAMPLES;
                while (f < SAMPLES - 1 && cum[f + 1] < want) f++;
                float span = cum[f + 1] - cum[f];
                float ph = (f + (span > 1e-6f ? Math.max(0, Math.min(1, (want - cum[f]) / span)) : 0)) / SAMPLES;
                inv[j] = WARP * ph + (1 - WARP) * j / (float) SAMPLES;
            }
            inv[0] = 0;
            inv[SAMPLES] = 1;
            // The full warp, then the evened one (phase(..., even) mixes them).
            float[] ev = even(inv), both = new float[2 * (SAMPLES + 1)];
            System.arraycopy(inv, 0, both, 0, SAMPLES + 1);
            System.arraycopy(ev, 0, both, SAMPLES + 1, SAMPLES + 1);
            warp[clip] = both;
        }
        return new Measure(out, warp);
    }

    /**
     * The fastest and slowest the warped phase may run against an even one, and how many times its speed is blurred.
     * Unbounded, the warp ran a hunting body's phase 20x through the change of feet (the lurch in the clip and the warp
     * undoing it): a fifth of the loop in one frame, twice a loop, which read as stutter (Jams's playtest 2026-12-20).
     */
    static final float RATE_MAX = 2.2f, RATE_MIN = 0.45f;
    static final int BLUR = 3;

    /** The warp with its speed held within RATE_MIN..RATE_MAX and blurred round the loop, so the phase never lurches. */
    static float[] even(float[] inv) {
        int n = inv.length - 1;
        float[] v = new float[n], tmp = new float[n];
        for (int j = 0; j < n; j++) v[j] = (inv[j + 1] - inv[j]) * n;
        for (int pass = 0; pass < 8; pass++) {
            for (int b = 0; b < BLUR; b++) {
                for (int j = 0; j < n; j++) tmp[j] = (v[(j + n - 1) % n] + 2 * v[j] + v[(j + 1) % n]) / 4;
                System.arraycopy(tmp, 0, v, 0, n);
            }
            float sum = 0;
            for (int j = 0; j < n; j++) {
                v[j] = Math.max(RATE_MIN, Math.min(RATE_MAX, v[j]));
                sum += v[j];
            }
            for (int j = 0; j < n; j++) v[j] *= n / sum;
        }
        float[] out = new float[n + 1];
        for (int j = 0; j < n; j++) out[j + 1] = out[j] + v[j] / n;
        float end = out[n];
        for (int j = 0; j <= n; j++) out[j] /= end;
        out[n] = 1;
        return out;
    }

    /** A limb part's end: the bottom centre of its mesh's box (part space), null with no mesh. */
    private static float[] end(BakedBody b, int p) {
        BakedMesh[] ms = b.full != null ? b.full : b.mid != null ? b.mid : b.far;
        if (ms == null || ms[p] == null || ms[p].quads == 0) return null;
        float[] bx = ms[p].box;
        return new float[]{(bx[0] + bx[3]) / 2, bx[1], (bx[2] + bx[5]) / 2};
    }

    private static float z(float[] w, int p, float[] e) {
        int o = p * 12;
        return w[o + 8] * e[0] + w[o + 9] * e[1] + w[o + 10] * e[2] + w[o + 11];
    }
}
