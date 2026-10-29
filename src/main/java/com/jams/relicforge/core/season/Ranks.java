package com.jams.relicforge.core.season;

import java.util.List;
import java.util.Locale;

/** Rank names a season filter reads, as tiers: Common 0 .. Mythic 4, Transcendent 5 (core.rank.Transcendence.TIER). */
public final class Ranks {
    private Ranks() {}

    public static final List<String> NAMES = List.of("common", "uncommon", "rare", "fabled", "mythic", "transcendent");
    /** An item with no rank (materials). */
    public static final int NONE = -1;

    /** The tier of a rank name, or {@link #NONE} if it isn't one. */
    public static int tier(String name) {
        return NAMES.indexOf(name.toLowerCase(Locale.ROOT));
    }

    public static String name(int tier) {
        return tier >= 0 && tier < NAMES.size() ? NAMES.get(tier) : "none";
    }
}
