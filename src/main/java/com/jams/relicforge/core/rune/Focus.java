package com.jams.relicforge.core.rune;

import java.util.Set;

/**
 * The relic set into an array (rf85), as the compiler needs it: its tags (core.compose.RelicTags),
 * and what one cast of it costs, so a firing that borrows its hit costs in proportion.
 */
public record Focus(Set<String> tags, double castCost) {
    public Focus {
        tags = Set.copyOf(tags);
    }

    public boolean hasAny(java.util.List<String> wanted) {
        for (String w : wanted) if (tags.contains(w)) return true;
        return wanted.isEmpty();
    }
}
