package com.jams.relicforge.core.rune;

/**
 * The four parts an array reads as (rf85), in the order they must be drawn: when it fires, at whom,
 * what it does, and how.
 */
public enum Clause {
    WHEN, WHO, WHAT, HOW;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Clause byId(String id) {
        for (Clause c : values()) if (c.id().equals(id)) return c;
        return null;
    }
}
