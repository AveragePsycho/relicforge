package com.jams.relicforge.core.prism;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Prism rite's numbers, read from its {@link Rite} (core.rite.PrismRite composes them).
 *
 * @param capacity   sunlight the relic holds
 * @param gain       sunlight soaked up each second under an open daytime sky (half in rain, a quarter by bright lamps at night)
 * @param cost       sunlight a beam spends
 * @param beamShare  a beam's share of the relic's damage, to everything along it
 * @param prisms     prisms that can stand at once (0 below Fabled)
 * @param noon       noon can be called down (Mythic)
 * @param wide       the wide_lens modifier: wider beams, a fourth split arm, cheaper beams
 */
public record PrismSpec(int capacity, double gain, int cost, double beamShare, int prisms, boolean noon, boolean wide) {
    /** A beam runs this far from the hand, and this far again from each prism, at most {@link #HOPS} prisms. */
    public static final double RANGE = 32;
    public static final int HOPS = 6;
    /** A beam passing this near a prism's middle goes into it. */
    public static final double CATCH = 0.7;
    /** A beam hits what comes this near its line; a wide lens's this near. */
    public static final double REACH = 0.45, WIDE_REACH = 0.9;
    /** Prisms are set this far away at most (or on an ally that near). */
    public static final double PLACE_REACH = 12;
    /** A split sends the beam this many ways (a wide lens one more), this far apart (degrees), each this share of it. */
    public static final int SPLIT = 3;
    public static final double SPLIT_ANGLE = 22, SPLIT_SHARE = 0.55;
    /** A focus narrows the beam and makes it this much stronger. */
    public static final double FOCUS = 1.6;
    /** Noon: it needs this share of the relic's light, lasts this long, reaches this far. */
    public static final double NOON_NEEDS = 0.8;
    public static final int NOON_SECONDS = 30;
    public static final double NOON_RADIUS = 20;
    /** Looking this steeply up, a Mythic prism's sneak-cast calls noon instead of setting a prism. */
    public static final float NOON_PITCH = -60;
    /** Glared creatures take this much more from beams. */
    public static final double GLARED = 1.3;

    public static PrismSpec of(Rite rite) {
        return new PrismSpec(rite.integer("capacity", 100), rite.num("gain", 2), rite.integer("cost", 10), rite.num("beam_share", 0.8),
                rite.integer("prisms", 0), rite.flag("noon"), rite.flag("wide"));
    }

    public int splitArms() {
        return SPLIT + (wide ? 1 : 0);
    }

    public double reach() {
        return wide ? WIDE_REACH : REACH;
    }
}
