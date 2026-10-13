package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A set: pieces of the same material (worn, held or in a trinket slot) count towards it, and at
 * two and four pieces it grants its bonuses, written as fixed stat lines, profile modifiers for
 * relics and rules. An elemental material's set is one per element: "{element}" in the bonuses
 * and "{Element}" in the name stand for it. File: {@code relicforge/artifact/set/<id>.json}.
 *
 * <p>rf321: a set can instead count its <b>different materials</b> ({@code "count": "materials"}): the Fixtures count
 * Backrooms levels, not pieces, so two locker keys are one level. Such a set may also give each material its own perk
 * ({@code "materials"}), on while any piece of that material is worn, besides its count bonuses.
 */
public record ArtifactSet(String id, String name, Map<Integer, Bonus> bonuses, boolean byMaterial, Map<String, Bonus> materials) {
    public ArtifactSet {
        bonuses = java.util.Collections.unmodifiableMap(new TreeMap<>(bonuses));
        materials = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(materials));
    }

    public ArtifactSet(String id, String name, Map<Integer, Bonus> bonuses) {
        this(id, name, bonuses, false, Map.of());
    }

    /** Whether it has anything written for it: count bonuses or material perks. */
    public boolean written() {
        return !bonuses.isEmpty() || !materials.isEmpty();
    }

    public record Bonus(List<StatLine> stats, List<ProfileModifier> modifiers, List<MotifRule> rules) {
        public Bonus {
            stats = List.copyOf(stats);
            modifiers = List.copyOf(modifiers);
            rules = List.copyOf(rules);
        }
    }

    /** The set's key for a piece: its id, or "id/element" for an elemental set. */
    public static String key(String set, String element) {
        return element.isEmpty() ? set : set + "/" + element;
    }

    public static String idOf(String key) {
        int i = key.indexOf('/');
        return i < 0 ? key : key.substring(0, i);
    }

    public static String elementOf(String key) {
        int i = key.indexOf('/');
        return i < 0 ? "" : key.substring(i + 1);
    }
}
