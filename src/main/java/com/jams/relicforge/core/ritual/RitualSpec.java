package com.jams.relicforge.core.ritual;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Ritualist rite's numbers (core.rite.RitualistRite), read from its parameters.
 *
 * @param radius        the circle's radius
 * @param vigilSeconds  how long its performer must keep vigil in the circle
 * @param vigil         the vigil motif: standing in the circle, its drawer's relic hits are harder
 * @param reach         how far the area rituals reach from the circle (Fabled up), and the great rite's land
 */
public record RitualSpec(double radius, double vigilSeconds, boolean vigil, double reach) {
    /** The vigil motif's bonus. */
    public static final double VIGIL_BONUS = 0.25;

    public static RitualSpec of(Rite rite) {
        return new RitualSpec(Math.max(2, rite.num("radius", 3)), Math.max(2, rite.num("vigil", 12)), rite.flag("vigil_motif"), Math.max(8, rite.num("reach", 32)));
    }
}
