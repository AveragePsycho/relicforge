package com.jams.relicforge.core.blight.works;

/**
 * A creature taken apart at a Siphon (the Works design section 6, rf219): lifted on threads, opened along its seams into
 * an exploded diagram in the air, then each piece filed down into the bore in a calm, exact order (limbs, then head,
 * then the core). Only the timing lives here (ticks from the start); the client draws it.
 */
public final class Rendering {
    private Rendering() {}

    /** Ticks it lasts; when it has risen, when it is fully open, and the span in which its pieces leave. */
    public static final int TICKS = 230, LIFTED = 40, OPEN = 100, FILE_FROM = 110, FILE_TO = 215, LEAVE = 14;
    /** How high it is lifted (blocks), and how far its pieces part (model pixels, plus a share of their distance out). */
    public static final double LIFT = 1.5, SPREAD = 7, SPREAD_SHARE = 0.9;

    static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** How far it has risen, 0 to 1. */
    public static double lift(double t) {
        return smooth(t / LIFTED);
    }

    /** How far it has opened, 0 to 1. */
    public static double open(double t) {
        return smooth((t - LIFTED) / (OPEN - LIFTED));
    }

    /** When piece {@code k} of {@code n} (in leaving order) starts to leave. */
    public static double leaves(int k, int n) {
        double span = FILE_TO - FILE_FROM - LEAVE;
        return FILE_FROM + (n <= 1 ? span : span * k / (n - 1));
    }

    /** How far piece {@code k} of {@code n} has gone, 0 (still in place) to 1 (gone down the bore). */
    public static double gone(double t, int k, int n) {
        return smooth((t - leaves(k, n)) / LEAVE);
    }

    /** How many of {@code n} pieces have started to leave by {@code t}. */
    public static int left(double t, int n) {
        int c = 0;
        for (int k = 0; k < n; k++) if (t >= leaves(k, n)) c++;
        return c;
    }

    /** How far a piece {@code dist} pixels from the middle moves out when fully open. */
    public static double spread(double dist) {
        return SPREAD + SPREAD_SHARE * dist;
    }
}
