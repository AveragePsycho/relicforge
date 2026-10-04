package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A finned Facsimile's grab, in a strip of water: it comes in fast, takes hold of the swimmer and
 * drags them down, their breath bubbling away, until they hurt it enough and it lets go.
 */
public final class DragDemo extends Anim {
    private static final int ROUND = 150;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), r = t % ROUND;
        c.fill(x, y, x + w, y + h, 0xFF14243A);
        c.fill(x, y, x + w, y + 1, 0x80BDEBFF);
        int px = x + w / 2 - 20;
        double sink = r < 50 ? 0 : r < 100 ? (r - 50) / 50.0 : Math.max(0, 1 - (r - 100) / 30.0);
        int py = y + 18 + (int) (sink * (h - 28));
        // The swimmer, lying along the water.
        c.fill(px - 8, py - 2, px + 6, py + 2, 0xFF3FA9B5);
        c.fill(px + 6, py - 3, px + 10, py + 2, 0xFFC69680);
        c.fill(px - 14, py - 1, px - 8, py + 1, 0xFF3A3A8A);
        // The fish: in from the right, then latched on.
        int fx = r < 50 ? x + w - 20 - (int) ((w - 20 - (px - x) - 24) * Math.min(1, r / 40.0)) : px + 24;
        if (r >= 100) fx = px + 24 + (int) ((r - 100) * 3);
        int fy = r < 100 ? py : Math.min(y + h - 8, py + (int) ((r - 100) * 0.6));
        if (fx + 18 < x + w) Silhouette.fish(c, fx, fy, 34, 0xFF56606E, t, 2);
        if (r >= 50 && r < 100) {
            for (int k = 0; k < 3; k++) {
                float ph = (t * 0.6f + k * 5) % 15;
                c.fill(px + 8, (int) (py - 5 - ph), px + 10, (int) (py - 3 - ph), Draw.alpha(0xFFE8F4FF, 1 - ph / 15));
            }
            Draw.pill(c, "guide.relicforge.ui.drag.grab", x + 34, y + 4, Draw.BAD);
        }
        if (r >= 92 && r < 100) c.fill(px + 14, py - 4, px + 20, py + 4, Draw.WHITE);
        if (r >= 100 && r < 130) Draw.pill(c, "guide.relicforge.ui.drag.free", x + w - 50, y + 4, Draw.GOOD);
    }
}
