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

    public static Rest of(double[] ground, double step, double len, double halfThick, boolean biped) {
        double rest = Math.PI / 2, contact = Double.MAX_VALUE;
        outer:
        for (int deg = 3; deg <= 90; deg += 3) {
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
}
