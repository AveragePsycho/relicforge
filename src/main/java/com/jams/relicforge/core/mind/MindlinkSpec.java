package com.jams.relicforge.core.mind;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Mindlink rite's numbers (core.rite.MindlinkRite), read from its parameters.
 *
 * @param links         minds the web holds
 * @param range         how far a linked mind can be and still share anything
 * @param pain          share of a blow on one mind that the rest of the web takes instead (at full link strength)
 * @param sight         whether links can share sight (Fabled up)
 * @param oneMindTicks  how long one mind lasts (Mythic; 0 for none)
 * @param oneMindBonus  how much harder every mind in the web hits while it lasts
 * @param intrudeTicks  how long an intrusion (a hit-made link to an enemy) holds
 */
public record MindlinkSpec(int links, double range, double pain, boolean sight, int oneMindTicks, double oneMindBonus, int intrudeTicks) {

    public static MindlinkSpec of(Rite rite) {
        return new MindlinkSpec(Math.max(1, rite.integer("links", 2)), Math.max(8, rite.num("range", 32)), Math.max(0, Math.min(0.6, rite.num("pain", 0.3))),
                rite.flag("sight"), (int) Math.round(20 * Math.max(0, rite.num("one_mind", 0))), Math.max(0, rite.num("bonus", 0.2)),
                (int) Math.round(20 * Math.max(1, rite.num("intrude", 5))));
    }

    public boolean oneMind() {
        return oneMindTicks > 0;
    }
}
