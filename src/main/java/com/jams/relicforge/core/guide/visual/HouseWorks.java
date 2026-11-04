package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * "A working lab" step 5: the Smith's notes on the House's works, drawn and not explained (Jams: no spoon-feeding).
 * {@link #TAP}: a groove of one's own run up against the House's in a wall, the blue going one way. {@link #WRIT}: paper
 * laid over a writ in a floor and charcoal going over it. {@link #LENS}: a shard falling into a beam, a lens out.
 */
public final class HouseWorks extends Anim {
    public static final int TAP = 0, WRIT = 1, LENS = 2;
    private static final int ALLOY = 0xFF1C1E24, ALLOY_EDGE = 0xFF2C3038, HOUSE = 0xFF5EC8FF, OURS = 0xFF8A6A3A, AMETHYST = 0xFFB07AE0;
    private final int mode;

    public HouseWorks(int mode) {
        this.mode = mode;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        c.fill(x, y, x + w, y + h, Draw.STAGE);
        switch (mode) {
            case TAP -> tap(c, x, y, w, h, partial);
            case WRIT -> writ(c, x, y, w, h, partial);
            default -> lens(c, x, y, w, h, partial);
        }
    }

    /** A wall of alloy blocks, the House's groove along it, ours coming down to meet it, a Cistern below ours. */
    private void tap(Canvas c, int x, int y, int w, int h, float partial) {
        int b = 16, cols = w / b, rows = h / b;
        for (int i = 0; i < cols; i++) for (int j = 0; j < rows; j++) {
            int bx = x + i * b, by = y + j * b;
            c.fill(bx, by, bx + b, by + b, ALLOY_EDGE);
            c.fill(bx + 1, by + 1, bx + b - 1, by + b - 1, ALLOY);
        }
        int gy = y + 2 * b + b / 2;
        float t = time(partial);
        for (int i = 0; i < cols; i++) {
            int bx = x + i * b;
            c.fill(bx + 1, gy - 1, bx + b - 1, gy + 1, HOUSE);
            if (((int) (t / 3) + i) % 6 == 0) c.fill(bx + 5, gy - 2, bx + 9, gy + 2, Draw.WHITE);
        }
        int mx = x + (cols / 2) * b + b / 2;
        c.fill(mx - 1, gy + 2, mx + 1, y + 3 * b - 1, OURS);
        for (int j = 3; j < rows - 1; j++) {
            int by = y + j * b;
            c.fill(mx - 1, by + 1, mx + 1, by + b - 1, OURS);
        }
        // What's drawn off, going down ours, a little at a time.
        float k = cycle(partial, 40);
        int dy = gy + 4 + (int) (k * ((rows - 1) * b - gy + y - 8));
        c.fill(mx - 2, dy, mx + 2, dy + 4, HOUSE);
        int cy = y + (rows - 1) * b;
        Draw.box(c, mx - 12, cy, 24, b - 2, Draw.INSET, Draw.EDGE);
        Draw.bar(c, mx - 9, cy + 4, 18, 4, 0.3 + 0.6 * ((ticks / 40) % 8) / 8.0, Draw.MANA);
        // ... and somewhere along the wall, a lamp that didn't like it.
        if ((int) (t / 20) % 2 == 0) c.fill(x + w - 14, y + 4, x + w - 6, y + 12, Draw.BAD);
    }

    /** Floor tiles with a writ's glyphs in them, a sheet sliding over, charcoal shading the glyphs through. */
    private void writ(Canvas c, int x, int y, int w, int h, float partial) {
        int b = 14;
        for (int i = 0; i * b < w; i++) for (int j = 0; j * b < h; j++) {
            int bx = x + i * b, by = y + j * b;
            c.fill(bx, by, Math.min(x + w, bx + b), Math.min(y + h, by + b), ALLOY_EDGE);
            c.fill(bx + 1, by + 1, Math.min(x + w, bx + b) - 1, Math.min(y + h, by + b) - 1, ALLOY);
            if (bx + b <= x + w && by + b <= y + h) glyph(c, bx + 3, by + 3, (i * 7 + j * 3) % 11, HOUSE);
        }
        float k = cycle(partial, 120);
        int px = x + w / 6, py = y + h / 6, pw = w * 2 / 3, ph = h * 2 / 3;
        int shown = (int) (Math.min(1, k * 1.6) * ph);
        c.fill(px, py, px + pw, py + shown, 0xFFE8DCC0);
        int shaded = (int) (Math.max(0, k * 1.6 - 0.6) * pw);
        for (int i = 0; i * b < pw; i++) for (int j = 0; j * b < shown - b; j++) {
            int bx = px + i * b, by = py + j * b;
            if (bx - px < shaded && bx + b <= px + pw) {
                c.fill(bx, by, bx + b, by + b, 0x30302820);
                glyph(c, bx + 3, by + 3, ((i + (px - x) / b) * 7 + (j + (py - y) / b) * 3) % 11, 0xFF3A3028);
            }
        }
        if (shaded > 0 && shaded < pw) c.fill(px + shaded - 3, py + shown / 2 - 6, px + shaded + 3, py + shown / 2 + 6, 0xFF201810);
    }

    /** A beam standing between rings of lenses, a shard falling into it, a lens thrown out, the beam gone. */
    private void lens(Canvas c, int x, int y, int w, int h, float partial) {
        float k = cycle(partial, 160);
        int cx = x + w / 2, top = y + 8, foot = y + h - 10;
        c.fill(x + 4, foot, x + w - 4, foot + 6, ALLOY_EDGE);
        for (int side = -1; side <= 1; side += 2) for (int r = 0; r < 2; r++) {
            int lx = cx + side * (w / 3 - r * 18), ly = top + 14 + r * 22;
            c.fill(lx - 2, ly, lx + 2, foot, ALLOY_EDGE);
            Draw.disc(c, lx, ly, 4, k < 0.55 ? HOUSE : Draw.MUTED);
            if (k < 0.55) Draw.line(c, lx, ly, cx, ly + 4, Draw.alpha(HOUSE, 0.7), 1);
        }
        if (k < 0.55) {
            c.fill(cx - 3, top, cx + 3, foot, Draw.alpha(HOUSE, 0.6));
            c.fill(cx - 1, top, cx + 1, foot, Draw.WHITE);
        }
        if (k > 0.25 && k < 0.55) {   // the shard falls
            int sy = top + (int) ((k - 0.25) / 0.3 * (foot - top - 10));
            Draw.disc(c, cx - 14 + (int) ((k - 0.25) / 0.3 * 14), sy, 3, AMETHYST);
        }
        if (k >= 0.55 && k < 0.62) c.fill(x, y, x + w, y + h, Draw.alpha(Draw.WHITE, 0.6 * (0.62 - k) / 0.07));
        if (k >= 0.55) {   // the lens thrown out, landing
            float f = Math.min(1, (k - 0.55f) / 0.2f);
            int lx = cx + (int) (f * 40), ly = foot - 6 - (int) (Math.sin(f * Math.PI) * 30);
            Draw.disc(c, lx, ly, 4, Draw.EMBER);
            Draw.disc(c, lx, ly, 2, 0xFFFFE0A0);
        }
    }

    /** A small House-ish glyph (strokes on a 3x3 lattice), pattern {@code n}. */
    private static void glyph(Canvas c, int x, int y, int n, int colour) {
        int s = 4;
        if ((n & 1) != 0) c.fill(x, y, x + 2 * s + 1, y + 1, colour);
        if ((n & 2) != 0) c.fill(x + s, y, x + s + 1, y + 2 * s + 1, colour);
        if ((n & 4) != 0) c.fill(x, y + 2 * s, x + 2 * s + 1, y + 2 * s + 1, colour);
        if ((n & 8) != 0) c.fill(x, y, x + 1, y + s + 1, colour);
        if (n % 3 == 0) c.fill(x + s, y + s, x + 2 * s + 1, y + s + 1, colour);
    }
}
