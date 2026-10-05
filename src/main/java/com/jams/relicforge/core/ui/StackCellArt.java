package com.jams.relicforge.core.ui;

/**
 * Draws one cell of the stack display (rf71) with nothing but filled rectangles, so the HUD and the
 * Smith's Guide draw exactly the same thing: a 22px frame (gold for a blessing, crimson for harm, white
 * while a full stack pulses), the glyph at twice size in its element's colours, a shade creeping down
 * from the top as the timer runs out, and the segmented stack bar along the bottom. The count is text,
 * so callers draw it themselves at {@link #countX}, {@link #COUNT_Y}.
 */
public final class StackCellArt {
    private StackCellArt() {}

    /** Anything that fills rectangles (GuiGraphics, the guide's Canvas). */
    @FunctionalInterface
    public interface Filler {
        void fill(int x0, int y0, int x1, int y1, int argb);
    }

    public static final int CELL = 22;
    /** Where the count's text goes, from the cell's top left (right-aligned to {@link #countX}). */
    public static final int COUNT_Y = CELL - 13;

    // Frames: base, lit top edge, lit left edge. Blessings in the relic panel's gold, harm in crimson.
    private static final int[] BLESSING_FRAME = {0xFF6A5420, 0xFFFFD24A, 0xFFE0B040};
    private static final int[] HARM_FRAME = {0xFF4A1A34, 0xFFE0508A, 0xFFB83C70};
    public static final int COUNT = 0xFFFFFFFF, COUNT_READY = 0xFFFFD24A;

    /**
     * @param timeLeft share of the timer left, 0 to 1
     * @param pulse    the bright half of a ready cell's pulse
     */
    public static void draw(Filler g, int x, int y, StackEntry e, double timeLeft, boolean pulse) {
        int[] frame = e.kind().harmful() ? HARM_FRAME : BLESSING_FRAME;
        int base = pulse ? 0xFFFFFFFF : frame[0], top = pulse ? 0xFFFFFFFF : frame[1], side = pulse ? 0xFFFFFFFF : frame[2];
        g.fill(x, y, x + CELL, y + CELL, 0xFF0B0B10);
        g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, base);
        g.fill(x + 2, y + 2, x + CELL - 2, y + CELL - 2, 0xE0141218);
        g.fill(x + 1, y + 1, x + CELL - 1, y + 2, top);
        g.fill(x + 1, y + 1, x + 2, y + CELL - 1, side);

        glyph(g, x + 2, y + 2, StackGlyphs.glyph(e.icon()), e.colour(), 2);

        int shade = (int) Math.round((CELL - 4) * (1 - Math.max(0, Math.min(1, timeLeft))));
        if (shade > 0) g.fill(x + 2, y + 2, x + CELL - 2, y + 2 + shade, 0x80000000);

        if (e.stacked()) segments(g, x + 2, y + CELL - 4, CELL - 4, e);
    }

    /** The right edge the count's text ends at. */
    public static int countX(int x) {
        return x + CELL - 1;
    }

    /** The stacks as a segmented bar (a smooth one past ten), with a notch where a payoff fires. */
    static void segments(Filler g, int x, int y, int w, StackEntry e) {
        g.fill(x, y, x + w, y + 2, 0xC0000000);
        int bright = tone(e.colour(), 0.5);
        int max = e.max();
        if (max <= 10) {
            for (int i = 0; i < max; i++) {
                int a = x + w * i / max;
                int b = x + w * (i + 1) / max - (i < max - 1 ? 1 : 0);
                g.fill(a, y, b, y + 2, i < e.stacks() ? bright : 0x50FFFFFF);
            }
        } else {
            g.fill(x, y, x + (int) Math.round(w * e.fill()), y + 2, bright);
        }
        if (e.threshold() > 0 && e.threshold() < max) {
            int t = x + w * e.threshold() / max;
            g.fill(t - 1, y - 1, t, y + 2, 0xFFFFFFFF);
        }
    }

    /** A 9x9 glyph at {@code scale} pixels per dot: '#' in the bright tone of {@code rgb}, '+' in its deep tone. */
    public static void glyph(Filler g, int x, int y, String[] rows, int rgb, int scale) {
        int bright = tone(rgb, 0.35), deep = tone(rgb, -0.35);
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                if (ch == '.') continue;
                g.fill(x + c * scale, y + r * scale, x + (c + 1) * scale, y + (r + 1) * scale, ch == '#' ? bright : deep);
            }
        }
    }

    /** {@code f} above 0 mixes toward white, below 0 toward black. Returns opaque ARGB. */
    public static int tone(int rgb, double f) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        if (f >= 0) {
            r += (int) ((255 - r) * f);
            gr += (int) ((255 - gr) * f);
            b += (int) ((255 - b) * f);
        } else {
            r = (int) (r * (1 + f));
            gr = (int) (gr * (1 + f));
            b = (int) (b * (1 + f));
        }
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }
}
