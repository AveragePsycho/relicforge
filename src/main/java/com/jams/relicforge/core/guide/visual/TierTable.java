package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * Crude, Tempered and Resonant side by side: the block in each tier's look, the highest rank it
 * makes, and its timing window drawn to scale with a marker sweeping through it.
 */
public final class TierTable extends Anim {
    private static final double[] WINDOW = {1, 1.25, 1.5};
    private static final int[] CAP = {1, 3, 4};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cw = w / 3;
        for (int i = 0; i < 3; i++) {
            int cx = x + i * cw + cw / 2;
            Draw.disc(c, cx, y + 40, 16, Draw.alpha(Draw.tier(i), 0.2));
            c.icon(Icon.block("forge_anvil", Draw.TIERS[i]), cx - 16, y + 12, 2);
            Draw.centred(c, "workshop.relicforge.tier." + Draw.TIERS[i], cx, y + 50, Draw.tier(i));
            c.text("guide.relicforge.ui.up_to", cx - c.width("guide.relicforge.ui.up_to") / 2, y + 64, Draw.MUTED);
            Draw.rankChip(c, CAP[i], cx, y + 76);
            // The window, to scale, with a sweeping marker.
            int bw = cw - 16, bx = cx - bw / 2, by = y + 98;
            c.fill(bx, by, bx + bw, by + 8, Draw.TRACK);
            int half = (int) Math.round(7 * WINDOW[i]);
            c.fill(cx - half, by, cx + half, by + 8, 0xA0B07A2E);
            c.fill(cx - half / 3, by, cx + half / 3, by + 8, 0xFFF2C14E);
            double s = (t * 0.06 + i * 0.7) % 2, p = s <= 1 ? s : 2 - s;
            int mx = bx + (int) (p * bw);
            c.fill(mx, by - 2, mx + 1, by + 10, Draw.WHITE);
            Draw.centred(c, "guide.relicforge.ui.window", cx, by + 12, Draw.MUTED, "×" + WINDOW[i]);
        }
    }
}
