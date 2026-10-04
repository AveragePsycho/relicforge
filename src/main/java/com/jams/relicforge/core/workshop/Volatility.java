package com.jams.relicforge.core.workshop;

import java.util.Collection;
import java.util.Map;

/**
 * How hard an element is to hold at temperature in the Bellows Furnace: volatile elements narrow
 * the band and flare up on their own. A work is as volatile as its most volatile element.
 */
public final class Volatility {
    private Volatility() {}

    private static final Map<String, Double> OF = Map.of(
            "lightning", 0.8, "void", 0.7, "fire", 0.55, "corrosive", 0.5, "force", 0.4,
            "psychic", 0.4, "blood", 0.3, "ice", 0.2, "water", 0.1, "earth", 0.1);

    /** 0 (steady) to 1 (wild); elements this doesn't know sit at 0.3. */
    public static double of(String element) {
        return OF.getOrDefault(element, 0.3);
    }

    public static double of(Collection<String> elements) {
        double v = 0;
        for (String e : elements) v = Math.max(v, of(e));
        return v;
    }
}
