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
        WORD,
        /**
         * Sets the quill's tally from the mark after it (what's in hand, stacks waiting, the module's Mana, the cell's heat,
         * the redstone reaching its block, the Shelf), or from the bell after it.
         */
        TALLY,
        /** Adds the numerals after it (in a row they add up) to the tally, up to {@link #MOST}. */
        ADD,
        /** Takes the numerals after it from the tally, down to 0. */
        LESS,
        /** Turns right when the tally is more than the numerals after it (none: more than 0). */
        OVER,
        /** From here on, Take, Give and Split move only as many items as the tally says (0: all). */
        WEIGH,
        /** The tally and the number this cell keeps trade places; the cell keeps it from cycle to cycle. */
        VESSEL,
        /** Passes over as many glyphs ahead as the tally says. */
        SKIP,
        /** Puts the hand on the module's Shelf. */
        STOW,
        /** Takes the hand last put on the Shelf. */
        FETCH,
        /** Powers this cell's block at the tally's strength (up to 15) until it's rung again. */
        RING,
        /** Rings the bell the numerals after it name (I to VI) on the module's Mana network at the tally. */
        BELL,
        /** Draws Mana from the module into the quill's flask: as much as the tally (none: {@link #DRAW_PLAIN}). Thin, grade 0. */
        DRAW,
        /** Presses the flask a grade richer, once it has cooled enough since the Draw or last Press; too soon, it bursts. */
        PRESS,
        /** Empties the flask back into the module, a third of it lost. */
        VENT,
        /** The module's Deed III: worked only with a flask pressed Rich (grade II) or richer. */
        THIRD,
        /** A grand writ's: hands the flask to the work, whole; each folio must, and the grades fed cut its upkeep. */
        FEED
    }

    /** Mana a Draw takes when the tally is none. */
    public static final double DRAW_PLAIN = 8;
    /** Chill a Press needs for each grade it presses to (design automation/writ-language, "The coil rule"). */
    public static final int CHILL = 3;
    /** What a flask loses each beat it's carried. */
    public static final double LEAK = 0.01;
    /** What a vented (or left over) flask keeps going back. */
    public static final double VENT_KEEPS = 2.0 / 3;
    /** A deed's Mana worked with a flask of each grade, as a share of its plain cost. */
    public static final double[] GRADE_COST = {1, 0.85, 0.70, 0.55, 0.40};
    /** The grade Deed III needs. */
    public static final int RICH = 2;

    /** The richest grade a frame of {@code tier} can press: none Crude, Rich Tempered, Pure Resonant, Grand in a folio. */
    /** The richest a grand writ's crown presses a flask: grade IV is pressed only in its folios. */
    public static final int CROWN_GRADE = 3;

    public static int mostGrade(int tier) {
        return switch (tier) {
            case CRUDE -> 0;
            case TEMPERED -> 2;
            case RESONANT -> 3;
            default -> 4;
        };
    }

    /** The most a quill's tally holds: a stack. */
    public static final int MOST = 64;

    public static final int CRUDE = 0, TEMPERED = 1, RESONANT = 2, GRAND = 3;

    /**
     * The kinds a mark can name (any other mark names an element): kinds of item, and the faults a Tender's hand can be
     * (hot, cracked, copper).
     */
    public static final java.util.List<String> KINDS = java.util.List.of("ore", "stone", "metal", "crop", "gear", "relic", "fluid", "hot", "cracked", "copper");

    /**
     * What a mark after Tally can count (design automation/writ-language, "Numbers"): the hand's items, the stacks waiting,
     * the module's Mana (0 to 64 of its cap), the cell's heat, the redstone reaching its block, the hands on its Shelf.
     */
    public static final java.util.List<String> SOURCES = java.util.List.of("hand", "wait", "mana", "heat", "signal", "shelf");

    /** A mark naming an element (it reads at Resonant, as Imbue's). */
    public boolean element() {
        return op == Op.MARK && of != null && !KINDS.contains(of) && !SOURCES.contains(of);
    }

    /** A mark naming something a Tally counts. */
    public boolean source() {
        return op == Op.MARK && SOURCES.contains(of);
    }
}
