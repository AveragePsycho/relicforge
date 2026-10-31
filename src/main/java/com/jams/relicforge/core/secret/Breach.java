package com.jams.relicforge.core.secret;

/**
 * The Blight seal's tells in the sky (secrets step 7). Pure: the server works out the numbers, the screens draw them.
 * <ul>
 *   <li><b>Failing.</b> With the safety valve's game rule set (S3 C), the Hive culture's cell starts to fail from
 *   {@link #FAIL_FROM} of its hours: screens over the dome seep ichor and crack, a few more each day, and its glass
 *   ticks on the Research Floor, until it gives.</li>
 *   <li><b>The tear.</b> The night after a cell is broken (by hands or by the valve), the dome's screens die in a wave
 *   out from one place, ichor in the dead glass, held till dawn; then they come back one by one over the morning.</li>
 * </ul>
 */
public final class Breach {
    private Breach() {}

    /** Share of the valve's hours after which the cell starts failing. */
    public static final double FAIL_FROM = 0.75;
    /** Most screens seeping at once (the moment before it gives). */
    public static final int MOST_SEEPS = 48;
    /** Ticks the dead wave takes to cross the dome; how long the tear holds; how long the screens take to come back. */
    public static final int SPREAD = 900, HOLD = 10000, REPAIR = 2400;
    /** Night, in day time: the tear waits for it. */
    public static final int DUSK = 13000, DAWN = 23000, DAY = 24000;
    public static final int ICHOR = 0x3FD0FF;

    /** How far the cell has failed, 0 (holding) to 1 (gone), from the shared hours and the rule's hours (0 = never). */
    public static float failing(double hours, int valveHours) {
        if (valveHours <= 0) return 0;
        double from = valveHours * FAIL_FROM;
        if (hours <= from) return 0;
        return (float) Math.min(1, (hours - from) / (valveHours - from));
    }

    /** Screens seeping at a failing of {@code f}. */
    public static int seeps(float f) {
        return f <= 0 ? 0 : Math.max(1, Math.round(f * MOST_SEEPS));
    }

    /** The game time the tear starts for a cell broken at {@code gameTime} with the day at {@code dayTime}: tonight. */
    public static long tearStart(long gameTime, long dayTime) {
        long d = Math.floorMod(dayTime, DAY);
        if (d >= DUSK && d < DAWN) return gameTime;
        return gameTime + Math.floorMod(DUSK - d, DAY);
    }

    /** Whether the tear shows at all {@code t} ticks after it starts. */
    public static boolean tearing(double t) {
        return t >= 0 && t < HOLD + REPAIR;
    }

    /**
     * Whether a screen is dead {@code t} ticks into the tear: {@code d} is its distance from where the tear starts as a
     * share of the widest (0..1), {@code k} its own 0..1 roll (the order it comes back in).
     */
    public static boolean dead(double t, float d, float k) {
        if (!tearing(t)) return false;
        if (d > Math.min(1, t / SPREAD)) return false;
        if (t < HOLD) return true;
        return k > (t - HOLD) / REPAIR;
    }

    /** The angle round the dome the tear starts from, rolled from the secret's seed (the same for every player). */
    public static float origin(long seed) {
        long h = seed * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        return (float) ((h >>> 11) * 0x1.0p-53 * Math.PI * 2);
    }
}
