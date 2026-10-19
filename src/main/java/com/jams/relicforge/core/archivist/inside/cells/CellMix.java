package com.jams.relicforge.core.archivist.inside.cells;

/**
 * Which white blood cell a spawner puts out next (blight/archivist-inside-design.md I4A): mostly Swarmers, some Lancers
 * and Markers, a Scribe by every blighted spawner, a Mender for every blighted district, now and then an Engulfer.
 * A cleansed spawner's gold cells are fighters only (no Scribe or Mender: there's nothing of yours to undo). Pure, so
 * the mix is tested.
 */
public final class CellMix {
    private CellMix() {}

    public enum Kind { SWARMER, LANCER, MARKER, MENDER, SCRIBE, ENGULFER }

    /** The most of each kind about one spawner (Swarmers fill the rest). */
    public static final int MAX_LANCERS = 3, MAX_MARKERS = 2, MAX_ENGULFERS = 1;
    /** The chance an Engulfer comes out when there's room for one (blighted, gold). */
    public static final double ENGULFER_CHANCE = 0.12, GOLD_ENGULFER_CHANCE = 0.15;

    /**
     * The next cell, from what's about the spawner now ({@code have}, counted by {@link Kind#ordinal}), whether its
     * district has a Mender yet, whether it's cleansed, and two rolls in 0..1.
     */
    public static Kind next(int[] have, boolean districtHasMender, boolean gold, double roll, double roll2) {
        int total = 0;
        for (int h : have) total += h;
        if (!gold) {
            // a Swarmer comes out first, then the spawner's Scribe, then the district's Mender
            if (total >= 1 && have[Kind.SCRIBE.ordinal()] == 0) return Kind.SCRIBE;
            if (total >= 2 && !districtHasMender) return Kind.MENDER;
        }
        if (total >= 2 && have[Kind.ENGULFER.ordinal()] < MAX_ENGULFERS && roll2 < (gold ? GOLD_ENGULFER_CHANCE : ENGULFER_CHANCE))
            return Kind.ENGULFER;
        double lancer = gold ? 0.3 : 0.2, marker = 0.2;
        if (roll < lancer && have[Kind.LANCER.ordinal()] < MAX_LANCERS) return Kind.LANCER;
        if (roll >= lancer && roll < lancer + marker && have[Kind.MARKER.ordinal()] < MAX_MARKERS) return Kind.MARKER;
        return Kind.SWARMER;
    }
}
