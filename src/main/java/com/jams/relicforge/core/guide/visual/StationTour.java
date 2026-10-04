package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The five stations side by side. A hand clicks each in turn, empty, and the station answers with
 * what it does: the same thing the game prints when you use one with nothing in hand.
 */
public final class StationTour extends Anim {
    private static final int EACH = 60;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int n = 5, sw = 48, x0 = x + (w - n * sw) / 2, iy = y + 58;
        int which = (int) (t / EACH) % n;
        float into = t % EACH;
        for (int i = 0; i < n; i++) {
            int sx = x0 + i * sw + sw / 2;
            boolean on = i == which;
            Draw.disc(c, sx, iy + 30, 14, Draw.alpha(on ? Draw.EMBER : 0xFF5B4A7A, on ? 0.35 : 0.2));
            c.icon(Icon.block(WorkshopMap.STATIONS[i], "").note("guide.relicforge.ui.does." + WorkshopMap.STEPS[i]), sx - 16, iy, 2);
            Draw.centred(c, "guide.relicforge.ui.step." + WorkshopMap.STEPS[i], sx, iy + 38, on ? Draw.EMBER : Draw.MUTED);
        }
        int sx = x0 + which * sw + sw / 2;
        // The hand comes down onto the block and clicks.
        boolean click = into > 14 && into < 20;
        int hy = iy + 4 + (int) Math.max(0, 14 - into) * 2;
        Draw.cursor(c, sx + 4, hy + 12, click);
        // Its answer, in a speech box over the row.
        if (into > 18) {
            float a = Math.min(1, (into - 18) / 6f);
            String key = "guide.relicforge.ui.does." + WorkshopMap.STEPS[which];
            int tw = c.width(key) + 10, bx = Math.max(x + 2, Math.min(x + w - 2 - tw, sx - tw / 2)), by = y + 18;
            c.fill(bx, by, bx + tw, by + 16, Draw.alpha(0xF0100C16, a));
            Draw.outline(c, bx, by, tw, 16, Draw.alpha(Draw.EMBER, a));
            c.fill(sx - 2, by + 16, sx + 3, by + 19, Draw.alpha(Draw.EMBER, a));
            if (a > 0.5f) c.text(key, bx + 5, by + 4, Draw.TEXT);
        }
        c.text("guide.relicforge.ui.empty_hand", x + 4, y + 4, Draw.MUTED);
    }
}
