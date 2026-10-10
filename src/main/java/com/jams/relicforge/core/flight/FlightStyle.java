package com.jams.relicforge.core.flight;

import com.jams.relicforge.core.element.ElementBook;
import java.util.List;
import java.util.Set;

/**
 * How a flight relic flies (rf98), picked by its first element. Wings beat (each press of jump is a
 * wingbeat), hover holds you up in bent air (hold jump to climb, sneak to sink), and soaring is a
 * glide on swept wings that trades height for speed, with a beat now and then to climb.
 */
public enum FlightStyle {
    WINGS(Set.of("blood", "necrotic", "fire", "earth", "verdant"), 0.8),
    HOVER(Set.of("force", "spatial", "psychic", "lightning"), 0.5),
    SOAR(Set.of("water", "ice", "void", "corrosive"), 1.0);

    public static final List<FlightStyle> ALL = List.of(values());

    public final Set<String> elements;
    /** Share of the boon's top speed this style cruises at. */
    public final double speedShare;

    FlightStyle(Set<String> elements, double speedShare) {
        this.elements = elements;
        this.speedShare = speedShare;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean winged() {
        return this != HOVER;
    }

    public static FlightStyle of(String element) {
        for (FlightStyle s : values()) if (s.elements.contains(ElementBook.base(element))) return s;
        return WINGS;
    }

    /** The first element decides; no element flies on wings. */
    public static FlightStyle of(List<String> elements) {
        return elements.isEmpty() ? WINGS : of(elements.get(0));
    }
}
