package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.element.ElementBook;
import java.util.Collection;
import java.util.Map;

/**
 * How hard an element is to hold at temperature in the Bellows Furnace: volatile elements narrow
 * the band and flare up on their own. A work is as volatile as its most volatile element.
 */
public final class Volatility {
    private Volatility() {}

    private static final Map<String, Double> OF = Map.ofEntries(
            Map.entry("lightning", 0.8), Map.entry("void", 0.7), Map.entry("spatial", 0.6), Map.entry("fire", 0.55),
            Map.entry("corrosive", 0.5), Map.entry("force", 0.4), Map.entry("psychic", 0.4), Map.entry("necrotic", 0.35), Map.entry("verdant", 0.25),
            Map.entry("blood", 0.3), Map.entry("ice", 0.2), Map.entry("water", 0.1), Map.entry("earth", 0.1));

    /** 0 (steady) to 1 (wild); elements this doesn't know sit at 0.3. */
    public static double of(String element) {
        return OF.getOrDefault(ElementBook.base(element), 0.3);
    }

    public static double of(Collection<String> elements) {
        double v = 0;
        for (String e : elements) v = Math.max(v, of(e));
        return v;
    }
}
