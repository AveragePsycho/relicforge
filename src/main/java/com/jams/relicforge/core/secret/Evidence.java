package com.jams.relicforge.core.secret;

/**
 * An evidence card (secrets design, "The Casebook"): something a player saw, drawn the way they saw it. The Casebook
 * never says what a card means and never joins two cards. A card from the secret names its clue; other evidence (a
 * plaque's code, a Torn Page) has none. {@code roll} is the secret it was seen under: a card from an older season's
 * secret is a yellowed keepsake. Pure.
 */
public record Evidence(Kind kind, int clue, int roll, int[] glyphs, String label, boolean firsthand, String finder, int stamp) {
    /** A card with no seal stamp ({@link SealStamps}; -1). */
    public Evidence(Kind kind, int clue, int roll, int[] glyphs, String label, boolean firsthand, String finder) {
        this(kind, clue, roll, glyphs, label, firsthand, finder, -1);
    }

    /** The same card with its seal's stamp (final review Q1 A). */
    public Evidence stamped(int stamp) {
        return new Evidence(kind, clue, roll, glyphs, label, firsthand, finder, stamp);
    }

    /** How a card is drawn. */
    public enum Kind {
        /** Text as written: a Torn Page, a memo, marginalia, a redaction. */
        PAGE,
        /** A sign, a plaque, a directory, a writ wall. */
        SIGN,
        /** A blocky sketch of a spot. */
        PLACE,
        /** A pattern as dots on a stave. */
        SOUND,
        /** A patch of sky (or a shadow) as it glitched, with the hour. */
        SKY,
        /** A polaroid of a Facsimile. */
        FACE
    }

    /** How a clue on {@code c} is drawn. */
    public static Kind of(Carrier c) {
        return switch (c) {
            case TORN_PAGE, LEDGER, BINDER, INDEX -> Kind.PAGE;
            case SIGNAGE, PLAQUE, WRIT_WALL -> Kind.SIGN;
            case MIMIC -> Kind.PLACE;
            case SOUND -> Kind.SOUND;
            case SKY, LIGHT -> Kind.SKY;
            case FACSIMILE -> Kind.FACE;
        };
    }

    /** What makes two cards the same sighting (a secondhand copy and a firsthand one included). */
    public String key() {
        return clue >= 0 ? "c" + roll + ":" + clue : kind.name() + ":" + roll + ":" + label + ":" + java.util.Arrays.toString(glyphs);
    }

    /** The same card, seen with their own eyes. */
    public Evidence firsthand(String by) {
        return new Evidence(kind, clue, roll, glyphs, label, true, by, stamp);
    }

    /** The same card, copied off a board: secondhand, the finder's name kept. */
    public Evidence secondhand() {
        return new Evidence(kind, clue, roll, glyphs, label, false, finder, stamp);
    }
}
