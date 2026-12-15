package com.jams.relicforge.core.struggle;

/**
 * The struggle's numbers (see {@link Struggle}). Presses are what a player mashes, about 6 to 10 a second; the server
 * counts at most one a tick, so a macro gains nothing past 20 a second.
 */
public final class StruggleRules {
    private StruggleRules() {}

    /** Ticks without a press before the ring starts to drain. */
    public static final int LULL_TICKS = 8;
    /** Share of the whole ring drained a tick once it drains (a full ring empties in about 3 s of doing nothing). */
    public static final double DRAIN_PER_TICK = 1 / 60.0;
    /** Presses counted a tick at most. */
    public static final int PRESSES_PER_TICK = 1;

    /** A Facsimile's grasp (grab, drown, thrash, throw), and the Bloomed's bite hold: about 1.5 s of mashing. */
    public static final double GRASP = 12;
    /** A Blind's Lockjaw (E6 B): you can mash out of it alone, but only just inside its three seconds. */
    public static final double LOCKJAW = 24;
    /** The Fallen's hand in the Heart chamber. */
    public static final double HEART = 16;
    /** An Engulfer in the Archivist's rings. */
    public static final double ENGULFER = 18;
    /** Ring one's Phagocyte: its nucleus hits count toward the same ring. */
    public static final double PHAGOCYTE = 26;
    /** Swallowed by the Leviathan: the longest, and the hits from inside still count. */
    public static final double LEVIATHAN = 30;

    /** What one of the held player's own hits on the thing holding them is worth, in presses. */
    public static final double OWN_HIT = 3;
}
