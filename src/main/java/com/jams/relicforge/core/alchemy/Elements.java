package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.element.ElementBook;
import java.util.Map;

/**
 * What each element is like in the crucible (rf106): the hue at which its essence blooms, and how volatile it
 * is (volatile elements make the brew foam). Unknown elements are calm, mid-hue.
 */
public final class Elements {
    private Elements() {}

    private static final Map<String, Double> HUE = Map.ofEntries(
            Map.entry("fire", 0.04), Map.entry("blood", 0.0), Map.entry("lightning", 0.15), Map.entry("earth", 0.1),
            Map.entry("verdant", 0.3), Map.entry("corrosive", 0.24), Map.entry("water", 0.55), Map.entry("ice", 0.5),
            Map.entry("force", 0.62), Map.entry("spatial", 0.7), Map.entry("psychic", 0.8), Map.entry("void", 0.75),
            Map.entry("necrotic", 0.38));

    private static final Map<String, Double> VOLATILITY = Map.ofEntries(
            Map.entry("fire", 0.45), Map.entry("lightning", 0.55), Map.entry("corrosive", 0.35), Map.entry("void", 0.4),
            Map.entry("spatial", 0.3), Map.entry("force", 0.25), Map.entry("blood", 0.2), Map.entry("necrotic", 0.2),
            Map.entry("psychic", 0.15), Map.entry("earth", 0.05), Map.entry("ice", 0.1), Map.entry("water", 0.05),
            Map.entry("verdant", 0.05));

    public static double hue(String element) {
        return HUE.getOrDefault(ElementBook.base(element), 0.5);
    }

    public static double volatility(String element) {
        return VOLATILITY.getOrDefault(ElementBook.base(element), 0.0);
    }
}
