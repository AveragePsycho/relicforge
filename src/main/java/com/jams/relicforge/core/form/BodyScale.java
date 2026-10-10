package com.jams.relicforge.core.form;

import com.jams.relicforge.core.element.ElementBook;
import java.util.Set;

/**
 * Shrink and Grow (rf88): how big a creature becomes and what its size changes. A size comes from a
 * Shrunk or Grown status whose level is the power's tier (0 to 4); the body eases towards it over about
 * half a second. Everything a size changes is worked out here from the scale alone, so client and
 * server agree and the numbers are tested. Scale 1 is normal.
 */
public final class BodyScale {
    private BodyScale() {}

    /** Scale by tier (Common .. Mythic). */
    public static final double[] GROW = {1.35, 1.6, 2.0, 2.5, 3.0};
    public static final double[] SHRINK = {0.75, 0.6, 0.45, 0.35, 0.25};

    /** Elements whose resize relics grow the caster; the rest shrink. */
    public static final Set<String> GROWING = Set.of("earth", "force", "blood", "fire", "lightning", "necrotic", "verdant");

    public static boolean grows(java.util.List<String> elements) {
        return elements.isEmpty() || GROWING.contains(ElementBook.base(elements.get(0)));
    }

    public static double grown(int tier) {
        return GROW[clamp(tier)];
    }

    public static double shrunk(int tier) {
        return SHRINK[clamp(tier)];
    }

    /** The size wanted from a Grown and a Shrunk level (-1 for none); both at once cancel out to a degree. */
    public static double target(int grownLevel, int shrunkLevel) {
        double s = 1;
        if (grownLevel >= 0) s *= grown(grownLevel);
        if (shrunkLevel >= 0) s *= shrunk(shrunkLevel);
        return s;
    }

    /** One tick of easing towards {@code target}: an eighth of the way in log space, snapping when close. */
    public static double ease(double current, double target) {
        double a = Math.log(current), b = Math.log(target);
        double next = a + (b - a) * 0.18;
        if (Math.abs(b - next) < 0.01) return target;
        return Math.exp(next);
    }

    // --- what a size changes -------------------------------------------------------------------

    /** Movement speed multiplier: long legs stride further, tiny ones scurry but cover less. */
    public static double speed(double scale) {
        return Math.pow(scale, 0.35);
    }

    /**
     * How fast the walk cycle runs compared with a normal body covering the same ground: strides grow
     * with the body but ground speed only by {@link #speed}, so a giant's legs swing slowly and a tiny
     * body's patter (Jams). Steps per tick go as speed over stride length.
     */
    public static double cadence(double scale) {
        return speed(scale) / scale;
    }

    /** Melee damage multiplier: weight behind the blow. */
    public static double damage(double scale) {
        return Math.pow(scale, 0.8);
    }

    /** Extra reach in blocks (entity and block reach), from a body's arm length. */
    public static double reach(double scale) {
        return 2.2 * (scale - 1);
    }

    /** Extra step height: a giant walks up what a person climbs. */
    public static double step(double scale) {
        return scale > 1 ? 0.6 * (scale - 1) : 0;
    }

    /** Knockback resistance from mass, 0 to 1. */
    public static double knockbackResist(double scale) {
        return scale > 1 ? Math.min(1, 0.35 * (scale - 1)) : 0;
    }

    /** Fall damage multiplier: small bodies land light. */
    public static double fall(double scale) {
        return Math.min(1, scale);
    }

    /** A grown body of {@code scale} tramples what is less than half its height when it walks over it. */
    public static boolean tramples(double scale, double otherHeight, double ownHeight) {
        return scale >= 1.9 && otherHeight * 2 <= ownHeight;
    }

    /** Trample damage, as a share of the stomper's attack damage. */
    public static final double TRAMPLE_SHARE = 0.5;
    /** Ticks between trample hits on the same creature. */
    public static final int TRAMPLE_EVERY = 10;

    /** A giant's footfalls shake the ground from this scale up. */
    public static final double QUAKE_FROM = 1.9;

    private static int clamp(int tier) {
        return Math.max(0, Math.min(GROW.length - 1, tier));
    }
}
