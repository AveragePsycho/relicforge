package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Strain crowns (guide pass 2026-10-27, Q4 A): the crown of spines a Hive shows over its Heart, one spine per strain
 * band ({@link SpineRules#BAND_FROM}), so its strength reads from a distance. Five Hearts, one per band; hover one (or
 * let the page pick) for what grows with it, in words, no numbers.
 */
public final class StrainCrowns extends Anim {
    private static final int EACH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        int bands = SpineRules.BAND_FROM.length, cw = (w - 8) / bands, ground = y + 74;
        BlightArt.ground(c, x + 2, x + w - 2, ground, ground + 6);
        int pick = (ticks / EACH) % bands;
        for (int b = 0; b < bands; b++) if (c.hovering(x + 4 + b * cw, y + 4, cw, ground - y + 4)) pick = b;
        for (int b = 0; b < bands; b++) {
            int cx = x + 4 + b * cw + cw / 2;
            boolean on = b == pick;
            BlightArt.heart(c, cx, ground, t + b * 7);
            crown(c, cx, ground - 22, b + 1, on, t);
            c.tip(x + 4 + b * cw, y + 4, cw, ground - y + 4, "guide.relicforge.ui.crown.spines", b + 1);
        }
        int ty = ground + 10;
        c.fill(x + 2, ty - 3, x + w - 2, y + h - 2, 0x60000000);
        c.text("guide.relicforge.ui.crown.spines", x + 8, ty, BlightArt.TEAL, pick + 1);
        c.paragraph("guide.relicforge.ui.crown." + (pick + 1), x + 8, ty + 11, w - 16, Draw.TEXT);
    }

    /** {@code n} spines splayed up and out of a hub at (cx, y), turning slowly, their tips flashing on the beat. */
    private static void crown(Canvas c, int cx, int y, int n, boolean on, float t) {
        double beat = Math.pow(Math.max(0, Math.sin(t * 0.12)), 6);
        int col = on ? BlightArt.TEAL : Draw.alpha(BlightArt.TEAL, 0.45);
        c.fill(cx - 6, y, cx + 6, y + 1, col);
        double len = 10 + n * 2.5;
        for (int i = 0; i < n; i++) {
            double a = t * 0.02 + i * Math.PI * 2 / n, sx = Math.cos(a);
            double fx = cx + sx * 6, tx = cx + sx * (6 + len * 0.45);
            int ty = (int) Math.round(y - len * (0.75 + 0.25 * Math.abs(Math.sin(a))));
            Draw.line(c, fx, y, tx, ty, col, 1);
            Draw.disc(c, tx, ty, on ? 1.6 + beat : 1.2, on ? Draw.lerp(BlightArt.TEAL, Draw.WHITE, 0.3 + 0.5 * beat) : col);
        }
    }
}
