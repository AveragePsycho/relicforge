package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.rank.Twins;

/**
 * Two things only high ranks do. Left: awakening, a Fabled relic levelling to the top and its signature
 * flaring stronger. Right: twin relics, a bonded pair on a thread; one casts and the other echoes it, then two
 * bearers share a blow.
 */
public final class TwinDemo extends Anim {
    private static final int PERIOD = 160, FABLED = Draw.rank(3);

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), p = t % PERIOD;
        int half = (w - 6) / 2;
        awaken(c, x + 2, y + 2, half, h - 4, p, t);
        twins(c, x + 4 + half, y + 2, half, h - 4, p, t);
    }

    private static void awaken(Canvas c, int x, int y, int w, int h, float p, float t) {
        c.fill(x, y, x + w, y + h, 0x18FFFFFF);
        c.text("guide.relicforge.ui.awaken.title", x + 4, y + 4, Draw.EMBER);
        int max = RankRules.AWAKEN_LEVEL, level = Math.min(max, max - 3 + (int) (p / 25));
        boolean awake = level >= max;
        int ix = x + w / 2 - 16, iy = y + 22;
        if (awake) {
            double glow = 0.5 + 0.3 * Math.sin(t * 0.25);
            for (int r = 18; r < 24; r += 2) Draw.ring(c, ix + 16, iy + 16, r + Math.sin(t * 0.2), Draw.alpha(0xFFFFAA00, glow * (1 - (r - 18) / 8.0)), 1);
        }
        c.icon(Icon.relic("fabled"), ix, iy, 2);
        int by = iy + 40;
        Draw.bar(c, x + 8, by, w - 16, 4, level / (double) max, awake ? 0xFFFFAA00 : FABLED);
        Draw.centred(c, "guide.relicforge.ui.awaken.level", x + w / 2, by + 8, awake ? 0xFFFFAA00 : Draw.TEXT, String.valueOf(level));
        if (awake) {
            String sig = "x" + RankRules.AWAKEN_SIGNATURE;
            Draw.centred(c, "guide.relicforge.ui.awaken.signature", x + w / 2, by + 22, Draw.GOOD, sig);
            Draw.centred(c, "guide.relicforge.ui.awaken.burnout", x + w / 2, by + 33, Draw.GOOD);
        }
        c.tip(x, y, w, h, "tooltip.relicforge.awakened_explain", Math.round((RankRules.AWAKEN_SIGNATURE - 1) * 100) + "%");
    }

    private static void twins(Canvas c, int x, int y, int w, int h, float p, float t) {
        c.fill(x, y, x + w, y + h, 0x18FFFFFF);
        c.text("guide.relicforge.ui.twins.title", x + 4, y + 4, Draw.EMBER);
        boolean shared = p >= PERIOD / 2f;
        int ax = x + 14, bx = x + w - 30, iy = y + 26;
        // The thread between them, sagging, with a pulse running along it.
        int steps = 24;
        for (int i = 0; i <= steps; i++) {
            double f = i / (double) steps;
            int lx = (int) (ax + 16 + (bx - ax - 16) * f), ly = (int) (iy + 8 + Math.sin(f * Math.PI) * 6);
            double pulse = Math.abs(f - ((t * 0.03) % 1));
            c.fill(lx, ly, lx + 1, ly + 1, pulse < 0.08 ? Draw.WHITE : Draw.alpha(0xFFFF55FF, 0.7));
        }
        if (!shared) {
            // One casts; a moment later the other echoes it.
            float k = p / (PERIOD / 2f);
            c.icon(Icon.relic("fabled"), ax, iy, 1);
            c.icon(Icon.relic("fabled"), bx, iy, 1);
            if (k > 0.15 && k < 0.45) Draw.ring(c, ax + 8, iy + 8, 4 + (k - 0.15) * 50, Draw.alpha(FABLED, 1 - (k - 0.15) / 0.3), 1);
            if (k > 0.35 && k < 0.65) Draw.ring(c, bx + 8, iy + 8, 4 + (k - 0.35) * 40, Draw.alpha(FABLED, 0.7 * (1 - (k - 0.35) / 0.3)), 1);
            if (k > 0.35) Draw.centred(c, "guide.relicforge.ui.twins.echo", bx + 8, iy + 22, Draw.TEXT, Math.round(Twins.ECHO_POWER * 100) + "%");
            Draw.centred(c, "guide.relicforge.ui.twins.one_core", x + w / 2, y + h - 12, Draw.MUTED);
        } else {
            // Two bearers: a blow on one is half carried by the other.
            float k = (p - PERIOD / 2f) / (PERIOD / 2f);
            Draw.player(c, ax + 8, iy + 34, 24);
            Draw.player(c, bx + 8, iy + 34, 24);
            boolean hit = k > 0.2 && k < 0.45;
            if (hit) {
                c.fill(ax + 4, iy + 8, ax + 12, iy + 10, Draw.BAD);
                c.fill(bx + 4, iy + 8, bx + 12, iy + 10, Draw.BAD);
                Draw.centred(c, "=½", ax + 8, iy - 4, Draw.BAD);
                Draw.centred(c, "=½", bx + 8, iy - 4, Draw.BAD);
            }
            Draw.centred(c, "guide.relicforge.ui.twins.two_cores", x + w / 2, y + h - 12, Draw.MUTED);
        }
        c.tip(x, y, w, h, "tooltip.relicforge.twin_hint");
    }
}
