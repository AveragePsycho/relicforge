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

    public static int lines(int n) {
        return n < 1 || n > ENTRIES ? 0 : LINES[n - 1];
    }
}
