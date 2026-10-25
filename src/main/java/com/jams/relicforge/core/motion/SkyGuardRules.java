package com.jams.relicforge.core.motion;

/**
 * The rules of the sky guard (rf551): no player is left with a broken (not finite) position or speed, nobody moves
 * faster than {@link #MAX_SPEED} blocks a tick on an axis, and nobody outside creative or spectator is left more than
 * {@link #CEILING} blocks above the build limit (a bug flung them there: no flight or blow of ours goes that high).
 * Pure, in plain doubles, so it can be tested.
 */
public final class SkyGuardRules {
    private SkyGuardRules() {}

    /** Blocks above the build limit past which a player is put back on the ground. */
    public static final double CEILING = 4096;
    /** The most speed a player keeps on any one axis, in blocks a tick (elytra and dashes stay well under it). */
    public static final double MAX_SPEED = 10;
    /** A rise in one tick worth a line in the log (it points at whatever threw them). */
    public static final double RISE_WORTH_LOGGING = 128;

    /** Whether all three are real numbers. */
    public static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    /** {@code v} held to {@link #MAX_SPEED} on each axis; zero for a value that isn't a number. */
    public static double clamp(double v) {
        if (!Double.isFinite(v)) return Double.isNaN(v) ? 0 : Math.copySign(MAX_SPEED, v);
        return Math.max(-MAX_SPEED, Math.min(MAX_SPEED, v));
    }

    /** Whether a speed needs holding back (or zeroing). */
    public static boolean tooFast(double x, double y, double z) {
        return !finite(x, y, z) || Math.abs(x) > MAX_SPEED || Math.abs(y) > MAX_SPEED || Math.abs(z) > MAX_SPEED;
    }

    /** Whether feet at {@code y} are too far over a world built up to {@code maxBuild} to have got there honestly. */
    public static boolean tooHigh(double y, int maxBuild) {
        return y > maxBuild + CEILING;
    }

    /** Whether feet at {@code y} are a fair place to come back to: inside the world's height. */
    public static boolean safeHeight(double y, int minBuild, int maxBuild) {
        return Double.isFinite(y) && y > minBuild && y < maxBuild;
    }
}
