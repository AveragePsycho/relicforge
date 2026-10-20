package com.jams.relicforge.core.archivist.inside.heart;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan;

/**
 * The Heart's moves and its tendrils' cycle (blight/archivist-inside-design.md H4 again), pure: how long each move
 * takes, how hard it hits, which move the Fallen picks, how much a hit on it counts with its eye open or shut, where a
 * tendril's tip goes through its rear, slam, bloom and sweep. The entities ({@code archivist.inside.heart.TheHeart},
 * {@code HeartTendril}) run these; the renderers read the same timings so the poses line up with the hits.
 */
public final class HeartMoves {
    private HeartMoves() {}

    // ---- the Heart's shape per form --------------------------------------------------------------------------------

    /** Its hitbox caged (around its body, its middle where it hangs) and as the Fallen (5.5 tall, walkable in the hall). */
    public static final float CAGED_W = 2.6f, CAGED_H = 3.2f, FALLEN_W = 3.2f, FALLEN_H = 5.5f;
    /** Where the Fallen holds whoever it grabs (their middle), in its own frame: as HeartModels.GRIP_X/Y/Z draws it. */
    public static final double GRIP_X = 1.7, GRIP_Y = 3.4, GRIP_Z = 2.6;
    /** Its heartbeat, ticks. */
    public static final int BEAT = 30;

    // ---- the Fallen's moves ----------------------------------------------------------------------------------------

    /** Its moves (synced for its pose). */
    public static final int IDLE = 0, FALLING = 1, CHARGE_UP = 2, CHARGE = 3, STUN = 4, RECOVER = 5, SLAM_UP = 6, SLAM = 7,
            REACH = 8, HOLD = 9, BURST_UP = 10, BURST = 11;
    /** Region 7 (P3A-P5A): the plate throw (wind-up, hurl), the ledge leap (up, on the ledge, back down), the root lash, the drag to the pupil, the caged stare. */
    public static final int THROW_UP = 12, HURL = 13, LEAP_UP = 14, LEAP = 15, LEDGE = 16, DROP = 17, LASH_UP = 18, LASH = 19,
            DRAG = 20, STARE_UP = 21, STARE = 22;

    /** Wind-ups at no plate shed (ticks); each plate shed takes a tenth off. */
    public static final int CHARGE_UP_T = 26, SLAM_UP_T = 22, REACH_T = 14;
    /** The longest a charge runs, how long a wall stuns it (its eye open), a missed charge's recovery, a slam's. */
    public static final int CHARGE_T = 70, STUN_T = 100, RECOVER_T = 24, SLAM_T = 18;
    /** The longest it holds someone, how often it squeezes, and the presses (sneak taps, or their own hits) to break free. */
    public static final int HOLD_T = 120, SQUEEZE_EVERY = 20, MASH = 9;
    /** Rest between moves at no plate shed; ticks after a grab before it grabs again. */
    public static final int REST_T = 34, GRAB_COOLDOWN = 160;
    /** A charge's speed (blocks a tick) at no plate shed, and what each plate shed adds. */
    public static final double CHARGE_SPEED = 0.6, CHARGE_SPEED_SHED = 0.05;
    /** Its walk (a multiple of its speed attribute), and what each plate shed adds. */
    public static final double WALK = 0.85, WALK_SHED = 0.1;
    /** Ranges: grabbing (target from it), slamming, the least it charges from; how far from its grip it can seize. */
    public static final double GRAB_FROM = 4.6, SLAM_FROM = 6.5, CHARGE_FROM = 9, SEIZE = 3.4;
    /** A slam lands this far in front of it and reaches this far round. */
    public static final double SLAM_AHEAD = 2.4, SLAM_R = 6;
    /** Landing from its cage: its shockwave's reach. */
    public static final double LAND_R = 12;
    /** Hurt: a charge, a slam (at its middle; half at its edge), landing, each squeeze, being thrown, a last-stand burst. */
    public static final float CHARGE_HIT = 12, SLAM_HIT = 10, LAND_HIT = 6, SQUEEZE = 3, THROW = 4, BURST_HIT = 8;

    /** Health shares where it sheds plate: below each, one more shed. */
    public static final float[] SHED_AT = {0.75f, 0.5f, 0.3f};
    /** A hit with its eye shut counts this much; open, from in front (on the eye) and from elsewhere. */
    public static final float SHUT = 0.25f, EYE_FRONT = 1.6f, EYE_ELSEWHERE = 0.6f;

    /** Plates shed at {@code health} (a share of full), 0..3. */
    public static int shed(float health) {
        int n = 0;
        for (float at : SHED_AT) if (health < at) n++;
        return n;
    }

    /** The model's shed pose (HeartModels {@code shed}, 0..1) for {@code shed} plates gone. */
    public static float shedPose(int shed) {
        return switch (Math.max(0, Math.min(3, shed))) {
            case 0 -> 0;
            case 1 -> 0.3f;
            case 2 -> 0.6f;
            default -> 0.85f;
        };
    }

    /** How much of a hit of {@code amount} counts: shut eye, or open and on it (from in front) or not. */
    public static float taken(float amount, boolean eyeOpen, boolean front) {
        if (!eyeOpen) return amount * SHUT;
        return amount * (front ? EYE_FRONT : EYE_ELSEWHERE);
    }

    /** A wind-up of {@code base} ticks with {@code shed} plates gone (faster as it sheds). */
    public static int windup(int base, int shed) {
        return Math.max(4, Math.round(base * (1 - 0.1f * Math.max(0, Math.min(3, shed)))));
    }

    public static int rest(int shed) {
        return windup(REST_T, shed);
    }

    public static double chargeSpeed(int shed) {
        return CHARGE_SPEED + CHARGE_SPEED_SHED * Math.max(0, Math.min(3, shed));
    }

    public static double walk(int shed) {
        return WALK + WALK_SHED * Math.max(0, Math.min(3, shed));
    }

    /**
     * Which move it starts on a target {@code dist} away, {@code roll} a random 0..1: a grab up close (when it may), a
     * slam near, a charge from far off; -1 to walk closer.
     */
    public static int pick(double dist, double roll, boolean grabReady) {
        if (dist <= GRAB_FROM && grabReady && roll < 0.55) return REACH;
        if (dist <= SLAM_FROM) return SLAM_UP;
        if (dist >= CHARGE_FROM && roll < 0.75) return CHARGE_UP;
        return -1;
    }

    /** A slam's hurt to someone {@code d} from where it lands; 0 out of reach. */
    public static float slamHurt(double d) {
        if (d > SLAM_R) return 0;
        return (float) (SLAM_HIT * (1 - 0.5 * d / SLAM_R));
    }

    /** Whether a charge with its middle at (x, z), {@code half} wide (half its width), running along (dx, dz), meets the chamber's wall. */
    public static boolean atWall(double x, double z, double dx, double dz, double half) {
        double l = Math.hypot(dx, dz);
        if (l < 1e-6) return false;
        return HeartPlan.reach(x + dx / l * half, z + dz / l * half) >= Bands.HEART_R - 2;
    }

    // ---- the Fallen's further moves (P4A) ------------------------------------------------------------------------

    /** The plate throw: its wind-up, the slab's flight, the least it throws from, its landing's reach and hurt, its cooldown. */
    public static final int THROW_UP_T = 22, THROW_T = 12, SLAB_FLIGHT = 26, THROW_COOLDOWN = 220;
    public static final double THROW_FROM = 13, SLAB_R = 3.5;
    public static final float SLAB_HIT = 9;
    /** The ledge leap: crouching, the leap up, on the ledge (its swipe the first tick), the drop back, its cooldown; the swipe's reach and hurt. */
    public static final int LEAP_UP_T = 20, LEAP_T = 18, LEDGE_T = 22, DROP_T = 14, LEAP_COOLDOWN = 300;
    public static final double LEDGE_SWIPE_R = 6.5;
    public static final float LEDGE_SWIPE_HIT = 9;
    /** How long someone has to stay on a ledge before it goes up after them (ticks). */
    public static final int LEDGE_CAMP = 60;
    /** The root lash: its wind-up, its follow-through, its cooldown, its reach, how high its whip runs over its feet, its hurt. */
    public static final int LASH_UP_T = 18, LASH_T = 14, LASH_COOLDOWN = 140;
    public static final double LASH_R = 6.5, LASH_TOP = 1.2;
    public static final float LASH_HIT = 7;
    /** How many close round it (within {@link #LASH_R}) before it lashes. */
    public static final int LASH_CROWD = 2;
    /** A missed charge's slam: its short wind-up. */
    public static final int CHARGE_SLAM_UP_T = 10;
    /** A ram's blow to it (a share of its health) and the stun; the open pupil's fall: the stun and how much more hits count in the pit. */
    public static final float RAM_HURT = 0.08f, PIT_MULT = 1.5f;
    public static final int RAM_STUN = 80, PIT_STUN = 140;
    /** Dragged to the pupil for its last stand: blocks a tick. */
    public static final double DRAG_SPEED = 0.45;
    /** Falling from its cage, slowly: blocks a tick. */
    public static final double FALL_SPEED = 0.42;

    /** What the Fallen weighs when it picks a move. */
    public record Sight(double dist, boolean onLedge, int ledgeTicks, int crowd, boolean grabReady, boolean throwReady, boolean leapReady,
            boolean lashReady) {}

    /**
     * Which move it starts ({@code roll} a random 0..1), or -1 to walk closer: lash a crowd round it; go up after someone
     * who has stayed on a ledge (or throw at them); throw at someone far off now and then; else as {@link #pick}.
     */
    public static int pick(Sight s, double roll) {
        if (s.crowd() >= LASH_CROWD && s.lashReady() && roll < 0.7) return LASH_UP;
        if (s.onLedge()) {
            if (s.ledgeTicks() >= LEDGE_CAMP && s.leapReady() && roll < 0.65) return LEAP_UP;
            if (s.throwReady() && s.dist() >= 8) return THROW_UP;
            if (s.leapReady() && s.ledgeTicks() >= LEDGE_CAMP) return LEAP_UP;
        }
        if (s.dist() >= THROW_FROM && s.throwReady() && roll < 0.35) return THROW_UP;
        return pick(s.dist(), roll, s.grabReady());
    }

    /** Where something thrown or leaping from a to b is at {@code k} (0..1) of the way, arcing {@code height} over the straight line. */
    public static double[] arc(double ax, double ay, double az, double bx, double by, double bz, double height, double k) {
        k = Math.max(0, Math.min(1, k));
        double lift = 4 * height * k * (1 - k);
        return new double[] {ax + (bx - ax) * k, ay + (by - ay) * k + lift, az + (bz - az) * k};
    }

    /** Where it lands leaping onto rib i's ledge: on the ledge, in from its battery toward the hall. */
    public static double[] ledgeLanding(int rib) {
        double a = HeartPlan.ribAngle(rib), r = Bands.HEART_R - HeartPlan.LEDGE_DEEP + 2.2;
        return new double[] {Bands.HEART_X + 0.5 + Math.cos(a) * r, HeartPlan.LEDGE_STAND, Bands.HEART_Z + 0.5 + Math.sin(a) * r};
    }

    /** Where it drops back to from rib i's ledge: out on the floor toward the middle. */
    public static double[] ledgeDrop(int rib) {
        double a = HeartPlan.ribAngle(rib), r = Bands.HEART_R - HeartPlan.LEDGE_DEEP - 9;
        return new double[] {Bands.HEART_X + 0.5 + Math.cos(a) * r, FLOOR_TOP, Bands.HEART_Z + 0.5 + Math.sin(a) * r};
    }

    // ---- the caged Heart's stare (P3A) ---------------------------------------------------------------------------

    /** The stare: its wind-up (its eye fixing), how long it sweeps, the least and most rest between, its path's speed, reach, hurt. */
    public static final int STARE_UP_T = 30, STARE_T = 50, STARE_REST = 200, STARE_SPREAD = 100, STARE_HIT_EVERY = 10;
    public static final double STARE_SPEED = 0.42, STARE_R = 1.8, STARE_LEAD = 9;
    public static final float STARE_HIT = 5;

    /** Where the stare's spot starts on the floor for a target at (tx, tz): {@link #STARE_LEAD} short of them, on the Heart's side. */
    public static double[] stareStart(double hx, double hz, double tx, double tz) {
        double dx = hx - tx, dz = hz - tz, l = Math.hypot(dx, dz);
        if (l < 1e-6) return new double[] {tx + STARE_LEAD, tz};
        return new double[] {tx + dx / l * STARE_LEAD, tz + dz / l * STARE_LEAD};
    }

    /** The stare's spot a tick on, from (x, z) toward its target at (tx, tz), at most {@link #STARE_SPEED}. */
    public static double[] stareStep(double x, double z, double tx, double tz) {
        double dx = tx - x, dz = tz - z, l = Math.hypot(dx, dz);
        if (l <= STARE_SPEED) return new double[] {tx, tz};
        return new double[] {x + dx / l * STARE_SPEED, z + dz / l * STARE_SPEED};
    }

    // ---- the room's pace (P1A, P2A) --------------------------------------------------------------------------------

    /** Caged, it bucks the floor under players every this many ticks; how long a bucked plate stays up; hurt and lift. */
    public static final int BUCK_EVERY = 160, BUCK_STAY = 100;
    public static final float BUCK_HIT = 3;
    public static final double BUCK_LIFT = 0.95;
    /** Plates it bucks at once with {@code players} in the chamber. */
    public static int bucks(int players) {
        return Math.min(3, 1 + Math.max(0, players - 1) / 2);
    }

    /** The Fallen's slam tears up plates whose middles lie within this of where it lands; they stand this long. */
    public static final double TEAR_R = 15;
    public static final int TEAR_STAY = 180, TEAR_TELL = 8;
    /** The rams beat every this many ticks (four heartbeats) while the Fallen stands, this many at once; a ram's hurt. */
    public static final int RAM_EVERY = BEAT * 4, RAMS_AT_ONCE = 2;
    public static final float RAM_HIT = 8;
    /** After each plate it sheds the pupil stays open this long. */
    public static final int PUPIL_STAY = 200;
    /** The open pit's Blight wash: hurt every second. */
    public static final float WASH = 2;
    /** The last stand: the rams creep in every this many ticks; plates risen as cover before each burst, how many. */
    public static final int CREEP_EVERY = 160, COVER = 6;

    // ---- the last stand -----------------------------------------------------------------------------------------

    /** The last stand's burst: its wind-up, the rest between bursts, its ring's speed (blocks a tick) and start. */
    public static final int BURST_UP_T = 40, BURST_REST_T = 70;
    public static final double BURST_SPEED = 1.6, BURST_FROM = 2;

    /** How far the burst's ring has spread {@code age} ticks after it went off (none before its first tick). */
    public static double burstR(int age) {
        return age <= 0 ? 0 : BURST_FROM + BURST_SPEED * age;
    }

    /** How long the burst runs: until its ring is past the wall. */
    public static int burstT() {
        return (int) Math.ceil((Bands.HEART_R + 3 - BURST_FROM) / BURST_SPEED);
    }

    /** Whether the ring, from {@code was} to {@code now} this tick, passes someone {@code d} from the Heart. */
    public static boolean burstPasses(double was, double now, double d) {
        return d > was - 0.75 && d <= now + 0.75;
    }

    // ---- the tendrils ---------------------------------------------------------------------------------------------

    /** A tendril's phases (synced for its pose). */
    public static final int T_IDLE = 0, T_REAR = 1, T_SLAM = 2, T_BLOOM = 3, T_RETRACT = 4, T_SWEEP_UP = 5, T_SWEEP = 6;
    /** Phase lengths, ticks. */
    public static final int REAR_T = 32, SLAM_DOWN_T = 6, BLOOM_T = 80, RETRACT_T = 24, SWEEP_UP_T = 26, SWEEP_T = 36;
    /** Idle between cycles: at least, plus up to. */
    public static final int IDLE_MIN = 40, IDLE_SPREAD = 50;
    /** A slam's reach and hurt; a sweep's hurt, its reach round the lying tendril, and how high its blade runs. */
    public static final double T_SLAM_R = 3.5, SWEEP_REACH = 1.6, SWEEP_TOP = 0.8;
    public static final float T_SLAM_HIT = 10, SWEEP_HIT = 7;
    /** How far from its rib's ledge battery a slam still drains it. */
    public static final double LEDGE_NEAR = 4;
    /** The farthest a tendril reaches from its root. */
    public static final double T_REACH = 62;
    /** How often a cycle is a sweep rather than a slam. */
    public static final double SWEEP_CHANCE = 0.3;
    /** How far round from its rib a sweep swings, either side (radians). */
    public static final double SWEEP_ARC = 0.9;

    /** A ledge at least this full draws its rib's tendril to it first (P3A). */
    public static final double LEDGE_DRAW = 0.75;

    /** A rear or idle of {@code base} ticks with {@code cuts} tendrils cut: a tenth quicker for each (at most half). */
    public static int hasted(int base, int cuts) {
        return Math.max(1, Math.round(base * (1 - Math.min(0.5f, 0.1f * Math.max(0, cuts)))));
    }

    /** The order the six first strike in: neighbours apart. */
    private static final int[] ORDER = {0, 3, 1, 4, 2, 5};

    /** The first idle of rib {@code rib}'s tendril, so the six don't all start together. */
    public static int stagger(int rib) {
        return 20 + ORDER[Math.floorMod(rib, ORDER.length)] * 37;
    }

    /** The floor someone stands on: its top. */
    public static final int FLOOR_TOP = RingPlan.FLOOR + 1;

    /** Whether (x, z) is in rib {@code rib}'s half of the hall (within a quarter turn of its rib, inside the wall). */
    public static boolean inSector(int rib, double x, double z) {
        if (HeartPlan.reach(x, z) > Bands.HEART_R - 0.5) return false;
        double a = Math.atan2(z - Bands.HEART_Z - 0.5, x - Bands.HEART_X - 0.5);
        double d = Math.abs(Math.IEEEremainder(a - HeartPlan.ribAngle(rib), Math.PI * 2));
        return d <= Math.PI / 2 + 0.1;
    }

    /** Whether a slam landing at (x, y, z) is on rib {@code rib}'s ledge, by its battery. */
    public static boolean onLedge(int rib, double x, double y, double z) {
        double[] c = HeartPlan.cell(rib);
        return Math.hypot(x - c[0], z - c[1]) <= LEDGE_NEAR && y >= HeartPlan.LEDGE_STAND - 1.5;
    }

    /** An aim at (x, y, z) kept inside the hall, on the floor or a ledge, and in reach of the root at (bx, by, bz). */
    public static double[] clampAim(double bx, double by, double bz, double x, double y, double z) {
        double cx = Bands.HEART_X + 0.5, cz = Bands.HEART_Z + 0.5;
        double r = HeartPlan.reach(x, z), max = Bands.HEART_R - 1.5;
        if (r > max) {
            x = cx + (x - cx) / r * max;
            z = cz + (z - cz) / r * max;
        }
        y = y >= HeartPlan.LEDGE_STAND - 0.5 ? HeartPlan.LEDGE_STAND : FLOOR_TOP;
        double dx = x - bx, dy = y - by, dz = z - bz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > T_REACH) {
            // pull it in along the floor toward the root until it's in reach
            double h = Math.hypot(dx, dz), want = Math.sqrt(Math.max(0, T_REACH * T_REACH - dy * dy));
            if (h > 1e-6) {
                x = bx + dx / h * want;
                z = bz + dz / h * want;
            }
        }
        return new double[] {x, y, z};
    }

    /** Where rib {@code rib}'s tendril hangs at rest from its root (bx, by, bz): out toward its rib, down, swaying with {@code t}. */
    public static double[] rest(int rib, double bx, double by, double bz, double t) {
        double a = HeartPlan.ribAngle(rib) + 0.18 * Math.sin(t * 0.021 + rib * 1.3);
        double out = 10 + 1.5 * Math.sin(t * 0.033 + rib);
        return new double[] {bx + Math.cos(a) * out, by - 12 + 1.2 * Math.sin(t * 0.027 + rib * 0.7), bz + Math.sin(a) * out};
    }

    /** Where the tip rears to over an aim at (ax, ay, az): back toward its root and well up, the blade drawn over it. */
    public static double[] rear(double bx, double by, double bz, double ax, double ay, double az) {
        double y = Math.min(ay + 11, by + 4);
        return new double[] {ax + (bx - ax) * 0.38, y, az + (bz - az) * 0.38};
    }

    /** Where a sweep's blade is at {@code k} (0..1) through it: round its rib at radius {@code r}, from one side to the other ({@code dir} 1 or -1). */
    public static double[] sweep(int rib, double r, int dir, double k) {
        double a = HeartPlan.ribAngle(rib) + dir * SWEEP_ARC * (2 * Math.max(0, Math.min(1, k)) - 1);
        return new double[] {Bands.HEART_X + 0.5 + Math.cos(a) * r, FLOOR_TOP, Bands.HEART_Z + 0.5 + Math.sin(a) * r};
    }

    /** A sweep's radius for a target {@code r} from the middle. */
    public static double sweepR(double r) {
        return Math.max(14, Math.min(Bands.HEART_R - 4, r));
    }

    /**
     * Where the bloom lies on a slammed tendril from its root (bx, by, bz) to its blade on the ground (tx, ty, tz): back
     * along the ground toward the root, about a seventh of the chain from the blade (where HeartModels opens it).
     */
    public static double[] bloomAt(double bx, double by, double bz, double tx, double ty, double tz) {
        double dx = bx - tx, dy = by - ty, dz = bz - tz;
        double span = Math.sqrt(dx * dx + dy * dy + dz * dz), h = Math.hypot(dx, dz);
        double back = Math.min(h * 0.5, span * 0.135);
        double girth = Math.max(0.45, Math.min(1.7, span * 0.016));
        double ox = h < 1e-6 ? 0 : dx / h * back, oz = h < 1e-6 ? 0 : dz / h * back;
        return new double[] {tx + ox, ty + girth * 0.6, tz + oz};
    }

    /** Smoothstep. */
    public static double ease(double k) {
        k = Math.max(0, Math.min(1, k));
        return k * k * (3 - 2 * k);
    }

    /** {@code a} to {@code b} at {@code k} (0..1). */
    public static double[] lerp(double[] a, double[] b, double k) {
        return new double[] {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    /** The caged Heart's beat, 0..1 (1 squeezed), {@code t} ticks in: a lub and a softer dub each {@link #BEAT}. */
    public static float beat(float t) {
        float p = (t % BEAT + BEAT) % BEAT / BEAT;
        float lub = Math.max(0, 1 - Math.abs(p - 0.06f) / 0.1f), dub = Math.max(0, 1 - Math.abs(p - 0.28f) / 0.1f) * 0.65f;
        return Math.max(lub, dub);
    }
}
