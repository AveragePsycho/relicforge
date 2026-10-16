package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * What an emblem is (Emblems step 5): relics that serve one purpose drift into a medallion, which takes one core slot
 * for all of them; beside it the six purposes, each in its colour with what its resonance adds (hover for what fits).
 */
public final class EmblemPurposes extends Anim {
    /** The purposes as the shipped data has them (relicforge/purpose/*.json), in their order. */
    static final String[] IDS = {"assault", "dominion", "bulwark", "passage", "insight", "host"};
    static final int[] COLOURS = {0xC8463C, 0x8A55C8, 0x4C8FD0, 0x52B86A, 0xE0B848, 0xC87A3C};
    private static final String[] RANKS = {"rare", "fabled", "uncommon", "mythic"};
    private static final int EACH = 36;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cycle = (int) (t / (EACH * RANKS.length)), into = (int) (t % (EACH * RANKS.length));
        int purpose = cycle % IDS.length, rgb = COLOURS[purpose];
        // The medallion, its ring lighting as members join.
        int mx = x + 64, my = y + 52, joined = Math.min(RANKS.length, into / EACH);
        double light = joined / (double) RANKS.length;
        Draw.disc(c, mx, my, 27, Draw.alpha(0xFF000000 | rgb, 0.10 + 0.20 * light));
        Draw.ring(c, mx, my, 25, Draw.alpha(0xFF000000 | rgb, 0.35 + 0.65 * light), 2);
        c.icon(Icon.of("emblem"), mx - 20, my - 20, 2.5f);
        // Its relics waiting to the left, flying in one by one.
        for (int i = 0; i < RANKS.length; i++) {
            int sx = x + 6, sy = y + 8 + i * 26;
            float f = Math.max(0, Math.min(1, (t % (EACH * RANKS.length) - i * EACH) / (EACH * 0.6f)));
            if (i < joined) continue;
            int ix = Math.round(sx + (mx - 8 - sx) * f), iy = Math.round(sy + (my - 8 - sy) * f);
            c.icon(Icon.relic(RANKS[i]), ix, iy, 1);
        }
        for (int k = 0; k < joined; k++) {
            double a = Math.PI * 2 * k / 6 - Math.PI / 2;
            Draw.disc(c, mx + Math.cos(a) * 30, my + Math.sin(a) * 30, 2, 0xFF000000 | Draw.rank(RANKS[k]));
        }
        Draw.centred(c, "purpose.relicforge." + IDS[purpose], mx, y + h - 22, 0xFF000000 | rgb);
        Draw.centred(c, "guide.relicforge.ui.emblem.one_slot", mx, y + h - 11, Draw.MUTED);
        // The six purposes.
        int gx = x + 124, cw = 61, ch = 38;
        for (int i = 0; i < IDS.length; i++) {
            int cx = gx + (i % 2) * cw, cy = y + 4 + (i / 2) * ch;
            boolean on = i == purpose;
            Draw.box(c, cx, cy, cw - 3, ch - 4, on ? Draw.lerp(Draw.PAPER, 0xFF000000 | COLOURS[i], 0.3) : Draw.PAPER, on ? 0xFF000000 | COLOURS[i] : Draw.EDGE);
            Draw.disc(c, cx + 8, cy + 9, 4, 0xFF000000 | COLOURS[i]);
            c.text("purpose.relicforge." + IDS[i], cx + 15, cy + 5, 0xFF000000 | COLOURS[i]);
            c.text("guide.relicforge.ui.emblem.res." + IDS[i], cx + 4, cy + 19, on ? Draw.TEXT : Draw.MUTED);
            c.tip(cx, cy, cw - 3, ch - 4, "guide.relicforge.ui.hint.purpose." + IDS[i]);
        }
    }
}
