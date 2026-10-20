package com.jams.relicforge.core.archivist.inside.guardian;

/**
 * The Scrivener's moves (blight/archivist-inside-design.md G6A), pure: how long each takes, how hard it hits, which it
 * picks, how much a hit on it counts, and the geometry of its strokes and its wipe in its own frame. The entity
 * ({@code archivist.inside.guardian.Scrivener}) runs these; its renderer reads the same timings so the hand's pose
 * (GuardianModels.scrivener) lines up with the ink.
 *
 * <p>The hand hangs from an anchor on the floor that faces +z in its own frame (the model's frame): it WRITEs a line
 * from {@link #STROKE_X0} to {@link #STROKE_X1} at {@link #STROKE_Z} (the line burns, or rises into a wall of ink), it
 * ERASEs the page under its flat palm (a patch {@link #ERASE_X0}..{@link #ERASE_X1} by {@link #ERASE_Z0}..{@link #ERASE_Z1}
 * goes for {@link #ERASED_T} ticks), and every {@link #DIP_EVERY} moves it DIPs into its inkwell. Font poured into the
 * well while it dips ({@link #CHOKE_AT} in all) CHOKEs it: it slumps palm up, its seal open, and only then does a hit
 * count in full.
 */
public final class ScrivenerMoves {
    private ScrivenerMoves() {}

    // ---- the frame (as GuardianModels draws it: the client test checks they agree) -------------------------------------

    /** The line it writes, in its frame. */
    public static final double STROKE_X0 = -4.0, STROKE_X1 = 4.5, STROKE_Z = 3.4;
    /** Where its inkwell stands in its frame. */
    public static final double INKWELL_X = -5.5, INKWELL_Z = -0.8;
    /** The patch its palm wipes, in its frame (the palm runs from +x to -x). */
    public static final double ERASE_X0 = -3.5, ERASE_X1 = 4.0, ERASE_Z0 = 1.0, ERASE_Z1 = 5.0;
    /** Where the palm is across the wipe, from and to (its frame's x). */
    public static final double PALM_FROM = 3.5, PALM_TO = -3.0;
    /** Where its hand slumps when it chokes, in its frame (by the well), and how high. */
    public static final double SLUMP_X = INKWELL_X + 3.6, SLUMP_Y = 1.5, SLUMP_Z = INKWELL_Z + 2.0;

    /** The length of a stroke. */
    public static double strokeLength() {
        return STROKE_X1 - STROKE_X0;
    }

    // ---- moves ------------------------------------------------------------------------------------------------------

    /** Its moves (synced for its pose). */
    public static final int IDLE = 0, AIM = 1, STROKE = 2, WIPE_UP = 3, WIPE = 4, DIP = 5, CHOKE = 6, RECOVER = 7;

    /** Wind-ups (ticks) in its first half; faster in its second ({@link #windup}). */
    public static final int AIM_T = 26, WIPE_UP_T = 34;
    /** A stroke, a wipe, a dip, a choke, getting up after it. */
    public static final int STROKE_T = 40, WIPE_T = 22, DIP_T = 72, CHOKE_T = 110, RECOVER_T = 30;
    /** After a stroke, a dip or a wipe the hand eases back to its poise over this long (its model input runs 1 to 2). */
    public static final int EASE_BACK_T = 12;
    /** Rest between moves in its first half. */
    public static final int REST_T = 26;
    /** How long it glides into place at the start of a move (at most the move's length). */
    public static final int GLIDE_T = 20;
    /** Moves between dips. */
    public static final int DIP_EVERY = 3;
    /** With nobody in its arena this long it goes back to its desk, whole again. */
    public static final int RESET_T = 600;

    /** A burning stripe lasts this long once written; a wall stands this long; an erased patch is gone this long. */
    public static final int STRIPE_LIFE = 200, WALL_LIFE = 240, ERASED_T = 200;
    /** A wall's height in blocks. */
    public static final int WALL_H = 2;
    /** Within this of a line's middle you're on it (it burns you). */
    public static final double ON_LINE = 0.9;
    /** Within this of the nib as it passes, it strikes you. */
    public static final double NIB_R = 1.2;

    /** Hurt: the nib striking, a burn (each second on a line), the page spitting you back up out of an erased patch. */
    public static final float NIB_HIT = 7, BURN = 4, SPAT = 6;
    /** Burn's lingering: wither and slowness, ticks. */
    public static final int BURN_WITHER = 60, BURN_SLOW = 30;

    /** The dip's pour window (a share of the dip): from the nib reaching the well to its leaving. */
    public static final double POUR_FROM = 0.25, POUR_TO = 0.9;
    /** Font (in shares) poured into its well during one dip that chokes it. */
    public static final double CHOKE_AT = 0.15;

    /** Its health at no extra players, and what each extra player on the ring adds (a share of it). */
    public static final float HEALTH = 1100, HEALTH_PER = 0.5f;
    /** A hit counts this much while it chokes (its seal open), and this much otherwise. */
    public static final float OPEN = 1.5f, SHUT = 0.2f;
    /** Below this share of its health it's in its second half: quicker, two strokes at a time. */
    public static final float HALF = 0.5f;

    /** Its full health with {@code players} on ring three. */
    public static float maxHealth(int players) {
        return HEALTH * (1 + HEALTH_PER * (Math.max(1, players) - 1));
    }

    /** How much a hit of {@code amount} counts, choking or not. */
    public static float taken(float amount, boolean choking) {
        return amount * (choking ? OPEN : SHUT);
    }

    public static boolean secondHalf(float health) {
        return health < HALF;
    }

    /** A wind-up of {@code base} ticks (a fifth quicker in its second half, never under 15). */
    public static int windup(int base, boolean second) {
        return second ? Math.max(15, Math.round(base * 0.8f)) : base;
    }

    public static int rest(boolean second) {
        return second ? Math.round(REST_T * 0.65f) : REST_T;
    }

    /** Strokes in one WRITE. */
    public static int strokes(boolean second) {
        return second ? 2 : 1;
    }

    /** The stroke numbered {@code n} (counted over the fight) rises into a wall (every other one does). */
    public static boolean wall(int n) {
        return n % 2 == 1;
    }

    /** Its next move from IDLE: DIP after {@link #DIP_EVERY} moves, else ERASE now and then (never twice running), else WRITE. */
    public static int pick(int sinceDip, boolean lastErased, double roll) {
        if (sinceDip >= DIP_EVERY) return DIP;
        if (!lastErased && roll < 0.4) return WIPE_UP;
        return AIM;
    }

    /** Whether {@code age} ticks into a dip the well takes Font. */
    public static boolean pouring(int age) {
        double k = age / (double) DIP_T;
        return k >= POUR_FROM && k <= POUR_TO;
    }

    // ---- poses (the renderer's inputs) ------------------------------------------------------------------------------

    /** How far a stroke has drawn its line {@code age} ticks in, 0..1 (the model's nib: set down, then along). */
    public static double drawn(double age) {
        return span(age / STROKE_T, 0.1, 0.95);
    }

    /** The model's {@code write} input {@code age} ticks into a stroke. */
    public static float write(double age) {
        return (float) clamp01(age / STROKE_T);
    }

    /** The model's {@code erase} input: laying the hand flat over the wind-up, then the wipe. */
    public static float erase(int move, double age, int windup) {
        if (move == WIPE_UP) return (float) (0.22 * clamp01(age / Math.max(1, windup)));
        if (move == WIPE) return (float) (0.22 + 0.78 * clamp01(age / WIPE_T));
        return 0;
    }

    /** Where the palm is (its frame's x) {@code age} ticks into the wipe, as the model sweeps it. */
    public static double palm(double age) {
        double u = span(0.22 + 0.78 * clamp01(age / WIPE_T), 0.2, 1);
        return PALM_FROM + (PALM_TO - PALM_FROM) * ease(u);
    }

    /** The model's {@code dip} input. */
    public static float dip(double age) {
        return (float) clamp01(age / DIP_T);
    }

    /** The model's {@code choke} input: choking it slumps over 40 ticks; getting up it rises again. */
    public static float choke(int move, double age) {
        if (move == CHOKE) return (float) clamp01(age / 40);
        if (move == RECOVER) return (float) (1 - clamp01(age / RECOVER_T));
        return 0;
    }

    // ---- the frame --------------------------------------------------------------------------------------------------

    /** (mx, mz) in its frame to a world offset {x, z}, its yaw {@code yawDeg} (as an entity's yRot: +z faces (-sin, cos)). */
    public static double[] toWorld(double yawDeg, double mx, double mz) {
        double a = Math.toRadians(yawDeg), c = Math.cos(a), s = Math.sin(a);
        return new double[] {mx * c - mz * s, mx * s + mz * c};
    }

    /** A world offset (wx, wz) to its frame {mx, mz}. */
    public static double[] toModel(double yawDeg, double wx, double wz) {
        double a = Math.toRadians(yawDeg), c = Math.cos(a), s = Math.sin(a);
        return new double[] {wx * c + wz * s, -wx * s + wz * c};
    }

    /** The yaw that lays its stroke along world direction (dx, dz). */
    public static double strokeYaw(double dx, double dz) {
        return Math.toDegrees(Math.atan2(dz, dx));
    }

    /** The yaw that faces it along world direction (dx, dz). */
    public static double facingYaw(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Where its anchor goes so its stroke starts at world (ax, az), laid along {@code yawDeg}: {x, z}. */
    public static double[] anchorForStroke(double ax, double az, double yawDeg) {
        double[] o = toWorld(yawDeg, STROKE_X0, STROKE_Z);
        return new double[] {ax - o[0], az - o[1]};
    }

    /** Where its anchor goes so its wipe's middle lies on world (cx, cz): {x, z}. */
    public static double[] anchorForWipe(double cx, double cz, double yawDeg) {
        double[] o = toWorld(yawDeg, (ERASE_X0 + ERASE_X1) / 2, (ERASE_Z0 + ERASE_Z1) / 2);
        return new double[] {cx - o[0], cz - o[1]};
    }

    /** Where its anchor goes so its inkwell stands at world (ix, iz): {x, z}. */
    public static double[] anchorForWell(double ix, double iz, double yawDeg) {
        double[] o = toWorld(yawDeg, INKWELL_X, INKWELL_Z);
        return new double[] {ix - o[0], iz - o[1]};
    }

    /** Whether a point in its frame lies in the patch its palm wipes. */
    public static boolean inWipe(double mx, double mz) {
        return mx >= ERASE_X0 && mx <= ERASE_X1 && mz >= ERASE_Z0 && mz <= ERASE_Z1;
    }

    /**
     * The line it writes across a target at (tx, tz) in its arena round (hx, hz) of radius {@code r}: across the way
     * from its home to the target (turned by {@code turn} radians), its middle {@code slide} along it from the target,
     * pulled in so both ends lie inside the arena. {x0, z0, x1, z1}.
     */
    public static double[] lineAcross(double hx, double hz, double r, double tx, double tz, double turn, double slide) {
        double ox = tx - hx, oz = tz - hz, d = Math.hypot(ox, oz);
        double base = d < 1.5 ? turn : Math.atan2(oz, ox) + Math.PI / 2 + turn;
        double dx = Math.cos(base), dz = Math.sin(base), half = strokeLength() / 2;
        double cx = tx + dx * slide, cz = tz + dz * slide;
        double lim = Math.max(half + 0.5, r);
        // pull the middle in toward home until both ends are inside
        for (int i = 0; i < 40; i++) {
            if (Math.hypot(cx + dx * half - hx, cz + dz * half - hz) <= lim && Math.hypot(cx - dx * half - hx, cz - dz * half - hz) <= lim) break;
            cx += (hx - cx) * 0.1;
            cz += (hz - cz) * 0.1;
        }
        return new double[] {cx - dx * half, cz - dz * half, cx + dx * half, cz + dz * half};
    }

    /** The distance from (px, pz) to the segment (x0, z0)-(x1, z1). */
    public static double toSegment(double px, double pz, double x0, double z0, double x1, double z1) {
        double dx = x1 - x0, dz = z1 - z0, l2 = dx * dx + dz * dz;
        double k = l2 < 1e-9 ? 0 : clamp01(((px - x0) * dx + (pz - z0) * dz) / l2);
        return Math.hypot(px - (x0 + dx * k), pz - (z0 + dz * k));
    }

    /** The shortest turn from yaw {@code a} to yaw {@code b}, degrees, taken {@code k} of the way. */
    public static double turnToward(double a, double b, double k) {
        double d = ((b - a) % 360 + 540) % 360 - 180;
        return a + d * clamp01(k);
    }

    // ---- maths ------------------------------------------------------------------------------------------------------

    public static double clamp01(double k) {
        return Math.max(0, Math.min(1, k));
    }

    /** Where {@code k} is between {@code a} and {@code b}, 0..1. */
    public static double span(double k, double a, double b) {
        return clamp01((k - a) / (b - a));
    }

    public static double ease(double k) {
        k = clamp01(k);
        return k * k * (3 - 2 * k);
    }
}
