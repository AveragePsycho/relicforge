package com.jams.relicforge.core.emblem;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an emblem's relics share (Emblems Q1): Assault, Dominion, Bulwark, Passage, Insight, Host, or a data pack's own.
 * Pure.
 *
 * @param id        the file's name ({@code relicforge/purpose/<id>.json})
 * @param order     where it sorts (and wins ties)
 * @param tags      the entry tags and ids that count toward it (a relic's delivery, form, payloads and boon)
 * @param resonance the stats its emblems' resonance changes, each +1 (grows) or -1 (shrinks):
 *                  {@code {"damage": 1}} is damage x (1 + resonance), {@code {"cooldown": -1}} is cooldown x (1 - resonance)
 * @param colour    its sigil's colour, 0xRRGGBB
 */
public record Purpose(String id, int order, Set<String> tags, Map<String, Integer> resonance, int colour) {
    public Purpose {
        tags = Set.copyOf(tags);
        resonance = Map.copyOf(resonance);
    }

    /** The purposes shipped with the mod, in order. */
    public static final List<String> SHIPPED = List.of("assault", "dominion", "bulwark", "passage", "insight", "host");

    public String langKey() {
        return "purpose.relicforge." + id;
    }
}
