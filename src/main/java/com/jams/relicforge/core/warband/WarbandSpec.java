package com.jams.relicforge.core.warband;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Warband rite's numbers (core.rite.WarbandRite), read from its parameters.
 *
 * @param squad      soldiers it can lead
 * @param banners    whether its hold point is a planted banner and formations can be chosen (Fabled up)
 * @param holdsAway  whether the company holds its banner while its commander is away (Mythic: the banner's ground
 *                   stays loaded)
 * @param xpMult     how fast its soldiers learn (drillmaster doubles it)
 * @param standard   the battle standard motif: its bearer and soldiers near the banner hit harder
 */
public record WarbandSpec(int squad, boolean banners, boolean holdsAway, double xpMult, boolean standard) {
    /** The battle standard reaches this far from the banner, and blows there are this much harder. */
    public static final double STANDARD_RADIUS = 12, STANDARD_BONUS = 0.2;

    public static WarbandSpec of(Rite rite) {
        return new WarbandSpec(Math.max(1, rite.integer("squad", 4)), rite.flag("banners"), rite.flag("holds_away"), Math.max(1, rite.num("xp", 1)),
                rite.flag("standard"));
    }
}
