package com.jams.relicforge.core.alchemy;

import java.util.Locale;

/**
 * The liquid a brew is steeped in (rf106). Water is clean; honey keeps a brew working longer and a little
 * weaker; spirit (a bottle o' enchanting) makes it stronger, more toxic and more likely to foam.
 *
 * @param potency    strength against water's 1
 * @param duration   how long its effects last against water's 1
 * @param toxicity   toxicity against water's 1
 * @param volatility added to the brew's volatility (the crucible foams more)
 */
public enum Base {
    WATER(1.0, 1.0, 1.0, 0.0),
    HONEY(0.95, 1.5, 0.9, 0.0),
    SPIRIT(1.12, 0.9, 1.3, 0.25);

    public final double potency, duration, toxicity, volatility;

    Base(double potency, double duration, double toxicity, double volatility) {
        this.potency = potency;
        this.duration = duration;
        this.toxicity = toxicity;
        this.volatility = volatility;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The base with this id, or null. */
    public static Base byId(String id) {
        for (Base b : values()) if (b.id().equals(id)) return b;
        return null;
    }
}
