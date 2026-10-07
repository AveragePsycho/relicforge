package com.jams.relicforge.core.rune;

import java.util.Set;

/**
 * What an awl lets its carver do (rf84): from its material and rank (the artifact's), and the rune
 * families its affixes open. Ranks run 0 (common) to 4 (mythic).
 *
 * @param tier     material tier, 0 wood ... 4 netherite: the rune tier it can cut
 * @param rank     0 common ... 4 mythic
 * @param families rune families it can cut besides the plain ones
 */
public record Awl(int tier, int rank, Set<String> families) {
    public static final int[] RUNES = {6, 9, 12, 16, 24}, LIVE = {4, 6, 8, 10, 12};
    /** Signal links an array may make; how far a signal carries. */
    public static final int LINKS = 4;
    public static final double SIGNAL_RANGE = 8;

    public Awl {
        tier = Math.max(0, Math.min(4, tier));
        rank = Math.max(0, Math.min(4, rank));
        families = Set.copyOf(families);
    }

    public int maxRunes() {
        return RUNES[rank];
    }

    /** Arrays a player can keep live at once. */
    public int maxLive() {
        return LIVE[rank];
    }

    /** Whether the stack language (a later step) is open to it: a mythic awl. */
    public boolean stackLanguage() {
        return rank >= 4;
    }

    public boolean cuts(RuneDef r) {
        return r.tier() <= tier && (r.family().isEmpty() || families.contains(r.family()));
    }
}
