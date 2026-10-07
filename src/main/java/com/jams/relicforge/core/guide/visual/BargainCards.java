package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rank.RankRules;

/**
 * The six prices a Fabled or Mythic relic can ask, a card each with a little picture of what it costs you, and
 * what you get for any of them along the top. One card lights at a time; hovering one gives the price in full.
 */
public final class BargainCards extends Anim {
    static final String[] BARGAINS = {"flesh", "hunted", "starving", "unmended", "sealed", "hungering"};
    private static final int EACH = 45;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        String gain = Math.round((RankRules.BARGAIN_POWER - 1) * 100) + "%";
        Draw.pill(c, "guide.relicforge.ui.bargain.gain", x + w / 2, y + 5, Draw.GOOD, gain);
        int top = y + 20, cw = (w - 16) / 3, ch = (h - 26) / 2;
        int lit = (int) (t / EACH) % BARGAINS.length;
        for (int i = 0; i < BARGAINS.length; i++) {
            int cx = x + 4 + (i % 3) * (cw + 4), cy = top + (i / 3) * (ch + 3);
            if (c.hovering(cx, cy, cw, ch)) lit = i;
        }
        for (int i = 0; i < BARGAINS.length; i++) {
            int cx = x + 4 + (i % 3) * (cw + 4), cy = top + (i / 3) * (ch + 3);
            boolean on = i == lit;
            c.fill(cx, cy, cx + cw, cy + ch, on ? 0x40E0524D : 0x18FFFFFF);
            c.fill(cx, cy, cx + cw, cy + 1, Draw.alpha(Draw.BAD, on ? 0.9 : 0.4));
            c.text("bargain.relicforge." + BARGAINS[i], cx + 4, cy + 3, on ? Draw.WHITE : Draw.BAD);
            glyph(c, BARGAINS[i], cx + cw - 16, cy + 3, t, on);
            String line = "guide.relicforge.ui.bargain." + BARGAINS[i];
            int lw = c.width(line);
            if (lw > cw - 8) c.scaled(line, cx + 4, cy + ch - 11, (cw - 8) / (float) lw, Draw.MUTED);
            else c.text(line, cx + 4, cy + ch - 11, on ? Draw.TEXT : Draw.MUTED);
            c.tip(cx, cy, cw, ch, "bargain.relicforge." + BARGAINS[i] + ".price");
        }
    }

    /** A 12 x 12 picture of the price. */
    private static void glyph(Canvas c, String id, int x, int y, float t, boolean on) {
        int red = on ? Draw.BAD : Draw.alpha(Draw.BAD, 0.6), dim = 0xFF5B4A7A;
        switch (id) {
            case "flesh" -> { // a heart with a bite gone
                c.fill(x + 1, y + 2, x + 5, y + 6, red);
                c.fill(x + 6, y + 2, x + 10, y + 6, red);
                c.fill(x + 2, y + 6, x + 9, y + 8, red);
                c.fill(x + 4, y + 8, x + 7, y + 10, red);
                c.fill(x + 7, y + 2, x + 10, y + 5, dim);
            }
            case "hunted" -> { // an eye that looks about
                c.fill(x + 1, y + 4, x + 11, y + 8, 0xFFE8E0D0);
                int look = (int) (Math.sin(t * 0.08) * 2.5);
                c.fill(x + 5 + look, y + 4, x + 8 + look, y + 8, red);
            }
            case "starving" -> { // a hunger bar, draining
                int left = 4 - (int) (t / 12) % 5;
                for (int i = 0; i < 4; i++) c.fill(x + i * 3, y + 4, x + i * 3 + 2, y + 8, i < left ? 0xFFB07A3A : dim);
            }
            case "unmended" -> { // a broken cross
                c.fill(x + 4, y + 1, x + 7, y + 5, red);
                c.fill(x + 4, y + 7, x + 7, y + 11, red);
                c.fill(x + 1, y + 4, x + 4, y + 7, red);
                c.fill(x + 7, y + 4, x + 10, y + 7, red);
            }
            case "sealed" -> { // a padlock
                Draw.outline(c, x + 3, y, 6, 6, red);
                c.fill(x + 1, y + 5, x + 11, y + 11, red);
                c.fill(x + 5, y + 7, x + 7, y + 9, 0xFF16121C);
            }
            default -> { // fangs
                c.fill(x + 1, y + 2, x + 11, y + 4, red);
                c.fill(x + 2, y + 4, x + 4, y + 9, 0xFFE8E0D0);
                c.fill(x + 8, y + 4, x + 10, y + 9, 0xFFE8E0D0);
            }
        }
    }
}
