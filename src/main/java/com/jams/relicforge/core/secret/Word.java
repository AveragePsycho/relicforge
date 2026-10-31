package com.jams.relicforge.core.secret;

/**
 * The House Script's fixed vocabulary (secrets design, "The House Script"): forty words, one per glyph. Which glyph
 * means which word is rolled per world ({@link Script}); the words themselves never change. Numerals first, so a number
 * is its digits in order. Pure.
 */
public enum Word {
    ZERO, ONE, TWO, THREE, FOUR, FIVE, SIX, SEVEN, EIGHT, NINE,
    NORTH, EAST, SOUTH, WEST, UP, DOWN,
    DAWN, NOON, DUSK, MIDNIGHT,
    LOBBY, HOTEL, MALL, SCHOOL, POOL, LIBRARY, BOILER, PARKADE,
    OPEN, RING, KNOCK, BURN, SLEEP, WAIT,
    DOOR, BELL, WALL, SKY, FLOOR,
    /** The one grammar mark: the next word is "not". */
    NOT;

    private static final Word[] ALL = values();

    /** The numeral for digit {@code d} (0-9). */
    public static Word digit(int d) {
        return ALL[Math.floorMod(d, 10)];
    }

    /** One of the four directions (0 north, 1 east, 2 south, 3 west). */
    public static Word direction(int d) {
        return ALL[NORTH.ordinal() + Math.floorMod(d, 4)];
    }

    /** One of the four times of day (0 dawn, 1 noon, 2 dusk, 3 midnight). */
    public static Word time(int t) {
        return ALL[DAWN.ordinal() + Math.floorMod(t, 4)];
    }

    /** One of the eight Backrooms levels with a word (0 lobby .. 7 parkade). */
    public static Word level(int l) {
        return ALL[LOBBY.ordinal() + Math.floorMod(l, 8)];
    }

    /** The Backrooms level ids the level words stand for, in order. */
    public static final String[] LEVEL_IDS = {"lobby", "hotel", "mall", "school", "pool_rooms", "library", "boiler_rooms", "parkade"};

    /** One of the six verbs (0 open .. 5 wait). */
    public static Word verb(int v) {
        return ALL[OPEN.ordinal() + Math.floorMod(v, 6)];
    }

    public boolean numeral() {
        return ordinal() <= NINE.ordinal();
    }

    /** Lower-case English, for admin readouts only (players only ever see the glyphs). */
    public String english() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
