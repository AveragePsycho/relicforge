package com.jams.relicforge.core.research;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;

/**
 * Research (rf398): how notable a Finding was, from its score. The grade sets the research bag, the Renown its slip is
 * worth, the chance it earns a title and the rank that title starts at.
 */
public enum Grade {
    NOTE(10, 1, 0.0, 0xFFB9AE96, null),
    FINDING(30, 3, 0.2, 0xFF7FC97A, Rarity.UNCOMMON),
    DISCOVERY(80, 8, 0.5, 0xFF5FA8E8, Rarity.RARE),
    BREAKTHROUGH(200, 20, 1.0, 0xFFB57BEA, Rarity.FABLED),
    LEGEND(500, 50, 1.0, 0xFFF0B640, Rarity.MYTHIC);

    /** The score it starts at. */
    public final double at;
    /** Renown its Research Slip is worth at a board. */
    public final int renown;
    /** The chance a dangerous, exceptional or odd Finding of this grade earns a title (doubled on a line of inquiry). */
    public final double titleChance;
    /** Its seal's colour (ARGB). */
    public final int colour;
    /** The rank a title it earns starts at (none for a Note). */
    public final Rarity titleRank;

    Grade(double at, int renown, double titleChance, int colour, Rarity titleRank) {
        this.at = at;
        this.renown = renown;
        this.titleChance = titleChance;
        this.colour = colour;
        this.titleRank = titleRank;
    }

    /** The grade a score earns, or null below a Note. */
    public static Grade of(double score) {
        Grade g = null;
        for (Grade x : values()) if (score >= x.at) g = x;
        return g;
    }

    public boolean atLeast(Grade o) {
        return ordinal() >= o.ordinal();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String langKey() {
        return "research.relicforge.grade." + id();
    }

    public static Grade byId(String id) {
        for (Grade g : values()) if (g.id().equals(id)) return g;
        return null;
    }
}
