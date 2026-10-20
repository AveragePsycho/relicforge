package com.jams.relicforge.core.archivist.inside.guardian;

/**
 * Ring one's guardian, the Phagocyte (blight/archivist-inside-design.md G6A), pure: its moves' timings and reach, how
 * hard each hits, which move it picks, how much a hit on it counts with its iris shield open or shut, how many hits on its
 * nucleus a swallowed player needs to burst out, and the poses the renderer reads for each move (so the model lines up
 * with the hits). The entity ({@code archivist.inside.guardian.Phagocyte}) runs these.
 *
 * <p>Its fight: it drifts after the nearest player; ROLLs at them along the band (a wind-up where it rears and spins up,
 * then a straight run along x that tramples and throws whoever it rolls through, braking at its arena's edge); SLAMs
 * (rears up, drops, a shockwave round it), after which its iris shield stands open for {@link #IRIS_T}: only then do hits
 * from outside count in full; and LUNGEs to swallow one player, who is held inside, digested slowly, and fights its
 * nucleus (every hit of theirs counts in full) to burst out, or is spat out after {@link #HOLD_T}.
 */
public final class PhagocyteMoves {
    private PhagocyteMoves() {}

    /** Its moves (synced for its pose). */
    public static final int IDLE = 0, ROLL_UP = 1, ROLL = 2, BRAKE = 3, SLAM_UP = 4, SLAM = 5, LUNGE = 6, HOLD = 7, RECOVER = 8;

    // ---- timings (ticks) -----------------------------------------------------------------------------------------

    /** Wind-ups: rearing and spinning up to roll, rearing to slam (its last {@link #DROP_T} the drop), the pods reaching to swallow. */
    public static final int ROLL_UP_T = 26, SLAM_UP_T = 26, DROP_T = 5, LUNGE_T = 20;
    /** The longest a roll runs, braking after it, a slam's recovery (squash and back), a missed lunge's recovery. */
    public static final int ROLL_T = 70, BRAKE_T = 18, SLAM_T = 26, RECOVER_T = 22;
    /** How long its iris stands open after a slam, and after someone bursts out of it. */
    public static final int IRIS_T = 75, BURST_IRIS_T = 60;
    /** Holding someone: dragged in through the iris, the longest it holds them before it spits them out, how often it digests. */
    public static final int DRAG_T = 8, HOLD_T = 160, DIGEST_EVERY = 20;
    /** Rest between moves; after a swallow before it swallows again; with no one in its arena before it settles back home whole. */
    public static final int REST_T = 28, SWALLOW_COOLDOWN = 220, RESET_T = 600;

    // ---- reach and hurt -------------------------------------------------------------------------------------------

    /** A roll's speed (blocks a tick), how fast it steers across the band toward its target while rolling and winding up. */
    public static final double ROLL_SPEED = 0.55, ROLL_STEER = 0.04, WINDUP_STEER = 0.08;
    /** Ranges (target from it): the most it lunges from, the most it slams from, the least it rolls from. */
    public static final double LUNGE_FROM = 6.5, SLAM_FROM = 7.5, ROLL_FROM = 7;
    /** A slam's shockwave round it on the floor, and how high off the floor it still reaches. */
    public static final double SLAM_R = 7.5, SLAM_HIGH = 2.2;
    /** Where its front pods grab (in its own frame: x across, y up from its feet, z forward) and how far round that they catch. */
    public static final double GRAB_X = 0, GRAB_Y = 1.1, GRAB_Z = 5.3, GRAB_R = 2.6;
    /**
     * Where a swallowed player stands inside it (their feet), in its own frame: in front of the nucleus, behind the iris
     * (as GuardianModels.HELD_X/Y/Z draws it).
     */
    public static final double HELD_X = 0, HELD_Y = 1.55, HELD_Z = 0.7;
    /** Hurt: rolling through someone, a slam (at its middle; {@link #SLAM_EDGE} of it at the shockwave's edge), digesting, spitting out. */
    public static final float ROLL_HIT = 8, SLAM_HIT = 9, SLAM_EDGE = 0.55f, DIGEST = 2, SPIT_HIT = 4;
    /** Hits on its nucleus from inside to burst out; a hit from outside on its open iris while it holds someone counts this much toward it. */
    public static final float NUCLEUS_HITS = 5, HELP = 0.5f;

    // ---- the shield -----------------------------------------------------------------------------------------------

    /** A hit from outside with its iris shut counts this much; open, on the iris (from in front) and from elsewhere. */
    public static final float SHUT = 0.1f, IRIS_FRONT = 1f, IRIS_ELSEWHERE = 0.6f;

    /** What a hit of {@code amount} from outside comes to: its iris open or shut, struck from in front of it or not. */
    public static float taken(float amount, boolean irisOpen, boolean front) {
        if (!irisOpen) return amount * SHUT;
        return amount * (front ? IRIS_FRONT : IRIS_ELSEWHERE);
    }

    /** Whether a hit counts as on its front (the iris): {@code dot} is the hit's direction from it against its facing, both level and unit. */
    public static boolean front(double dot) {
        return dot > 0.2;
    }

    // ---- health ---------------------------------------------------------------------------------------------------

    /** Its health with no one but one player on ring one. */
    public static final float BASE_HEALTH = 900;

    /** Its full health with {@code players} on ring one: half again for each past the first. */
    public static float health(int players) {
        int n = Math.max(1, Math.min(8, players));
        return BASE_HEALTH * (1 + 0.5f * (n - 1));
    }

    // ---- picking a move ---------------------------------------------------------------------------------------------

    /**
     * What it does next on a target {@code dist} away (level), with {@code roll} (0..1) a fresh random number, whether it
     * may swallow now, and the moves since its last slam. -1: nothing yet (it drifts toward them). It slams often enough
     * that its iris opens: after {@link #SLAMS_EVERY} other moves, a slam comes first whenever they're in reach of it.
     */
    public static int pick(double dist, double roll, boolean canSwallow, int sinceSlam) {
        if (dist <= SLAM_FROM && sinceSlam >= SLAMS_EVERY) return SLAM_UP;
        if (canSwallow && dist <= LUNGE_FROM && roll < 0.45) return LUNGE;
        if (dist <= SLAM_FROM) return roll < 0.8 ? SLAM_UP : -1;
        if (dist >= ROLL_FROM) return roll < 0.75 ? ROLL_UP : -1;
        return -1;
    }

    /** Other moves after which the next one in reach is a slam. */
    public static final int SLAMS_EVERY = 2;

    // ---- rolling -----------------------------------------------------------------------------------------------------

    /** The way a roll at a target {@code dx} along the band runs: +1 or -1 (never 0). */
    public static int rollDir(double dx) {
        return dx < 0 ? -1 : 1;
    }

    /**
     * Whether a roll running {@code dir} along x from {@code x} has reached its arena's edge ({@code arena} round
     * {@code homeX}), its body {@code half} wide each side.
     */
    public static boolean atEdge(double x, int dir, double homeX, double arena, double half) {
        return (x - homeX) * dir + half >= arena;
    }

    /** Whether a roll may start at all from {@code x} running {@code dir}: not with less than a few blocks to its edge. */
    public static boolean roomToRoll(double x, int dir, double homeX, double arena, double half) {
        return !atEdge(x + dir * 4, dir, homeX, arena, half);
    }

    /** A step of at most {@code max} from {@code at} toward {@code want}. */
    public static double steer(double at, double want, double max) {
        double d = want - at;
        return Math.max(-max, Math.min(max, d));
    }

    // ---- the slam ----------------------------------------------------------------------------------------------------

    /** A slam's hurt at {@code dist} (level) from its middle: {@link #SLAM_HIT} there down to {@link #SLAM_EDGE} of it at the edge; none past it. */
    public static float slamHurt(double dist) {
        if (dist > SLAM_R) return 0;
        double k = Math.max(0, dist) / SLAM_R;
        return (float) (SLAM_HIT * (1 - (1 - SLAM_EDGE) * k));
    }

    // ---- the swallow ---------------------------------------------------------------------------------------------------

    /** Whether someone at ({@code x}, {@code y}, {@code z}) in its own frame (y their middle) is caught by its pods. */
    public static boolean caught(double x, double y, double z) {
        double dx = x - GRAB_X, dz = z - GRAB_Z;
        return dx * dx + dz * dz <= GRAB_R * GRAB_R && y > -1 && y < GRAB_Y + 3;
    }

    /** How far a swallowed player has been dragged from where they were caught to where they're held, {@code since} ticks into being held (0..1). */
    public static double drag(int since) {
        if (since >= DRAG_T) return 1;
        double k = Math.max(0, since) / (double) DRAG_T;
        return k * k * (3 - 2 * k);
    }

    /** Whether a swallowed player with {@code hits} on its nucleus bursts out. */
    public static boolean burst(float hits) {
        return hits >= NUCLEUS_HITS - 1e-4f;
    }

    // ---- poses (the renderer's inputs) ---------------------------------------------------------------------------------

    /** GuardianModels' slam input {@code since} ticks into {@code move}: rear (to 0.45), drop (to 0.6) at its wind-up's end, squash and recover; 0 otherwise. */
    public static float slamPose(int move, float since) {
        if (move == SLAM_UP) {
            float rear = SLAM_UP_T - DROP_T;
            if (since < rear) return 0.45f * Math.max(0, since) / rear;
            return 0.45f + 0.15f * Math.min(1, (since - rear) / DROP_T);
        }
        if (move == SLAM) return 0.6f + 0.4f * Math.min(1, Math.max(0, since) / SLAM_T);
        return 0;
    }

    /** A little rear as it winds up a roll (as a slam input, so it lifts up and back), 0 otherwise. */
    public static float rearPose(int move, float since) {
        return move == ROLL_UP ? 0.14f * Math.min(1, Math.max(0, since) / ROLL_UP_T) : 0;
    }

    /** GuardianModels' charge input: spinning up through a roll's wind-up, full while rolling, easing off braking. */
    public static float chargePose(int move, float since) {
        return switch (move) {
            case ROLL_UP -> 0.6f * Math.min(1, Math.max(0, since) / ROLL_UP_T);
            case ROLL -> 1f;
            case BRAKE -> Math.max(0, 1 - Math.max(0, since) / BRAKE_T);
            default -> 0f;
        };
    }

    /** How fast its rings spin in place winding up a roll, radians a tick (the roll itself spins them by the ground it covers). */
    public static float spinUp(int move, float since) {
        return move == ROLL_UP ? 0.35f * Math.min(1, Math.max(0, since) / ROLL_UP_T) : 0;
    }

    /** GuardianModels' swallow input: its pods reaching out (to 0.5) through a lunge, dragging in (to 1) and holding. */
    public static float swallowPose(int move, float since) {
        if (move == LUNGE) return 0.5f * Math.min(1, Math.max(0, since) / LUNGE_T);
        if (move == HOLD) return 0.5f + 0.5f * Math.min(1, Math.max(0, since) / DRAG_T);
        return 0;
    }
}
