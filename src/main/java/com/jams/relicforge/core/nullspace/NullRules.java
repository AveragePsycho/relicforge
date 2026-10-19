package com.jams.relicforge.core.nullspace;

/**
 * The Nullspace's rules as plain numbers (rf445), so the field and its points can be tested without a world.
 *
 * <p><b>The field.</b> Anything coming at you inside it keeps only part of its approach each tick, less the
 * deeper it is ({@link #keep}): a shot slows to a crawl and hangs short of you, a charging creature wades.
 * At the {@link #INNER} edge the approach is gone. Only the part of a motion that points at you is touched:
 * a thing going past, or away, moves freely.
 *
 * <p><b>Poise.</b> The field gets cheaper the longer it holds without a blow getting through ({@link #upkeep}).
 *
 * <p><b>Points.</b> A pull point draws things in on a spiral, a push point throws them out; at Mythic a pull and
 * a push point set down together fuse into an {@link Point#ERASE erasure}, a point that unmakes what reaches it.
 */
public final class NullRules {
    private NullRules() {}

    /** Nothing coming at you gets closer than this (blocks from your chest). */
    public static final double INNER = 1.25;
    /** Stops it takes before the field knows a kind of thing (rf445 default; a rite may say otherwise). */
    public static final int KNOW = 12;
    /** Seconds an unbroken field takes to reach full poise. */
    public static final double POISE_SECONDS = 20;
    /** A blow smaller than this doesn't break poise (a cactus prick, a drip of poison). */
    public static final double POISE_BREAK = 2.0;
    /** An approach slower than this (blocks a tick) counts as stopped: a shot held, a creature pressed to the edge. */
    public static final double STOPPED = 0.05;
    /** How close (blocks) a point must be set to one of the other kind to fuse with it. */
    public static final double FUSE = 3.0;
    /** An erasure's heart: what reaches it is unmade. */
    public static final double HEART = 1.5;
    /** Seconds an erasure stands. */
    public static final int ERASE_SECONDS = 4;
    /** A point opened by a hit (not placed): its reach and seconds. */
    public static final double HIT_POINT_RADIUS = 4;
    public static final int HIT_POINT_SECONDS = 3;

    public enum Point {
        PULL, PUSH, ERASE;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Point of(String id) {
            for (Point p : values()) if (p.id().equals(id)) return p;
            return PULL;
        }

        /** The kind a point of this one fuses with. */
        public Point opposite() {
            return this == PULL ? PUSH : this == PUSH ? PULL : ERASE;
        }
    }

    /**
     * The share of its approach a thing {@code d} blocks from you keeps this tick: all of it at the field's edge,
     * {@code 1 - slow} of it at the inner edge, nothing inside that. A known kind is held harder (the share squared).
     */
    public static double keep(double d, double radius, double slow, boolean known) {
        if (d >= radius) return 1;
        if (d <= INNER) return 0;
        double t = (d - INNER) / Math.max(1e-6, radius - INNER);
        double k = 1 - slow * (1 - Math.pow(t, 1.2));
        k = Math.max(0, Math.min(1, k));
        return known ? k * k : k;
    }

    /**
     * A motion {@code v} of a thing at offset {@code rel} from your chest, with its approach scaled by {@code keep}:
     * returned as {vx, vy, vz}. Only the part along {@code -rel} (towards you) changes.
     */
    public static double[] damp(double[] v, double[] rel, double keep) {
        double d = Math.sqrt(rel[0] * rel[0] + rel[1] * rel[1] + rel[2] * rel[2]);
        if (d < 1e-6) return v.clone();
        double ix = -rel[0] / d, iy = -rel[1] / d, iz = -rel[2] / d;
        double approach = v[0] * ix + v[1] * iy + v[2] * iz;
        if (approach <= 0) return v.clone();
        double cut = approach * (1 - keep);
        return new double[] {v[0] - ix * cut, v[1] - iy * cut, v[2] - iz * cut};
    }

    /** How fast something is coming at you (blocks a tick; 0 or less: it isn't). */
    public static double approach(double[] v, double[] rel) {
        double d = Math.sqrt(rel[0] * rel[0] + rel[1] * rel[1] + rel[2] * rel[2]);
        if (d < 1e-6) return 0;
        return -(v[0] * rel[0] + v[1] * rel[1] + v[2] * rel[2]) / d;
    }

    /** Poise (0 to 1) after the field has held unbroken for {@code ticks}. */
    public static double poise(long ticks, double poiseSeconds) {
        return Math.max(0, Math.min(1, ticks / Math.max(1.0, poiseSeconds * 20)));
    }

    /** The field's upkeep this tick: {@code drain} less what poise takes off. */
    public static double upkeep(double drain, double poise, double discount) {
        return drain * (1 - Math.max(0, Math.min(0.9, discount)) * poise);
    }

    /** A blow struck from inside the field lands at this share (a known kind's at half again the cut). */
    public static double blunted(double amount, double blunt, boolean known) {
        double cut = Math.min(0.8, blunt * (known ? 1.5 : 1));
        return amount * (1 - cut);
    }

    /**
     * A point's push on a thing {@code d} blocks from it, as blocks a tick added along the line from the point to
     * the thing (negative: towards the point). Harder close in; a pull also swings things round ({@link #swirl}).
     */
    public static double radial(Point kind, double d, double radius, double grown) {
        if (d > radius) return 0;
        double near = 1 - d / radius;
        return switch (kind) {
            case PULL -> -(0.4 + 0.6 * grown) * (0.04 + 0.11 * near);
            case PUSH -> (0.6 + 0.4 * grown) * (0.06 + 0.22 * near);
            case ERASE -> d < HEART ? 0 : -(0.06 + 0.16 * near);
        };
    }

    /** The sideways share of a pull, which sets things circling instead of falling straight in. */
    public static double swirl(Point kind) {
        return kind == Point.PUSH ? 0 : 0.6;
    }

    /**
     * How much a shot of yours bends round a point (refraction): the share of its speed turned towards a pull (or an
     * erasure) or away from a push each tick, keeping its speed. Nothing past one and a half times the point's reach.
     */
    public static double bend(Point kind, double d, double radius) {
        double reach = radius * 1.5;
        if (d > reach || d < 0.3) return 0;
        double k = 0.05 + 0.2 * (1 - d / reach);
        return kind == Point.PUSH ? -k : k;
    }

    /** Whether a new point of {@code kind} set {@code d} blocks from one of {@code other} fuses with it into an erasure. */
    public static boolean fuses(Point kind, Point other, double d, boolean erase) {
        return erase && kind != Point.ERASE && other == kind.opposite() && d <= FUSE;
    }

    /** The kind a placed point takes: the panel's choice, or for "alternate" the other kind from the last one placed. */
    public static Point next(String choice, Point last) {
        if (Hush.ALTERNATE.equals(choice)) return last == Point.PULL ? Point.PUSH : Point.PULL;
        return Point.of(choice);
    }
}
