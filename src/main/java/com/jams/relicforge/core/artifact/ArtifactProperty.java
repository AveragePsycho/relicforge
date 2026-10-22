package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;

import java.util.List;

/**
 * A signature effect (alloying, rf489): every material has one, carried by pieces made of it alone, and every named alloy
 * ({@link ArtifactAlloy}) has its own, carried by pieces of that alloy. A plain mix of materials carries none: it only
 * blends their leanings. Written in the affix language: stat lines (scaled with the piece's rank and quality like its
 * leanings, at mid-range), profile modifiers for the wearer's relics, and gear rules that fire as the piece.
 * In a material file it is {@code "property"}; in an alloy file the same shape.
 *
 * @param name its display word ("Conductive"); a lang key {@code artifact.relicforge.property.<id>} wins
 */
public record ArtifactProperty(String id, String name, List<StatLine> stats, List<ProfileModifier> modifiers, List<MotifRule> rules) {
    public ArtifactProperty {
        id = id == null ? "" : id;
        name = name == null ? "" : name;
        stats = List.copyOf(stats);
        modifiers = List.copyOf(modifiers);
        rules = List.copyOf(rules);
    }

    public static final ArtifactProperty NONE = new ArtifactProperty("", "", List.of(), List.of(), List.of());

    public boolean isEmpty() {
        return stats.isEmpty() && modifiers.isEmpty() && rules.isEmpty();
    }
}
