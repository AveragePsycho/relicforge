package com.jams.relicforge.core.rune;

/**
 * What an array is carved into: a block face, a piece of armour (worn arrays), or a living body (flesh
 * arrays). The rune grammar is the same; which runes make sense, how many fit and what a firing costs are
 * not ({@link BodyRunes}).
 */
public enum Ground {
    FACE, ARMOUR, FLESH;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Carved into something that moves with a bearer. */
    public boolean body() {
        return this != FACE;
    }

    /** Most runes this awl cuts into one array here. */
    public int maxRunes(Awl awl) {
        return switch (this) {
            case FACE -> awl.maxRunes();
            case ARMOUR -> Math.min(awl.maxRunes(), BodyRunes.ARMOUR_RUNES[awl.rank()]);
            case FLESH -> Math.min(awl.maxRunes(), BodyRunes.FLESH_RUNES[awl.rank()]);
        };
    }
}
