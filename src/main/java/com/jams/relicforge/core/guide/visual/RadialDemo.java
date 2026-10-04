package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The radial menu: the relics bound in the Spatial Core in a ring, the pointer sweeping to one,
 * which lights and is picked; then a cast flies off from the player.
 */
public final class RadialDemo extends Anim {
    private static final String[] RANKS = {"rare", "common", "fabled", "uncommon", "rare", "mythic"};
    private static final int EACH = 70;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int n = RANKS.length, cx = x + 72, cy = y + 62, r = 40;
        int pick = ((int) (t / EACH) * 2 + 1) % n;
        float into = t % EACH;
        Draw.disc(c, cx, cy, r + 14, 0x70000000);
        Draw.ring(c, cx, cy, r + 14, 0xFF5B4A7A, 1);
        float aim = into < 20 ? into / 20f : 1;
        double a = -Math.PI / 2 + pick * Math.PI * 2 / n;
        int px = cx + (int) (Math.cos(a) * r * aim), py = cy + (int) (Math.sin(a) * r * aim);
        for (int i = 0; i < n; i++) {
            double ai = -Math.PI / 2 + i * Math.PI * 2 / n;
            int ix = cx + (int) (Math.cos(ai) * r), iy = cy + (int) (Math.sin(ai) * r);
            boolean on = i == pick && aim >= 1;
            Draw.disc(c, ix, iy, on ? 12 : 10, on ? Draw.alpha(Draw.rank(RANKS[i]), 0.45) : 0x60241E2E);
            c.icon(Icon.relic(RANKS[i]), ix - 8, iy - 8, 1);
        }
        Draw.line(c, cx, cy, px, py, 0x80FFFFFF, 1);
        Draw.cursor(c, px + 3, py + 3, into > 24 && into < 30);
        // The pick, cast.
        int sx = x + 160, sy = y + 96;
        Draw.player(c, sx, sy, 32);
        if (into > 30) {
            float f = (into - 30) / 30f;
            int bx = sx + 8 + (int) (f * 56), by = sy - 20 - (int) (Math.sin(f * Math.PI) * 10);
            int col = Draw.rank(RANKS[pick]);
            for (int k = 0; k < 6; k++) c.fill(bx - k * 4, by + (k % 2), bx - k * 4 + 3, by + 3 + (k % 2), Draw.alpha(col, 1 - k / 6.0));
            Draw.disc(c, bx + 2, by + 1, 3, col);
        }
        c.text("guide.relicforge.ui.radial", x + w - 4 - c.width("guide.relicforge.ui.radial"), y + 4, Draw.MUTED);
        c.text("guide.relicforge.ui.cast", sx - 10, y + h - 14, Draw.MUTED);
    }
}
