package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.AnvilArt;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/** The first page: the anvil, struck over and over, the five ranks of relic, and how to turn pages. */
public final class Cover extends Anim {
    private final AnvilArt art = new AnvilArt();

    @Override
    public void tick() {
        super.tick();
        art.tick();
        if (ticks % 30 == 12) art.strike(ticks % 90 == 12 ? 1f : 0.5f);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        art.draw(c, x + w / 2 - AnvilArt.W, y + 50, 2, t, Draw.heat(0.8) & 0xFFFFFF, true);
        // The five ranks, bobbing in turn.
        int n = Draw.RANKS.length, gap = 30, x0 = x + w / 2 - (n - 1) * gap / 2;
        for (int i = 0; i < n; i++) {
            int bob = (int) Math.round(Math.sin(t * 0.12 - i * 0.9) * 2);
            int ix = x0 + i * gap - 8, iy = y + 78 + bob;
            Draw.disc(c, ix + 8, y + 95, 6, Draw.alpha(Draw.rank(i), 0.25));
            c.icon(Icon.relic(Draw.RANKS[i]).note("rarity.relicforge." + Draw.RANKS[i]), ix, iy, 1);
        }
        // How to turn pages.
        int ky = y + h - 16, kx = x + 4;
        kx += Draw.key(c, "=<", kx, ky, ticks % 80 < 6) + 2;
        kx += Draw.key(c, "=>", kx, ky, ticks % 80 >= 40 && ticks % 80 < 46) + 4;
        c.text("guide.relicforge.ui.turn", kx, ky + 3, Draw.MUTED);
    }
}
