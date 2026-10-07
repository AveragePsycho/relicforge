package com.jams.relicforge.core.rune;

import java.util.Set;

/**
 * The relic set into an array (rf85), as the compiler needs it: its tags (core.compose.RelicTags),
 * and what one cast of it costs, so a firing that borrows its hit costs in proportion.
 */
public record Focus(Set<String> tags, double castCost) {
    /** The tag of a flask set as the focus (rf114): only dose runes can use it. */
    public static final String BREW = "brew";

    public Focus {
        tags = Set.copyOf(tags);
    }

    public boolean brew() {
        return tags.contains(BREW);
    }

    public boolean hasAny(java.util.List<String> wanted) {
        for (String w : wanted) if (tags.contains(w)) return true;
        return wanted.isEmpty();
    }
}
