package com.jams.relicforge.core.archivist;

import java.util.List;

/**
 * The Archivist's part of the Ledger as one player sees it (rf418): how far the journal has got (for the glitches), the
 * entries surfaced on the board that they haven't read yet (oldest first), the ones they have (a bit each), and
 * whether the board wants a Kernel sent upstairs (and whether they carry one).
 */
public record JournalPage(int corruption, List<Integer> waiting, int readMask, boolean kernelWanted, boolean hasKernel) {
    public static final JournalPage EMPTY = new JournalPage(0, List.of(), 0, false, false);

    public JournalPage {
        waiting = List.copyOf(waiting);
    }

    public boolean read(int entry) {
        return entry >= 1 && entry <= Journal.ENTRIES && (readMask & (1 << (entry - 1))) != 0;
    }

    /** The entries read, in order. */
    public List<Integer> scraps() {
        java.util.List<Integer> l = new java.util.ArrayList<>();
        for (int n = 1; n <= Journal.ENTRIES; n++) if (read(n)) l.add(n);
        return l;
    }

    /** Whether the Journal tab shows (anything read, or anything waiting). */
    public boolean any() {
        return readMask != 0 || !waiting.isEmpty();
    }

    /** The board's extra rows: the Kernel wanted first, then each waiting entry. */
    public int rows() {
        return (kernelWanted ? 1 : 0) + waiting.size();
    }
}
