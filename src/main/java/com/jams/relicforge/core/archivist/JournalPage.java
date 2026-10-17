package com.jams.relicforge.core.archivist;

import java.util.List;

/**
 * The Archivist's part of the Ledger as one player sees it (rf418): how far the journal has got (for the glitches), the
 * entries surfaced on the board that they haven't read yet (oldest first), the ones they have (a bit each), and
 * whether the board wants a Kernel sent upstairs (and whether they carry one). Once the wall has cracked (rf421), the
 * cracks too: the board's one new contract, "outside." After the Godbox (rf423), {@code cured}: the Ledger speaks in the
 * cured Archivist's own voice.
 */
public record JournalPage(int corruption, List<Integer> waiting, int readMask, boolean kernelWanted, boolean hasKernel,
                          List<Crack> cracks, boolean cured) {
    public static final JournalPage EMPTY = new JournalPage(0, List.of(), 0, false, false);

    /** A crack in the wall, by the spot on the apron in front of it. */
    public record Crack(int x, int z) {}

    public JournalPage {
        waiting = List.copyOf(waiting);
        cracks = cracks == null ? List.of() : List.copyOf(cracks);
    }

    public JournalPage(int corruption, List<Integer> waiting, int readMask, boolean kernelWanted, boolean hasKernel) {
        this(corruption, waiting, readMask, kernelWanted, hasKernel, List.of(), false);
    }

    public JournalPage(int corruption, List<Integer> waiting, int readMask, boolean kernelWanted, boolean hasKernel, List<Crack> cracks) {
        this(corruption, waiting, readMask, kernelWanted, hasKernel, cracks, false);
    }

    /** The nearest crack to {@code (x, z)}, or null with none open. */
    public Crack nearest(double x, double z) {
        Crack best = null;
        double bd = Double.MAX_VALUE;
        for (Crack c : cracks) {
            double d = (c.x() - x) * (c.x() - x) + (c.z() - z) * (c.z() - z);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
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

    /** The board's extra rows: "outside." first, then the Kernel wanted, then each waiting entry. */
    public int rows() {
        return (cracks.isEmpty() ? 0 : 1) + (kernelWanted ? 1 : 0) + waiting.size();
    }
}
