package com.jams.relicforge.core.role;

/**
 * The numbers behind the movement boons, in blocks and ticks. The client moves the player (vanilla
 * movement is client-driven) and the server charges Stamina and forgives the fall; both read these.
 *
 * <p>Controls (agreed with the user): everything is on jump. Press jump in the air to double jump;
 * hold it while falling to glide; hold it against a wall to cling, and let go to kick off. Dash is a
 * double-tap of a movement key (or an optional key, unbound by default).
 */
public final class BoonMotion {
    private BoonMotion() {}

    // --- double jump ------------------------------------------------------------------------

    /** Upward speed of an air jump: a touch over vanilla's 0.42 so it clears a block from a fall. */
    public static final double AIR_JUMP = 0.5;
    /** Ticks after leaving the ground (or after the last jump) before an air jump can be used. */
    public static final int AIR_JUMP_DELAY = 4;

    /** Air jumps a double jump grants before you land again (its magnitude, at least one). */
    public static int airJumps(double magnitude) {
        return Math.max(1, (int) Math.floor(magnitude));
    }

    // --- dash -------------------------------------------------------------------------------

    /** A dash covers its distance over this many ticks. */
    public static final int DASH_TICKS = 5;
    /** Two taps of the same key this close together dash. */
    public static final int DOUBLE_TAP_TICKS = 7;
    /** Fewest ticks between dashes, whatever your Stamina. */
    public static final int DASH_COOLDOWN = 12;

    /** Horizontal speed each tick of a dash covering {@code distance} blocks. */
    public static double dashSpeed(double distance) {
        return distance / DASH_TICKS;
    }

    // --- glide ------------------------------------------------------------------------------

    /** Fastest fall while gliding, blocks per tick, for a glide shedding {@code share} of the fall. */
    public static double glideFall(double share) {
        double s = clamp01(share);
        return 0.08 + 0.5 * (1 - s);
    }

    /** Forward push per tick while gliding, and the airspeed it builds up to. */
    public static final double GLIDE_PUSH = 0.03;
    public static final double GLIDE_SPEED = 0.55;
    /** Falling at least this fast (blocks per tick) before holding jump opens the glide. */
    public static final double GLIDE_OPEN = 0.12;

    // --- wall cling -------------------------------------------------------------------------

    /** Slide speed down a wall while clinging, blocks per tick. */
    public static final double CLING_SLIDE = 0.04;
    /** Kick-off when jump is released: away from the wall, and up. */
    public static final double KICK_OUT = 0.42, KICK_UP = 0.48;
    /** Clings allowed before you touch the ground again, so two walls can't be climbed forever. */
    public static final int CLINGS_PER_AIR = 3;

    /**
     * Tracks how far a cling has run along the wall. A cling ends once it has carried you its
     * magnitude in blocks (horizontally); after that you slide off like anyone else.
     */
    public static final class Cling {
        private final double budget;
        private double run;

        public Cling(double magnitudeBlocks) {
            this.budget = Math.max(0, magnitudeBlocks);
        }

        /** Adds this tick's horizontal travel; returns whether the cling holds. */
        public boolean travel(double dx, double dz) {
            run += Math.sqrt(dx * dx + dz * dz);
            return run <= budget;
        }

        public boolean spent() {
            return run > budget;
        }

        public double run() {
            return run;
        }
    }

    /**
     * Kick-off velocity off a wall whose outward normal is ({@code nx}, {@code nz}), blended a little
     * towards where you're looking so you can steer the leap.
     */
    public static double[] kick(double nx, double nz, double lookX, double lookZ) {
        double nl = Math.sqrt(nx * nx + nz * nz);
        if (nl < 1e-6) return new double[]{0, KICK_UP, 0};
        nx /= nl;
        nz /= nl;
        double ll = Math.sqrt(lookX * lookX + lookZ * lookZ);
        double lx = ll < 1e-6 ? 0 : lookX / ll, lz = ll < 1e-6 ? 0 : lookZ / ll;
        // Only the part of the look that points away from the wall steers.
        double away = lx * nx + lz * nz;
        double bx = nx, bz = nz;
        if (away > 0) {
            bx = nx * 0.6 + lx * 0.4;
            bz = nz * 0.6 + lz * 0.4;
            double bl = Math.sqrt(bx * bx + bz * bz);
            bx /= bl;
            bz /= bl;
        }
        return new double[]{bx * KICK_OUT, KICK_UP, bz * KICK_OUT};
    }

    // --- stamina ----------------------------------------------------------------------------

    /**
     * Whether a client should try a per-use boon with {@code have} Stamina for a {@code cost} one. The
     * client's view of its Stamina lags the server by a few ticks, so it's a little generous; the
     * server takes what's there.
     */
    public static boolean affordable(double have, double cost) {
        return have + 0.5 >= cost;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
