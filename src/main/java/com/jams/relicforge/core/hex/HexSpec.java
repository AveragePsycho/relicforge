package com.jams.relicforge.core.hex;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Hexcraft rite's numbers (core.rite.HexcraftRite), read from its parameters.
 *
 * @param shelf        effigies kept at once
 * @param link         the relic's link strength, multiplying every effigy's own (strong_link, alone)
 * @param range        blocks an effigy reaches its creature from (-1: anywhere in the dimension)
 * @param chargeMult   multiplies every effigy's charges (how long it lasts before it wears through)
 * @param lockChance   the relic's own hits' chance to take a lock (its hit trigger; 0 for a doll that's cast)
 * @param fabled       whether it soaks, binds and curses (Fabled and up), not only pins and burns
 * @param placeRadius  a place effigy's reach (Mythic; 0: none)
 */
public record HexSpec(int shelf, double link, int range, double chargeMult, double lockChance, boolean fabled, int placeRadius) {

    public static HexSpec of(Rite rite) {
        return new HexSpec(Math.max(1, rite.integer("shelf", 3)), Math.max(0.1, rite.num("link", 1)), rite.integer("range", 48),
                Math.max(0.25, rite.num("charges", 1)), rite.num("chance", 0), rite.flag("fabled"), rite.integer("place", 0));
    }

    public boolean mythic() {
        return placeRadius > 0;
    }

    /** Whether a creature {@code distance} blocks off (in the same dimension) is in reach. */
    public boolean reaches(double distance) {
        return range < 0 || distance <= range;
    }

    /** Whether this relic can do {@code act} at all. */
    public boolean can(HexAct act) {
        return !act.fabled() || fabled;
    }
}
