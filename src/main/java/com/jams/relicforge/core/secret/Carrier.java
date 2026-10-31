package com.jams.relicforge.core.secret;

/**
 * What a clue rides on (secrets design, "Where clues hide"): almost always something the mod already draws, so the
 * secret is mostly new meaning on old carriers. Each Fact's clues sit on at least two different kinds. Pure.
 */
public enum Carrier {
    /** A Torn Page: a line in the House Script, a hand-drawn map on the back. */
    TORN_PAGE,
    /** Backrooms signage: signs, DND cards, room numbers, lift panels, directories. */
    SIGNAGE,
    /** A region plaque's split-flap code, or one that flips to a code that isn't its room's. */
    PLAQUE,
    /** A SkyScreens patch that glitches into a glyph string at one hour. */
    SKY,
    /** A wild rune trap whose wall spells a word. */
    WRIT_WALL,
    /** A pattern rung, knocked or hummed. */
    SOUND,
    /** Facsimiles: name badges, the one that always looks at the same wall. */
    FACSIMILE,
    /** A Backrooms copy of somewhere a player lives, with one thing theirs doesn't have. */
    MIMIC,
    /** Ledger marginalia in a second hand. */
    LEDGER,
    /** A redacted bar in the advancements binder. */
    BINDER,
    /** A shadow, a fold or a window that makes a glyph at one hour. */
    LIGHT,
    /** The Annex Index: specimens labelled with places from this world. */
    INDEX
}
