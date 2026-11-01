package com.jams.relicforge.core.secret;

/**
 * The building's own writing (secrets design, "The House Script", Jams S4 B: a new alphabet, not the writ glyphs). Forty
 * stencilled glyphs, each a few straight strokes on a lattice of three by three nodes, all reaching from the top row to
 * the bottom so they sit on one line like letters. No two are mirror images or upside-down copies of each other.
 *
 * <p>The glyphs are fixed; what they mean is rolled per world (a later step). They were picked once by a seeded search
 * (connected, 3 to 6 strokes, two columns or more) and are written out here so they never change under anyone. Pure.
 */
public final class HouseScript {
    private HouseScript() {}

    /** Nodes per side of the lattice. */
    public static final int NODES = 3;

    /**
     * Each glyph's strokes as a 12-bit mask: bits 0-5 the horizontal strokes (row r, column c at bit r * 2 + c, from
     * node (c, r) to (c + 1, r)), bits 6-11 the vertical ones (row r, column c at bit 6 + r * 3 + c, from (c, r) to
     * (c, r + 1)). Row 0 is the top.
     */
    private static final int[] GLYPHS = {
            0x920, 0x903, 0x2cb, 0xc4c, 0x275, 0x294, 0xb1c, 0x588, 0x6cc, 0x2f4,
            0x396, 0xda4, 0x4ce, 0x6c1, 0x2c9, 0x29d, 0x68e, 0x2cc, 0x47c, 0x4ab,
            0x4e1, 0x48b, 0x4cd, 0x54e, 0xd88, 0x518, 0x6e4, 0x254, 0x4bc, 0x4e4,
            0xd23, 0xc8a, 0x489, 0x49b, 0x9c6, 0x50e, 0x454, 0xc64, 0xda2, 0x68c,
    };

    /** How many glyphs there are. */
    public static final int COUNT = GLYPHS.length;

    /** Glyph {@code i}'s stroke mask. */
    public static int mask(int glyph) {
        return GLYPHS[Math.floorMod(glyph, COUNT)];
    }

    /**
     * Glyph {@code i}'s strokes as {x0, y0, x1, y1} in lattice nodes (0 to {@link #NODES} - 1, y down), for drawing.
     */
    public static int[][] strokes(int glyph) {
        int m = mask(glyph);
        int[][] out = new int[Integer.bitCount(m)][];
        int n = 0;
        for (int r = 0; r < NODES; r++)
            for (int c = 0; c < NODES - 1; c++) if ((m >> (r * 2 + c) & 1) != 0) out[n++] = new int[] {c, r, c + 1, r};
        for (int r = 0; r < NODES - 1; r++)
            for (int c = 0; c < NODES; c++) if ((m >> (6 + r * 3 + c) & 1) != 0) out[n++] = new int[] {c, r, c, r + 1};
        return out;
    }

    /** Audit Q4 A (rf675): glyph {@code i} as a character of the {@code relicforge:house} font (U+E000 on). */
    public static final char FIRST_CHAR = '\uE000';

    /** Glyphs as text in the House font. */
    public static String chars(int... glyphs) {
        StringBuilder b = new StringBuilder();
        for (int g : glyphs) b.append((char) (FIRST_CHAR + Math.floorMod(g, COUNT)));
        return b.toString();
    }

    /** How many House font characters {@code s} starts with. */
    public static int leading(String s) {
        int n = 0;
        while (n < s.length() && s.charAt(n) >= FIRST_CHAR && s.charAt(n) < FIRST_CHAR + COUNT) n++;
        return n;
    }
}
