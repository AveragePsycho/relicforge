package com.jams.relicforge.core.rune.works;

/**
 * What the works core needs to know about the blocks round a module (Runeworks): the game side answers from
 * the level, tests from a map. A frame block is one the {@code relicforge:works/<tier>} block tags name: what
 * modules are built of, and its tier (0 Crude, 1 Tempered, 2 Resonant) is the tier the module works at.
 */
public interface Terrain {
    enum Kind {
        /** Nothing there (or anything that isn't solid and isn't water: a torch, grass). */
        AIR,
        /** A water source. */
        WATER,
        /** A block modules can be built of (see {@link #tier}). */
        FRAME,
        /** Any other solid block. */
        SOLID,
        /** A trapdoor: a sifter's mesh. */
        GRATE,
        /** Not loaded, or something no shape uses (lava, a chest). */
        OTHER
    }

    Kind kind(Cell c);

    /** A frame block's tier, 0 Crude to 2 Resonant; -1 for anything else. */
    int tier(Cell c);

    /** Something hot enough to heat a Cauldron or Still standing on it: fire, a lit campfire, lava, a magma block. */
    default boolean heat(Cell c) {
        return false;
    }

    /** How cold a Chiller's core is: 0 not at all, 1 a water source, 2 ice, 3 packed ice, 4 blue ice. */
    default int chill(Cell c) {
        return 0;
    }

    /** A hatch in a Plenum Main's roof: what a Plenum Tap rings. */
    default boolean hatch(Cell c) {
        return false;
    }

    /** An Inscription Table: what an Etcher stands round. */
    default boolean table(Cell c) {
        return false;
    }

    default boolean frame(Cell c) {
        return kind(c) == Kind.FRAME;
    }

    /** Solid enough to carve and to carry a groove round its edge. */
    default boolean solid(Cell c) {
        Kind k = kind(c);
        return k == Kind.FRAME || k == Kind.SOLID;
    }
}
