package com.jams.relicforge.core.secret;

/**
 * The game rule relicforgeSecrets (S11 A): how hard a world's secret is. Clues per Fact; two are always enough. Pure.
 */
public enum Tuning {
    /** Seals pre-opened, for packs that want none of it. */
    OFF(3, true, true),
    /** Four clues per Fact, taut threads, Floor Plan outlines. */
    GENTLE(4, true, true),
    STANDARD(3, true, true),
    /** Two clues per Fact (both needed), no taut threads, no pin holes. */
    CRYPTIC(2, false, false);

    /** Clues each Fact gets; any {@link #NEEDED} of them give it away. */
    public final int clues;
    public final boolean tautThreads, pinHoles;

    public static final int NEEDED = 2;

    Tuning(int clues, boolean tautThreads, boolean pinHoles) {
        this.clues = clues;
        this.tautThreads = tautThreads;
        this.pinHoles = pinHoles;
    }

    /** The game rule's number (0 off, 1 gentle, 2 standard, 3 cryptic); anything else is standard. */
    public static Tuning of(int rule) {
        return rule >= 0 && rule < values().length ? values()[rule] : STANDARD;
    }
}
