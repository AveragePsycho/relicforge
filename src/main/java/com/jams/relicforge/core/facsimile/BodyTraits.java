package com.jams.relicforge.core.facsimile;

import java.util.HashSet;
import java.util.Set;

/**
 * What a body's parts let it do besides fight: fly on wings, breathe and swim with gills and fins,
 * burst its blisters. Read from the tags its parts provide, so a datapack part that provides
 * "winged" or "aquatic" works the same way.
 *
 * <ul>
 *   <li><b>winged</b>: never takes fall damage, glides down instead of falling, and beats its wings
 *       to climb after prey it can't walk to (see {@link #WINGBEATS});</li>
 *   <li><b>aquatic</b> (gills or a fin): breathes water, isn't carried by currents, paths through
 *       water as if it were open ground and swims after you in three dimensions;</li>
 *   <li><b>finned</b>: swims fast ({@link #swimSpeed});</li>
 *   <li><b>blistered</b>: its blisters burst into a sickening cloud when it's hit, and all at once
 *       when it dies.</li>
 * </ul>
 */
public record BodyTraits(boolean winged, boolean aquatic, boolean finned, boolean blistered) {

    public static final BodyTraits NONE = new BodyTraits(false, false, false, false);

    /** Wingbeats in a row before it has to come down and rest. */
    public static final int WINGBEATS = 6;

    public static BodyTraits of(BodyPool pool, BodyGenome g) {
        Set<String> tags = new HashSet<>();
        for (BodyPart p : BodyStats.parts(pool, g)) tags.addAll(p.provides());
        return new BodyTraits(tags.contains("winged"), tags.contains("aquatic"), tags.contains("finned"), tags.contains("blistered"));
    }

    /** Its swimming speed, times a player's (Forge's swim speed attribute): gills alone are a strong swimmer, a fin is fast. */
    public double swimSpeed() {
        if (finned) return 2.6;
        return aquatic ? 1.7 : 1.0;
    }

    /**
     * How hard one wingbeat throws it up, blocks per tick, to climb {@code rise} blocks to its prey (more for
     * higher, within reason).
     */
    public static double wingbeatLift(double rise) {
        return Math.min(0.85, 0.5 + Math.max(0, rise) * 0.06);
    }

    /** Whether it should take to the air: prey well above it, or out of reach on foot. */
    public static boolean wantsToFly(double rise, double flat, boolean pathBlocked) {
        if (flat > 24) return false;
        return rise > 2.2 || (pathBlocked && flat > 2.5);
    }

    /** The fastest it falls with its wings open, blocks per tick (a player falls about 3.9 at most). */
    public static final double GLIDE_FALL = 0.14;
}
