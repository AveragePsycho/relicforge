package com.jams.relicforge.core.rune.works;

/**
 * One glyph of the writ language (design automation/writ-language, "Writs as a rune language"): what a cell of a
 * writ's grid holds, read from the shape cut in it ({@link WritBook#glyph}). Pure.
 *
 * @param op   what the quill does there
 * @param arg  a deed's number (0 for Deed I, 1 for Deed II), a numeral's value (1 to 4); 0 otherwise
 * @param of   what a mark names: a kind of item (ore, stone, metal, crop, gear, relic, fluid) or an element; null otherwise
 * @param tier the frame tier it needs, 0 Crude to 2 Resonant (3: grand works only)
 * @param word the rune or mark id it was read as (for names and pictures)
 */
public record Glyph(Op op, int arg, String of, int tier, String word) {
    /** Everything a glyph can do. */
    public enum Op {
        /** The module's own rune: the quill starts here each cycle, heading up. */
        SEAL,
        LEFT, RIGHT,
        /** The cycle is over. */
        END,
        /** Fills the hand from the waiting buffer (Intake's shape). */
        TAKE,
        /** Empties the hand to the Outflows (Outflow's shape). */
        GIVE,
        /** Works what's in hand: the module's first (arg 0) or second (arg 1) deed word. */
        DEED,
        /** Tests the hand against the mark straight ahead: turns right at the mark when it matches. */
        IS,
        /** A kind of item or an element, read by the glyph before it (Is, Imbue). */
        MARK,
        /** I to IV, read by the glyph before it (Take, Give, Again). */
        NUM,
        /** The next deed is done again, once or as many more times as the numeral after it says. */
        AGAIN,
        /** Stops here, free, when nothing waits and the hand is empty. */
        HUSH,
        /** The hand halves and the quill becomes two, one turning each way. */
        SPLIT,
        /** The next deed works with the element of the mark after it, if the keystone's relic has that element. */
        IMBUE,
        /** The next deed goes twice as fast for three times the Mana. */
        HASTE,
        /** The next deed goes half as fast for half the Mana. */
        THRIFT,
        /** Steps out of the other Gate of its pair, same heading. */
        GATE,
        /** Runs the folio with the numeral after it (grand works), then comes back to the cell after the numeral. */
        CALL,
        /** Where a grand work's folio starts, its numeral the cell above it. */
        FOLIO,
        /** One of a grand work's own words (a writ mark: its words, its countersign), read by being stepped on. */
        WORD
    }

    public static final int CRUDE = 0, TEMPERED = 1, RESONANT = 2, GRAND = 3;

    /**
     * The kinds a mark can name (any other mark names an element): kinds of item, and the faults a Tender's hand can be
     * (hot, cracked, copper).
     */
    public static final java.util.List<String> KINDS = java.util.List.of("ore", "stone", "metal", "crop", "gear", "relic", "fluid", "hot", "cracked", "copper");

    /** A mark naming an element (it reads at Resonant, as Imbue's). */
    public boolean element() {
        return op == Op.MARK && of != null && !KINDS.contains(of);
    }
}
