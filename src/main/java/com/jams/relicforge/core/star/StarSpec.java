package com.jams.relicforge.core.star;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Starchart rite's numbers (core.rite.StarchartRite), read from its parameters.
 *
 * @param maxStars          stars a constellation can link
 * @param maxConstellations constellations the chart holds
 * @param naming            whether big constellations take names (Fabled up), which work half again as hard
 * @param starfall          whether a star can be brought down (Mythic)
 * @param dayShare          how strongly a call works by day, or with its constellation below the horizon
 * @param clearSkies        the clear_skies modifier: rain doesn't hide the stars, and day takes less
 * @param alignment         the alignment motif: another constellation up at the call answers too
 */
public record StarSpec(int maxStars, int maxConstellations, boolean naming, boolean starfall, double dayShare, boolean clearSkies, boolean alignment) {
    /** A named constellation's strength; the share an aligned constellation answers with. */
    public static final double NAMED = 1.5, ALIGNED = 0.5;
    /** How near the look a star must be to be charted. */
    public static final double AIM_DEGREES = 3.5;

    public static StarSpec of(Rite rite) {
        return new StarSpec(Math.max(2, rite.integer("stars", 4)), Math.max(1, rite.integer("constellations", 2)), rite.flag("naming"),
                rite.flag("starfall"), Math.max(0.1, Math.min(1, rite.num("day", 0.5))), rite.flag("clear_skies"), rite.flag("alignment"));
    }

    /** How strongly a constellation answers: full by night with most of it up, {@link #dayShare} otherwise. */
    public double strength(Chart.Constellation c, boolean night, float timeOfDay) {
        double s = night && c.upShare(timeOfDay) >= 0.5 ? 1 : dayShare;
        return c.named() ? s * NAMED : s;
    }
}
