package com.jams.relicforge.core.control;

/**
 * The numbers behind Chained (rf97): chains burst from the blocks around a creature and hold it
 * where it stands until it has struggled every one of them loose. Each chain has its own health;
 * the bound creature's struggle wears down one chain at a time (the weakest first, so they snap one
 * by one), stronger creatures faster. Ticks throughout; distances in blocks.
 */
public final class ChainRules {
    private ChainRules() {}

    /** A chain's health. A zombie-sized creature struggles one loose in about a second. */
    public static final double CHAIN_HEALTH = 20;
    /** How far a bound creature can stir from where it was caught. */
    public static final double SLACK = 0.3;
    /** Chains reach this far for something to bite into. */
    public static final double REACH = 5;
    /** The chains shoot out of their blocks over this many ticks before they hold. */
    public static final int SHOOT_TICKS = 5;
    /** Players are never held longer than this, whatever the relic says (control effects on players stay short). */
    public static final int PLAYER_MAX_TICKS = 80;
    /** Players struggle this much harder per point of Might. */
    public static final double MIGHT_PER_POINT = 0.04;
    /** A bound player's attack swing is a hard wrench on the weakest chain. */
    public static final double WRENCH = 5;
    /** Wrenches count at most this often. */
    public static final int WRENCH_TICKS = 4;
    /** Bosses tear their chains this many times faster. */
    public static final double BOSS_STRUGGLE = 4;

    /** Chains for a binding: the relic's base count, one more at Rare and Mythic (rarity ordinal 0 to 4), 1 to 6. */
    public static int chains(int base, int rarity) {
        return Math.max(1, Math.min(6, base + (rarity >= 2 ? 1 : 0) + (rarity >= 4 ? 1 : 0)));
    }

    /**
     * Health a creature struggles off its chains each tick. {@code size} is its maximum health in
     * vanilla points (20 is a zombie or a player): bigger creatures pull harder, within limits.
     */
    public static double struggle(double size, boolean boss) {
        double s = Math.max(0.5, Math.min(3, Math.sqrt(Math.max(1, size) / 20)));
        return boss ? s * BOSS_STRUGGLE : s;
    }

    /** A player's struggle per tick, with their Might. */
    public static double playerStruggle(double might) {
        return 0.8 * (1 + MIGHT_PER_POINT * Math.max(0, might));
    }

    /** A player's wrench (an attack swing while bound), with their Might. */
    public static double wrench(double might) {
        return WRENCH * (1 + MIGHT_PER_POINT * Math.max(0, might));
    }

    /**
     * Which chain the struggle wears this tick: the alive one with the least health left (ties to
     * the first), so they give one at a time; -1 when none is left.
     */
    public static int weakest(double[] health) {
        int best = -1;
        for (int i = 0; i < health.length; i++) {
            if (health[i] <= 0) continue;
            if (best < 0 || health[i] < health[best]) best = i;
        }
        return best;
    }

    /** Ticks a binding can last at most: the relic's seconds, or a player's cap. */
    public static int holdTicks(double seconds, boolean player) {
        int t = (int) Math.round(Math.max(1, seconds) * 20);
        return player ? Math.min(PLAYER_MAX_TICKS, t) : t;
    }

    /**
     * Where to look for anchors: {@code count} unit directions from the creature, spread evenly around
     * it (a golden-angle turn each) and tipped down, so most chains bite into the floor and nearby walls
     * and the odd one into a ceiling. {@code seed} turns the whole fan. Several candidates per chain, in
     * order of preference; the runtime takes the first that hits a block not already taken.
     */
    public static double[][] directions(int count, long seed) {
        int n = Math.max(1, count) * 3;
        double[][] out = new double[n][];
        double turn = (seed & 0xFFFF) / 65536.0 * Math.PI * 2;
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < n; i++) {
            // First pass: down and out (floor, wall feet); then level (walls); then up (ceilings).
            int ring = i / Math.max(1, count);
            double pitch = ring == 0 ? -0.75 : ring == 1 ? -0.1 : 0.7;
            double yaw = turn + i * golden;
            double c = Math.cos(pitch);
            out[i] = new double[]{Math.cos(yaw) * c, Math.sin(pitch), Math.sin(yaw) * c};
        }
        return out;
    }

    // --- grappling (rf97b) ------------------------------------------------------------------------

    /** A grapple hangs on for at most this long (it's let go long before, by casting again). */
    public static final int GRAPPLE_TICKS = 600;
    /** Holding jump climbs the chain this much a tick, down to {@link #GRAPPLE_MIN}. */
    public static final double GRAPPLE_REEL = 0.3;
    public static final double GRAPPLE_MIN = 1.4;
    /** Holding sneak lets the chain back out this much a tick, up to {@link #GRAPPLE_MAX_LENGTH}. */
    public static final double GRAPPLE_PAY_OUT = 0.25;
    public static final double GRAPPLE_MAX_LENGTH = 32;
    /** A creature's own grapple (no one to hold its keys) pays out at most this far past where it caught. */
    public static final double GRAPPLE_PAY_OUT_MAX = 6;
    /** A taut grapple pulls with this share of how far past its length the body is, per tick, up to {@link #GRAPPLE_PULL_MAX}. */
    public static final double GRAPPLE_PULL = 0.2;
    public static final double GRAPPLE_PULL_MAX = 0.25;
    /**
     * Swinging: movement keys push along the arc this hard a tick (rf106: gentle, so a big swing is pumped
     * up over several passes, not steered into); the swing keeps this share of the speed air drag would take.
     */
    public static final double SWING_PUSH = 0.008, SWING_CARRY = 0.07, SWING_MAX_SPEED = 2.2;
    /** Press-to-release action id (rf72 cast bindings): casting the grapple again while hooked lets go. */
    public static final String RELEASE_ACTION = "grapple_release";
    public static final int RELEASE_PRIORITY = 5;
    /** A creature caught by the hook is staked to the ground at your feet and reeled to it this fast. */
    public static final double YANK_REEL = 0.9;
    public static final double YANK_MIN = 1.2;
    public static final int YANK_TICKS = 50;

    /** Length a grapple aims for, {@code age} ticks after it caught from {@code start} away (reeling in, before any paying out). */
    public static double reeled(double start, int age, double reel, double min) {
        return Math.max(min, start - reel * Math.max(0, age - SHOOT_TICKS));
    }

    /** The pull a taut grapple gives this tick, for a body {@code over} blocks past the chain's length. */
    public static double pull(double over) {
        return over <= 0 ? 0 : Math.min(GRAPPLE_PULL_MAX, over * GRAPPLE_PULL);
    }

    /** The chain's length after this tick's keys: jump climbs, sneak lets it out, both or neither hold it. */
    public static double length(double length, boolean climb, boolean letOut) {
        if (climb == letOut) return length;
        return climb ? Math.max(GRAPPLE_MIN, length - GRAPPLE_REEL) : Math.min(GRAPPLE_MAX_LENGTH, length + GRAPPLE_PAY_OUT);
    }

    /**
     * One tick on the end of a chain: the velocity a body at {@code pos} moving at {@code vel} leaves with,
     * hooked at {@code anchor} by a chain {@code length} long. A chain only pulls, never pushes: slack, the body
     * moves freely; taut, the speed carrying it away from the hook is taken off and a pull brings it back to the
     * chain's length, so what's left of its speed swings it round the hook. In the air on a taut chain {@code wish}
     * (the movement keys, a horizontal direction, length 0 to 1) pushes along the arc, and most of what air drag
     * takes off the swing is given back, so a swing carries like a pendulum.
     */
    public static double[] swing(double[] pos, double[] anchor, double length, double[] vel, double[] wish, boolean airborne) {
        double tx = anchor[0] - pos[0], ty = anchor[1] - pos[1], tz = anchor[2] - pos[2];
        double d = Math.sqrt(tx * tx + ty * ty + tz * tz);
        double vx = vel[0], vy = vel[1], vz = vel[2];
        if (d <= length || d < 1e-6) return new double[]{vx, vy, vz};
        double nx = tx / d, ny = ty / d, nz = tz / d; // towards the hook
        double away = -(vx * nx + vy * ny + vz * nz);
        if (away > 0) {
            vx += nx * away;
            vy += ny * away;
            vz += nz * away;
        }
        // The pull brings it back up to the chain's length but never stacks on speed it already has
        // towards the hook, so a stretched chain settles instead of springing (rf106).
        double toward = vx * nx + vy * ny + vz * nz;
        double p = Math.max(0, pull(d - length) - toward);
        vx += nx * p;
        vy += ny * p;
        vz += nz * p;
        if (airborne) {
            double radial = vx * nx + vy * ny + vz * nz;
            double sx = vx - nx * radial, sy = vy - ny * radial, sz = vz - nz * radial; // along the arc
            vx += sx * SWING_CARRY;
            vy += sy * SWING_CARRY;
            vz += sz * SWING_CARRY;
            double w = wish[0] * nx + wish[1] * ny + wish[2] * nz;
            vx += (wish[0] - nx * w) * SWING_PUSH;
            vy += (wish[1] - ny * w) * SWING_PUSH;
            vz += (wish[2] - nz * w) * SWING_PUSH;
        }
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (speed > SWING_MAX_SPEED) {
            double k = SWING_MAX_SPEED / speed;
            vx *= k;
            vy *= k;
            vz *= k;
        }
        return new double[]{vx, vy, vz};
    }
}
