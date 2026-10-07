package com.jams.relicforge.core.facsimile;

import java.util.HashSet;
import java.util.Set;

/**
 * What a body's parts let it do besides fight: fly on wings, breathe and swim with gills and fins,
 * burst its blisters. Read from the tags its parts provide, so a datapack part that provides
 * "winged" or "aquatic" works the same way.
 *
 * <ul>
 *   <li><b>winged</b>: flies for good (a flying path, hovering), never takes fall damage, and keeps
 *       its face on what it's fighting;</li>
 *   <li><b>aquatic</b> (gills or a fin): breathes water, isn't carried by currents, paths through
 *       water as if it were open ground and swims after you in three dimensions;</li>
 *   <li><b>finned</b>: swims fast ({@link #swimSpeed});</li>
 *   <li><b>blistered</b>: its blisters burst into a sickening cloud when it's hit, and all at once
 *       when it dies;</li>
 *   <li><b>shielded</b> (rf121: a bone shield arm): blows from in front land at {@link #SHIELD_SHARE};</li>
 *   <li><b>fish</b> (a fish or eel body, the Sunken Facsimile): water-bound. Fast in the water, it
 *       flounders on land, slow, drying out, and flops its way back to the nearest water.</li>
 * </ul>
 */
public record BodyTraits(boolean winged, boolean aquatic, boolean finned, boolean blistered, boolean fish, boolean shielded) {

    public static final BodyTraits NONE = new BodyTraits(false, false, false, false, false, false);

    /** A shielded body takes this share of a blow from in front (within {@link #SHIELD_COS} of its facing). */
    public static final double SHIELD_SHARE = 0.5, SHIELD_COS = 0.34;

    /** Out of the water, a fish dries: this long before it starts to hurt, then a point of damage every {@link #DRY_EVERY} ticks. */
    public static final int DRY_GRACE = 300, DRY_EVERY = 30;

    public static BodyTraits of(BodyPool pool, BodyGenome g) {
        Set<String> tags = new HashSet<>();
        for (BodyPart p : BodyStats.parts(pool, g)) tags.addAll(p.provides());
        return new BodyTraits(tags.contains("winged"), tags.contains("aquatic"), tags.contains("finned"), tags.contains("blistered"),
                tags.contains("family:fish"), tags.contains("shielded"));
    }

    /** Its swimming speed, times a player's (Forge's swim speed attribute): gills alone are a strong swimmer, a fin is fast, a fish faster. */
    public double swimSpeed() {
        if (fish) return 3.2;
        if (finned) return 2.6;
        return aquatic ? 1.7 : 1.0;
    }

    /** How hard a fish drives itself through the water each tick (times its move input): about twice a strong human swimmer. */
    public double fishThrust() {
        return 0.016 * swimSpeed();
    }

    /** A fish out of water: how far one flop carries it, blocks per tick sideways and up (a big one heaves itself less far). */
    public static double[] flop(double scale) {
        double s = Math.max(0.5, scale);
        return new double[]{Math.min(0.28, 0.2 / Math.sqrt(s)), Math.min(0.42, 0.3 / Math.sqrt(s) + 0.05)};
    }
}
