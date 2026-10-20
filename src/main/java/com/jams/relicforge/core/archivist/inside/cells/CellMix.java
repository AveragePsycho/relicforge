package com.jams.relicforge.core.archivist.inside.cells;

/**
 * Which white blood cell a spawner puts out next (blight/archivist-inside-design.md I4A): mostly Swarmers, some Lancers
 * and Markers, a Scribe by every blighted spawner, a Mender for every blighted district, now and then an Engulfer.
 * A cleansed spawner's gold cells are fighters only (no Scribe or Mender: there's nothing of yours to undo). Pure, so
 * the mix is tested. Ring two's copying desks put out their own mix ({@link #nextStacks}): mostly Echoes, a Censor now
 * and then, a few of ring one's Lancers and Swarmers. Ring three's quill racks put out theirs ({@link #nextScriptorium}):
 * Quills and Redactors, a Lancer, the odd Swarmer.
 */
public final class CellMix {
    private CellMix() {}

    /** ECHO and CENSOR are ring two's (R3A): only its desks put them out. REDACTOR and QUILL are ring three's (T3A), from its racks. */
    public enum Kind { SWARMER, LANCER, MARKER, MENDER, SCRIBE, ENGULFER, ECHO, CENSOR, REDACTOR, QUILL }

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

    /** The most Censors and Lancers about one of ring two's desks (Echoes and Swarmers fill the rest). */
    public static final int MAX_CENSORS = 1, MAX_DESK_LANCERS = 2;
    /** The chance a Censor comes out when there's room for one. */
    public static final double CENSOR_CHANCE = 0.2;

    /**
     * The next cell from one of ring two's copying desks, from what's about it now ({@code have}, by
     * {@link Kind#ordinal}) and two rolls in 0..1: mostly Echoes, a Censor once a couple are out (one a desk), some
     * Lancers, the odd Swarmer.
     */
    public static Kind nextStacks(int[] have, double roll, double roll2) {
        int total = 0;
        for (int h : have) total += h;
        if (total >= 2 && have[Kind.CENSOR.ordinal()] < MAX_CENSORS && roll2 < CENSOR_CHANCE) return Kind.CENSOR;
        if (roll >= 0.6 && roll < 0.8 && have[Kind.LANCER.ordinal()] < MAX_DESK_LANCERS) return Kind.LANCER;
        if (roll >= 0.85) return Kind.SWARMER;
        return Kind.ECHO;
    }

    /** The most Redactors and Lancers about one of ring three's quill racks (Quills and Swarmers fill the rest). */
    public static final int MAX_REDACTORS = 2, MAX_RACK_LANCERS = 1;
    /** The chance a Redactor comes out when there's room for one. */
    public static final double REDACTOR_CHANCE = 0.35;

    /**
     * The next cell from one of ring three's quill racks, from what's about it now ({@code have}, by {@link Kind#ordinal})
     * and two rolls in 0..1: mostly Quills, a Redactor or two once one is out (they're slow: the Quills come first), a
     * Lancer, the odd Swarmer.
     */
    public static Kind nextScriptorium(int[] have, double roll, double roll2) {
        int total = 0;
        for (int h : have) total += h;
        if (total >= 1 && have[Kind.REDACTOR.ordinal()] < MAX_REDACTORS && roll2 < REDACTOR_CHANCE) return Kind.REDACTOR;
        if (roll >= 0.7 && roll < 0.82 && have[Kind.LANCER.ordinal()] < MAX_RACK_LANCERS) return Kind.LANCER;
        if (roll >= 0.88) return Kind.SWARMER;
        return Kind.QUILL;
    }
}
