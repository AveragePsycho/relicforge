package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.element.ElementBook;

import java.util.List;
import java.util.Locale;

/**
 * The tiny creatures a swarm relic keeps, by its leading element (the Swarm cornerstone): what they look like, what they
 * like to eat best ({@link #favourite}, worth double) and their colours on the client.
 */
public enum SwarmSpecies {
    WASPS(Food.BLOOM, 0xF2C230, 0x2A2118, List.of("verdant", "corrosive", "earth")),
    SPARKS(Food.ORE, 0xBFE8FF, 0x4AA8FF, List.of("lightning", "metal", "force")),
    EMBERS(Food.ORE, 0xFFB347, 0xD9401A, List.of("fire")),
    CROWS(Food.FLESH, 0x1B1820, 0x5A2E6E, List.of("shadow", "void", "necrotic", "blood")),
    MOTHS(Food.GLOW, 0xEDE6D2, 0x9FD8FF, List.of("ice", "radiance", "psychic")),
    MOTES(Food.GLOW, 0xFFFFFF, 0xC9A0FF, List.of());

    /** What it likes best: each bite of it counts double. */
    public final Food favourite;
    /** Body and accent colours (wasp yellow and black, a crow's black and its sheen...). */
    public final int body, accent;
    /** Leading elements that keep it ({@link #MOTES} keeps the rest). */
    public final List<String> elements;

    SwarmSpecies(Food favourite, int body, int accent, List<String> elements) {
        this.favourite = favourite;
        this.body = body;
        this.accent = accent;
        this.elements = elements;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static SwarmSpecies forElement(String element) {
        String base = ElementBook.base(element == null ? "" : element);
        for (SwarmSpecies s : values()) if (s.elements.contains(base)) return s;
        return MOTES;
    }

    public static SwarmSpecies byId(String id) {
        for (SwarmSpecies s : values()) if (s.id().equals(id)) return s;
        return MOTES;
    }
}
