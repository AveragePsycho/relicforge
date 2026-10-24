package com.jams.relicforge.core.cultivate;

import com.jams.relicforge.core.rite.Rite;

/**
 * A Cultivation rite's numbers (core.rite.CultivationRite), read from its parameters.
 *
 * @param cap    the highest realm it reaches (Rare 3, Fabled 6, Mythic 9)
 * @param qi     multiplies the qi gathered (alone)
 * @param boost  multiplies what each realm gives the body (alone)
 * @param steady steady_heart: tribulation strikes land softer
 * @param tier   0 Rare, 1 Fabled, 2 Mythic
 */
public record CultivateSpec(int cap, double qi, double boost, boolean steady, int tier) {

    /** A tribulation strike, as a share of the cultivator's greatest health; steady_heart takes it down to this much of it. */
    public static final double STRIKE_SHARE = 0.18, STEADY = 0.7;
    /** The strikes of the ascension's tribulation, and each one's share of greatest health. */
    public static final int ASCENSION_STRIKES = 15;
    public static final double ASCENSION_SHARE = 0.12;
    /** The top realm, after which a Mythic relic ascends. */
    public static final int TOP = 9;

    public static CultivateSpec of(Rite rite) {
        return new CultivateSpec(Math.max(1, Math.min(TOP, rite.integer("cap", 3))), Math.max(0.1, rite.num("qi", 1)),
                Math.max(0.1, rite.num("boost", 1)), rite.flag("steady"), Math.max(0, Math.min(2, rite.integer("tier", 0))));
    }

    public boolean mythic() {
        return tier >= 2;
    }

    /** A strike of a tribulation into realm {@code realm} (or the ascension's), as a share of greatest health. */
    public double strikeShare(boolean ascension) {
        return (ascension ? ASCENSION_SHARE : STRIKE_SHARE) * (steady ? STEADY : 1);
    }
}
