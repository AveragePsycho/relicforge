package com.jams.relicforge.core.conjure;

/**
 * Orbiting constructs (rf89): real objects circling the caster instead of a pulse that hits
 * everything nearby. The relic rolls a form (blades, spears, boulders or crystal shards); each
 * construct only hits what it actually passes through, and sneak-cast while the orbit is up hurls
 * one at what you aim at, which grows back a little later.
 *
 * <p>Positions come from game time alone, so the server (which hits) and the client (which draws)
 * agree without sending a phase: construct {@code i} of {@code n} sits at
 * {@code angle = speed * time + i * 2pi / n}. Ticks throughout; distances in blocks.
 *
 * @param form      the form id ("" reads as blades: relics from before rf89)
 * @param count     constructs in the ring
 * @param speed     radians per tick
 * @param hitRadius how close a creature's box has to come to a construct to be hit
 * @param knockback how hard a hit shoves, outward and along the orbit
 * @param height    how far above the feet the ring runs
 */
public record OrbitSpec(String form, int count, double speed, double hitRadius, double knockback, double height) {

    public static final String BLADES = "blades", SPEARS = "spears", BOULDERS = "boulders", SHARDS = "shards";
    /** The forms in the order the client's packets number them. */
    public static final java.util.List<String> FORMS = java.util.List.of(BLADES, SPEARS, BOULDERS, SHARDS);

    /** The pulse the orbit's damage was balanced on: half a second (DeliveryRules.pulseInterval). */
    public static final int PULSE_TICKS = 10;
    /** Hurling one: how far it can fly, how fast, and how much of a second of orbit damage it carries. */
    public static final double LOOSE_RANGE = 24, LOOSE_SPEED = 1.6, LOOSE_SHARE = 1.5;
    /** A hurled construct grows back into the ring this long after it lands. */
    public static final int REGROW_TICKS = 60;
    /** Constructs take this long to tear up out of the ground and join the ring when it switches on. */
    public static final int ASSEMBLE_TICKS = 8;
    /** The cast binding for hurling one (core.cast.CastBindings): above the relic's sneak-cast secondary. */
    public static final String LOOSE_ACTION = "orbit_loose";
    public static final int LOOSE_PRIORITY = 2;

    /** The spec for a form at a rarity (ordinal: 0 common .. 4 mythic). */
    public static OrbitSpec of(String form, int rarity) {
        boolean rare = rarity >= 2;
        return switch (form) {
            // Spears chase each other point first round the ring: fewer, harder thrusts.
            case SPEARS -> new OrbitSpec(SPEARS, 3, 0.18, 0.8, 0.45, 1.0);
            // Two or three heavy stones, slow; they shove hard and swat arrows out of the air.
            case BOULDERS -> new OrbitSpec(BOULDERS, rare ? 3 : 2, 0.11, 1.0, 0.9, 0.9);
            // A swarm of small crystals: quick, light and many.
            case SHARDS -> new OrbitSpec(SHARDS, rare ? 6 : 5, 0.3, 0.55, 0.1, 1.15);
            // A fast ring of flat blades, edges out: many light cuts.
            default -> new OrbitSpec(form.isEmpty() ? BLADES : form, rare ? 4 : 3, 0.25, 0.7, 0.25, 1.05);
        };
    }

    public static int index(String form) {
        int i = FORMS.indexOf(form.isEmpty() ? BLADES : form);
        return Math.max(0, i);
    }

    /** Where construct {@code i} is around the ring at {@code time} (radians). */
    public double angle(int i, double time) {
        return speed * time + i * Math.PI * 2 / count;
    }

    /** A small bob so the ring doesn't look stamped out: blocks above the ring's height. */
    public double bob(int i, double time) {
        return Math.sin(time * 0.09 + i * 1.7) * (form.equals(BOULDERS) ? 0.12 : 0.08);
    }

    /** Times a construct passes any one point on the ring per second. */
    public double passesPerSecond() {
        return count * speed * 20 / (Math.PI * 2);
    }

    /**
     * How much of a second's worth of relic one hit delivers. Before rf89 a creature in reach took a
     * full second's worth every second; now a creature on the ring takes the same, spread over the
     * constructs that pass it, so fast swarms cut lightly and slow boulders land heavy.
     */
    public double hitShare() {
        return 1.0 / passesPerSecond();
    }

    /** The construct of the ring nearest a heading (radians, same sense as {@link #angle}), among {@code present}. */
    public int nearest(double heading, double time, boolean[] present) {
        int best = -1;
        double bestGap = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            if (!present[i]) continue;
            double gap = Math.abs(Math.IEEEremainder(angle(i, time) - heading, Math.PI * 2));
            if (gap < bestGap) {
                bestGap = gap;
                best = i;
            }
        }
        return best;
    }

    /** Ticks a hurled construct takes to fly {@code distance} blocks. */
    public static int flightTicks(double distance) {
        return Math.max(2, (int) Math.ceil(distance / LOOSE_SPEED));
    }
}
