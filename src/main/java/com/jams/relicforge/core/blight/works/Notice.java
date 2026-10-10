package com.jams.relicforge.core.blight.works;

/**
 * The moment a Hive notices you (rf217; the Works design section 6, "Attention"): everything in its territory stops at
 * once for two beats of silence, then every creature and lens turns to you together, the chord drops, and it all starts
 * again, faster. Pure: the timings, and the Works' clock through it.
 */
public final class Notice {
    private Notice() {}

    /** The hush: two beats (ticks). */
    public static final int HUSH = 80;
    /** After it, everything runs this much faster, for this long (ticks). */
    public static final double FAST = 1.6;
    public static final int FAST_FOR = 600;
    /** A Hive hushes for a newcomer at most this often (ticks). */
    public static final int AGAIN = 2400;

    /**
     * A Work's clock at {@code t} for a hush that began at {@code start}: as the world's before it, held still through
     * the hush, then running {@link #FAST} times as fast, then at the world's pace again (never jumping).
     */
    public static double clock(double t, long start) {
        if (t < start) return t;
        double end = start + HUSH, fastEnd = end + FAST_FOR;
        if (t < end) return start;
        if (t < fastEnd) return start + (t - end) * FAST;
        return start + FAST_FOR * FAST + (t - fastEnd);
    }

    /** Whether {@code t} is in the hush that began at {@code start}. */
    public static boolean hushed(long t, long start) {
        return t >= start && t < start + HUSH;
    }
}
