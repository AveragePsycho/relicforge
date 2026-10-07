package com.jams.relicforge.core.rune;

import java.util.Set;

/**
 * What an awl lets its carver do (rf85): from its material and rank (the artifact's), and the rune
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

    /** Affixes named "awl_&lt;family&gt;" open that family (core.artifact.DefaultArtifactPool). */
    public static final String FAMILY_AFFIX = "awl_";

    /** An awl artifact's: its material tier, its rarity as rank, and the families its affixes open. */
    public static Awl of(int tier, int rank, java.util.Collection<String> affixIds) {
        java.util.Set<String> fam = new java.util.TreeSet<>();
        for (String a : affixIds) if (a.startsWith(FAMILY_AFFIX)) fam.add(a.substring(FAMILY_AFFIX.length()));
        return new Awl(tier, rank, fam);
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
