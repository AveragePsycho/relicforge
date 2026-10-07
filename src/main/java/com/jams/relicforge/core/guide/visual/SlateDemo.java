package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.List;

/**
 * The slate (Runic Awling): a ghost hand drags from dot to dot across a stone face, chalking a rune, then
 * carves it, and the rune joins its clause in the reading beside it: When ward, Who enemies, What emit.
 */
public final class SlateDemo extends Anim {
    private static final int DRAW = 34, CARVE = 14, HOLD = 50;
    /** Rune, clause and shape (as the shipped runes have them), and where each starts. */
    private static final String[][] RUNES = {{"ward", "when", "qaq"}, {"enemies", "who", "dad"}, {"emit", "what", "qwq"}};
    private static final Hex[] STARTS = {new Hex(-3, -2), new Hex(-1, 1), new Hex(2, -3)};
    private final List<Stroke> strokes;

    public SlateDemo() {
        strokes = new java.util.ArrayList<>();
        for (int i = 0; i < RUNES.length; i++) strokes.add(fit(RUNES[i][2], STARTS[i]));
    }

    /** {@code shape} drawn from the first spot near {@code near} where it fits the slate. */
    private static Stroke fit(String shape, Hex near) {
        for (int d = 0; d < 6; d++) {
            Stroke s = Stroke.draw(shape, near, d);
            if (Slate.fits(s)) return s;
        }
        for (Hex h : Slate.dots()) {
            Stroke s = Stroke.draw(shape, h, 0);
            if (Slate.fits(s)) return s;
        }
        return Stroke.draw(shape, new Hex(0, 0), 0);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int per = DRAW + CARVE, round = per * RUNES.length + HOLD;
        float t = time(partial) % round;
        int size = h - 8, sx = x + 4, sy = y + 4;
        // The stone: a patchwork of greys, like a block's texture up close.
        int cell = size / 8;
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) {
                int n = (int) ((i * 73 + j * 151 + 17) * 2654435761L >>> 28) & 15;
                int g = 0x6A + n * 2;
                c.fill(sx + i * cell, sy + j * cell, sx + (i + 1) * cell, sy + (j + 1) * cell, 0xFF000000 | g << 16 | g << 8 | g);
            }
        }
        Draw.outline(c, sx - 1, sy - 1, cell * 8 + 2, cell * 8 + 2, Draw.FRAME);
        int span = cell * 8;
        for (Hex d : Slate.dots()) {
            double[] p = px(d, sx, sy, span);
            c.fill((int) p[0], (int) p[1], (int) p[0] + 2, (int) p[1] + 2, 0x70F0EAD8);
        }
        int tx = sx + span + 12, ty = y + 10;
        for (int i = 0; i < RUNES.length; i++) {
            float local = t - i * per;
            Stroke s = strokes.get(i);
            boolean carved = local >= DRAW + CARVE / 2f;
            if (local > 0) {
                float f = Math.min(1, local / DRAW);
                int segs = s.points().size() - 1;
                double upto = f * segs;
                for (int k = 0; k < segs && k < upto; k++) {
                    double[] a = px(s.points().get(k), sx, sy, span), b = px(s.points().get(k + 1), sx, sy, span);
                    double part = Math.min(1, upto - k);
                    double ex = a[0] + (b[0] - a[0]) * part, ey = a[1] + (b[1] - a[1]) * part;
                    if (carved) {
                        Draw.line(c, a[0] + 1, a[1] + 2, ex + 1, ey + 2, 0xFFB4B0A8, 2);
                        Draw.line(c, a[0] + 1, a[1] + 1, ex + 1, ey + 1, 0xFF2C2A28, 3);
                    } else {
                        Draw.line(c, a[0] + 1, a[1] + 1, ex + 1, ey + 1, 0xE8F4F0E4, 1);
                    }
                    if (!carved && k + 1 >= upto && f < 1) Draw.cursor(c, (int) ex, (int) ey, true);
                }
                // Chips spit as the awl bites.
                if (local >= DRAW && local < DRAW + CARVE) {
                    double[] m = px(s.points().get(s.points().size() / 2), sx, sy, span);
                    float k = (local - DRAW) / CARVE;
                    for (int q = 0; q < 4; q++) {
                        int cx = (int) (m[0] + Math.cos(q * 1.7) * k * 14), cy = (int) (m[1] - k * 10 + k * k * 18 + q);
                        c.fill(cx, cy, cx + 2, cy + 2, Draw.alpha(0xFF8A867E, 1 - k));
                    }
                }
            }
            // The reading so far, clause by clause.
            String clause = "guide.relicforge.ui.rune." + RUNES[i][1];
            int row = ty + i * 24;
            c.text(clause, tx, row, Draw.MUTED);
            if (carved) Draw.pill(c, "rune.relicforge.name." + RUNES[i][0], tx + 40 + c.width("rune.relicforge.name." + RUNES[i][0]) / 2, row - 1, Draw.EMBER);
        }
        if (t >= per * RUNES.length) Draw.pill(c, "guide.relicforge.ui.rune.reads", tx + c.width("guide.relicforge.ui.rune.reads") / 2 + 4, ty + 80, Draw.GOOD);
    }

    private static double[] px(Hex h, int sx, int sy, int span) {
        double[] uv = Slate.uv(h);
        return new double[] {sx + uv[0] * span - 1, sy + uv[1] * span - 1};
    }
}
