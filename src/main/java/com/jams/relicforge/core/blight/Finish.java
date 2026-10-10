package com.jams.relicforge.core.blight;

/**
 * What a built Blight block is made of (rf205, the Works' block set): a plan says where its solid blocks are, its
 * finish says which of the set each one is, so a hall reads as made: plated floors and walls, ribbed pillars, a
 * band of glyphs, grilles, trusses, and quiet chitin where nothing shows.
 */
public enum Finish {
    /** Big quiet chitin plates: what is buried, and ceilings. */
    CHITIN,
    /** Connected plating: floors and the faces of walls. */
    PLATE,
    /** A ribbed pillar (upright): ribs, corners, cores. */
    PILLAR,
    /** A glyph plate: a band of the Hive's writing. */
    GLYPH,
    /** A grille: a vent breathing light. */
    GRILLE,
    /** An open truss: hanging ribs. */
    TRUSS
}
