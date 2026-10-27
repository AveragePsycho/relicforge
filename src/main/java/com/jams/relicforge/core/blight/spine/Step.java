package com.jams.relicforge.core.blight.spine;

import java.util.Locale;

/**
 * The mid-game's steps, Mutant to Annex (project files midgame/midgame-gap-brainstorm.md, G1-G13 all A), in the order a
 * player meets them. Each is a personal first: kept per player, counted for every Crew-mate present when it happens
 * (P1b). Saved by {@link #id()}, so new steps go anywhere but ids never change.
 */
public enum Step {
    /** Their own first Mutant kill, or level 20: the Blight is theirs now, and their thread goes up (G1). */
    AWOKEN,
    /** Reached the Hive their thread pointed at (or any Hive's Heart). */
    HIVE,
    /** A whole Hive cleared. */
    HIVE_CLEARED,
    /** Set foot on a Hold floor. */
    HOLD,
    /** A Sovereign dethroned. */
    SOVEREIGN,
    /** Struck a Courier on a Convergence day (G5). */
    COURIER,
    /** Was there when a Hegemon was unmade. */
    HEGEMON,
    /** Held a Hegemon Kernel of their own (from a Hegemon or five shards). */
    KERNEL,
    /** Went through a Breach. */
    BREACH,
    /** Crossed a Stitch in the Interstice (Nether/End expansion 4.2). Gates nothing. */
    SEAM,
    /** Drew on a Main in the Plenum (Nether/End expansion 3.1, step 3). Gates nothing. */
    PLENUM,
    /** Cut a root: killed a Nether Hive an overworld Hive drew on (expansion 3.6). Gates nothing. */
    ROOT,
    /** Cut a plated stretch of a Strand clean (Nether/End expansion 4.5, step 6). Gates nothing. */
    PLATING,
    /** Struck the Ender Dragon, the Keeper of the Knot, in a fight it lost (Nether/End expansion 4b.2, step 8). Gates nothing. */
    KNOT;

    /** A side door: a first worth paying mentors for, but not a step a Crew is on. */
    public boolean side() {
        return this == SEAM || this == PLENUM || this == ROOT || this == PLATING || this == KNOT;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Step byId(String id) {
        for (Step s : values()) if (s.id().equals(id)) return s;
        return null;
    }
}
