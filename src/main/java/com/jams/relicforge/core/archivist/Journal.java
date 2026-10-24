package com.jams.relicforge.core.archivist;

/**
 * The Archivist's journal (design 2.4, 3.2): {@link #ENTRIES} entries that surface on the Ledger board one at a time
 * through the prelude, each a little less like a mind. Their words are lang lines
 * ({@code archivist.relicforge.journal.<n>.title} and {@code .line.<i>}); this class decides when each surfaces and how
 * far gone it reads.
 */
public final class Journal {
    private Journal() {}

    /** How many entries there are. */
    public static final int ENTRIES = 12;
    /** Lines in each entry, by entry (1-based index into this array minus one). */
    public static final int[] LINES = {5, 5, 5, 6, 5, 6, 6, 6, 6, 7, 6, 3};
    /** Ticks between entries: one every day and a half. */
    public static final long EVERY = 36000;
    /** If nobody reads the last entry, the finale starts this long after it surfaces anyway (3 in-game days). */
    public static final long LAST_GRACE = 72000;

    /** How many entries have surfaced {@code since} ticks after the prelude began (the first at once). */
    public static int surfaced(long since) {
        if (since < 0) return 0;
        return (int) Math.min(ENTRIES, 1 + since / EVERY);
    }

    /** When entry {@code n} (1-based) surfaces, in ticks after the prelude began. */
    public static long surfacesAt(int n) {
        return (long) (n - 1) * EVERY;
    }

    /**
     * Transcendent's lore: the cured Archivist's memories of the one thing that ever climbed out of the dish, entries
     * {@link #CLIMB_FIRST} to {@link #LAST}, found as keepsake pages in the Fallen Ladders. Each hides one of the rite's rules.
     * They are never on the board and never count as read.
     */
    public static final int CLIMB_FIRST = ENTRIES + 1, LAST = ENTRIES + 5;
    private static final int[] CLIMB_LINES = {4, 4, 4, 4, 4};

    public static int lines(int n) {
        if (n >= CLIMB_FIRST && n <= LAST) return CLIMB_LINES[n - CLIMB_FIRST];
        return n < 1 || n > ENTRIES ? 0 : LINES[n - 1];
    }
}
