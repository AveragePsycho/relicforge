package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Objects;

/**
 * One sigil stone (rf269), by id: what it does comes from the pool ({@link SigilProfile}), so a datapack that
 * retunes a sigil retunes every stone, loose or set. The same record sits on a loose stone and, once embedded, in
 * its artifact's genome ({@link ArtifactGenome#sigils}).
 *
 * @param rarity  the stone's own rank: its numbers scale with it, whatever it's set into
 * @param element what "{element}" means for it, or ""
 * @param rolls   where in each stat line's range it landed (0..1)
 * @param twists  the twists it rolled, in order
 */
public record SigilGenome(long seed, String id, Rarity rarity, String element, List<Double> rolls, List<Twist> twists) {
    public SigilGenome {
        Objects.requireNonNull(id);
        Objects.requireNonNull(rarity);
        element = Objects.requireNonNullElse(element, "");
        rolls = List.copyOf(rolls);
        twists = List.copyOf(twists);
    }

    /** A rolled twist: which, and where its stat lines landed. */
    public record Twist(String id, List<Double> rolls) {
        public Twist {
            rolls = List.copyOf(rolls);
        }
    }
}
