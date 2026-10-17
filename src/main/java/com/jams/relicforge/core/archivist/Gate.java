package com.jams.relicforge.core.archivist;

import java.util.List;
import java.util.Set;

/**
 * The finale's gate (design section 3.1, F3 A): server-wide, so anyone's kills count. Every Department Head let go at
 * least once, the Ender Dragon killed, and a Hegemon unmade in the Annex; then a Hegemon Kernel sent upstairs at the
 * Ledger starts the prelude.
 */
public record Gate(Set<String> heads, boolean dragon, boolean annexHegemon) {
    /** The Backrooms levels with a Department Head (BossSheet levels), in the order they're built. */
    public static final List<String> HEADS = List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library");

    public boolean headsDone() {
        return heads.containsAll(HEADS);
    }

    public boolean met() {
        return headsDone() && dragon && annexHegemon;
    }

    /** The levels whose Head nobody has let go yet, in order. */
    public List<String> headsLeft() {
        return HEADS.stream().filter(h -> !heads.contains(h)).toList();
    }
}
