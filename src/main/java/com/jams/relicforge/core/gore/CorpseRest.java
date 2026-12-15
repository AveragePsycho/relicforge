package com.jams.relicforge.core.gore;

/**
 * Where a falling body comes to rest (gore, Jams playtest 2026-12-10: corpses should meet the world, slumping against
 * a wall rather than lying through it). The body is a stiff line from its feet, {@code len} long, toppling toward the
 * way it was pushed; {@code ground} is how high the world stands at each step along that way (blocks above the feet,
 * {@code step} apart, starting one step out; very low for a drop). It tips over until some point of it would sink into
 * what stands there: that's where it stops. Pure, so it can be tested.
 */
public final class CorpseRest {
    private CorpseRest() {}

    /** What the body does: lie at {@code angle} (radians from upright, PI/2 flat), or sit slumped against a wall. */
    public record Rest(double angle, boolean sit, double contact) {}

    /** A wall this near (blocks out) and at least this share of the body high makes a seated slump, if the body is a biped. */
    public static final double SIT_NEAR = 0.9, SIT_HIGH = 0.45;

    /** Past flat it may go on over, down a slope or off an edge, at most this far (degrees from upright). */
    public static final int MAX_OVER = 120;
    /** Leaning less far over than this (degrees), a limp body isn't at rest: it slides off whatever holds it. */
    public static final double STABLE = 70;

    public static Rest of(double[] ground, double step, double len, double halfThick, boolean biped) {
        double rest = Math.toRadians(MAX_OVER), contact = Double.MAX_VALUE;
        outer:
        for (int deg = 3; deg <= MAX_OVER; deg += 3) {
            double a = Math.toRadians(deg);
            for (double s = len * 0.5; s <= len + 1e-6; s += len * 0.05) {
                // (From the hips up: the legs fold under over a kerb or a step rather than holding the body up.)
                // The body's underside at s along it (the renderer lifts it by its half thickness as it tips).
                double x = s * Math.sin(a) + halfThick * Math.cos(a), y = s * Math.cos(a);
                int i = (int) Math.floor(x / step) - 1;
                if (i < 0 || i >= ground.length) continue;
                if (y < ground[i]) {
                    rest = Math.toRadians(deg - 3);
                    contact = (i + 1) * step;
                    break outer;
                }
            }
        }
        boolean sit = false;
        if (biped && contact <= SIT_NEAR && rest < Math.toRadians(50)) {
            int i = Math.max(0, Math.min(ground.length - 1, (int) Math.floor(contact / step) - 1));
            double high = 0;
            for (int k = 0; k <= i; k++) high = Math.max(high, ground[k]);
            sit = high >= len * SIT_HIGH;
        }
        return new Rest(rest, sit, contact);
    }

    /** The way chosen (an index into the ways offered) and how the body rests that way. */
    public record Pick(int way, Rest rest) {}

    /**
     * Which way a body goes down (Jams playtest 2026-12-15: bodies propped at odd angles on trees and edges). The ways
     * are offered in order of preference (the way it was pushed first), each as the ground along it. Pushed into a
     * wall, a biped slumps against it; otherwise it falls the first way it can lie down at rest, and only if none can
     * does it lean on what's nearest to flat.
     */
    public static Pick choose(java.util.function.IntFunction<double[]> way, int ways, double step, double len, double halfThick, boolean biped) {
        Rest first = of(way.apply(0), step, len, halfThick, biped);
        if (first.sit() || first.angle() >= Math.toRadians(STABLE)) return new Pick(0, first);
        int best = 0;
        Rest bestRest = first;
        for (int i = 1; i < ways; i++) {
            Rest r = of(way.apply(i), step, len, halfThick, false);
            if (r.angle() >= Math.toRadians(STABLE)) return new Pick(i, r);
            if (r.angle() > bestRest.angle()) {
                best = i;
                bestRest = r;
            }
        }
        // Hemmed in all round: a biped sits down where it stands rather than leaning stiff on something.
        if (biped) return new Pick(0, new Rest(first.angle(), true, first.contact()));
        return new Pick(best, bestRest);
    }

    /** A biped's hips and neck, as shares of its height (a vanilla humanoid: legs 12 px, body 12, head 8). */
    public static final double HIPS = 0.375, NECK = 0.75;

    /**
     * Draping (Jams 2026-12-15): a lying biped as three pieces, legs from the feet, the body from the hips and the
     * head from the neck, each tipped on from the one before until it meets the ground under it. The legs lie on the
     * top of a ledge while the body bends down over it, a head on a step lifts, one over an edge hangs. Returns the
     * angles from upright of legs, body and head (radians). Pure; read once at death.
     */
    public static double[] drape(double[] ground, double step, double len, double halfThick) {
        double over = Math.toRadians(MAX_OVER);
        double legs = tip(ground, step, 0, 0, len * HIPS, Math.toRadians(3), 0, over, halfThick * 0.6);
        double hx = len * HIPS * Math.sin(legs), hy = len * HIPS * Math.cos(legs);
        double body = tip(ground, step, hx, hy, len * (NECK - HIPS), legs, Math.max(0, legs - Math.toRadians(45)),
                Math.min(Math.toRadians(150), legs + Math.toRadians(75)), halfThick);
        double nx = hx + len * (NECK - HIPS) * Math.sin(body), ny = hy + len * (NECK - HIPS) * Math.cos(body);
        double head = tip(ground, step, nx, ny, len * (1 - NECK), body, Math.max(0, body - Math.toRadians(50)),
                Math.min(Math.toRadians(160), body + Math.toRadians(60)), halfThick * 0.6);
        return new double[]{legs, body, head};
    }

    /**
     * One stiff piece from (x0, y0), {@code len} long: from {@code from} it tips on (3 degrees at a time) while it's
     * clear, to {@code max}; if it already sinks in at {@code from}, it lifts back until it's clear, to {@code min}.
     */
    static double tip(double[] ground, double step, double x0, double y0, double len, double from, double min, double max, double halfThick) {
        double d = Math.toRadians(3);
        if (sinks(ground, step, x0, y0, len, from, halfThick)) {
            double a = from;
            while (a - d >= min && sinks(ground, step, x0, y0, len, a, halfThick)) a -= d;
            return a;
        }
        double a = from;
        while (a + d <= max && !sinks(ground, step, x0, y0, len, a + d, halfThick)) a += d;
        return a;
    }

    private static boolean sinks(double[] ground, double step, double x0, double y0, double len, double a, double halfThick) {
        for (double s = len * 0.15; s <= len + 1e-6; s += len * 0.1) {
            double x = x0 + s * Math.sin(a) + halfThick * Math.cos(a), y = y0 + s * Math.cos(a);
            int i = (int) Math.floor(x / step) - 1;
            if (i < 0 || i >= ground.length) continue;
            if (y < ground[i]) return true;
        }
        return false;
    }
}
