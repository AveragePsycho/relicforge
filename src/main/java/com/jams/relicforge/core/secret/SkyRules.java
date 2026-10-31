package com.jams.relicforge.core.secret;

/**
 * When a sky clue shows (rf666, Jams: one was up almost all the time). A sky line keeps its hour, but within that hour
 * it shows only once a day, for {@link #SHOW} ticks, at a time rolled per line and per day, so on most looks up the
 * screens are plain sky. Both sides read it from the line's place on the dome (its yaw and elevation are rolled per
 * line), so no extra data goes over the wire. Pure.
 */
public final class SkyRules {
    private SkyRules() {}

    /** How long a line shows (45 s), and how far from its hour's edges a showing keeps. */
    public static final int SHOW = 900, EDGE = 300;
    /** Ticks in one time of day ({@link SealRules#timeOfDay}). */
    static final int HOUR = 6000;

    /** A line's seed from where it sits on the dome. */
    public static int seed(float yaw, float elevation) {
        return Float.floatToIntBits(yaw) * 31 + Float.floatToIntBits(elevation);
    }

    /** The day time (0-23999) at which a line of {@code hour} starts showing on day {@code day}. */
    public static int start(int seed, long day, int hour) {
        long h = (seed * 0x9E3779B97F4A7C15L) ^ (day * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        int room = HOUR - 2 * EDGE - SHOW;
        int off = EDGE + (int) Math.floorMod(h, (long) room);
        return Math.floorMod(hour * HOUR - 1000 + off, 24000);   // an hour starts 1000 ticks before its number (dawn at 23000)
    }

    /** Day {@code d}'s showing as an absolute day time (dawn's wraps to the evening before). */
    static long at(int seed, long d, int hour) {
        int st = start(seed, d, hour);
        return d * 24000 + st - (st >= 23000 ? 24000 : 0);
    }

    /** Whether a line of {@code hour} shows at {@code dayTime}. */
    public static boolean showing(int seed, int hour, long dayTime) {
        long day = Math.floorDiv(dayTime + 1000, 24000);   // the day a showing belongs to, counted as hours are
        for (long d = day - 1; d <= day + 1; d++) {
            long s = at(seed, d, hour);
            if (dayTime >= s && dayTime < s + SHOW) return true;
        }
        return false;
    }

    /** The start of the showing now on or next to come after {@code dayTime}. */
    public static long next(int seed, int hour, long dayTime) {
        long day = Math.floorDiv(dayTime + 1000, 24000);
        for (long d = day - 1; ; d++) {
            long s = at(seed, d, hour);
            if (s + SHOW > dayTime) return s;
        }
    }
}
