package com.jams.relicforge.core.fate;

import java.util.Locale;

/**
 * What a Fateweaver cast lays (core.rite.FateweaverRite): a single tie, picked end by end, or one of the patterns a
 * Fabled loom learns by doing and lays in one cast.
 * <ul>
 *   <li>{@link #SINGLE}: the creature you look at, then a second creature (what hurts one hurts the other) or a block (it
 *       can't stray from it; a fire, lava, a cactus or a cliff's edge drags it in).</li>
 *   <li>{@link #CHAIN}: the creature you look at and its nearest foes, each tied to the next. Learned by sharing
 *       {@link #CHAIN_BLOWS} blows across threads.</li>
 *   <li>{@link #WEB}: every foe close round the creature you look at, each tied to it. Learned when one blow kills two
 *       creatures through a thread.</li>
 *   <li>{@link #NOOSE}: the creature you look at, tied to the nearest hazard. Learned when a creature tied to a hazard dies
 *       of it.</li>
 * </ul>
 */
public enum Knot {
    SINGLE, CHAIN, WEB, NOOSE;

    /** Blows shared across threads that teach the chain. */
    public static final int CHAIN_BLOWS = 15;
    /** Blocks round the creature a chain looks for its next link, and a web for its strands. */
    public static final double CHAIN_REACH = 10, WEB_REACH = 7, NOOSE_REACH = 10;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Knot byId(String id) {
        for (Knot k : values()) if (k.id().equals(id)) return k;
        return SINGLE;
    }

    public boolean pattern() {
        return this != SINGLE;
    }
}
