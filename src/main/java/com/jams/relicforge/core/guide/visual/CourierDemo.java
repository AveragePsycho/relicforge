package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Couriers (guide pass 2026-10-27, Q5 A; mid-game C1', step 6): on a Convergence's day, small Annex Constructs carry
 * food along under its filaments, and along the Annex's own Strand, to where its Hegemon will rise. Food walked in makes
 * the Hegemon stronger; each one broken weakens it, and everyone who struck it gets a Kernel shard of their own.
 */
public final class CourierDemo extends Anim {
    private static final int PERIOD = 220;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), ph = t % PERIOD;
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        int ground = y + 88;
        BlightArt.ground(c, x + 2, x + w - 2, ground, y + h - 2);
        // The filament overhead, a pulse running along it towards the Spire's site (right).
        for (int i = 0; i < w - 20; i += 2) {
            double f = i / (double) (w - 20);
            int px = x + 10 + i, py = (int) (y + 30 - Math.sin(f * Math.PI) * 18);
            boolean pulse = ((int) (t * 0.8f) - i / 2) % 14 == 0;
            c.fill(px, py, px + 2, py + 1, pulse ? Draw.WHITE : Draw.alpha(BlightArt.TEAL, 0.7));
        }
        c.tip(x + 10, y + 10, w - 20, 24, "guide.relicforge.ui.courier.filament.tip");
        // The site: a Crucible's glow waiting under the ground.
        int sx = x + w - 26;
        Draw.disc(c, sx, ground + 6, 7 + Math.sin(t * 0.1), Draw.alpha(BlightArt.ICHOR, 0.5));
        c.tip(sx - 10, ground - 4, 20, 16, "guide.relicforge.ui.courier.site.tip");
        // Two Couriers walking right with their loads; the second is struck and breaks.
        for (int k = 0; k < 2; k++) {
            double f = ((ph / PERIOD) + k * 0.45) % 1;
            int cx = (int) (x + 20 + (sx - 30 - x) * f);
            boolean broken = k == 1 && f > 0.55;
            if (broken) {
                double age = Math.min(1, (f - 0.55) / 0.15);
                for (int s = 0; s < 5; s++) c.fill(cx - 8 + s * 4, ground - 3 - (int) (age * (s % 3) * 4), cx - 6 + s * 4, ground - 1, BlightArt.CHITIN);
                if (age < 1) Draw.sparkle(c, cx, ground - 14, 3, Draw.WARN);
                else c.icon(com.jams.relicforge.core.guide.Icon.of("hegemon_kernel_shard"), cx - 8, ground - 22, 1);
                continue;
            }
            courier(c, cx, ground, t + k * 11);
            c.tip(cx - 9, ground - 20, 18, 20, "guide.relicforge.ui.courier.tip");
        }
        Draw.player(c, x + 150, ground, 22);
    }

    /** A Courier: a low chitin walker on four legs, a lit load on its back. */
    private static void courier(Canvas c, int x, int ground, float t) {
        int step = (int) Math.round(Math.sin(t * 0.4) * 2);
        c.fill(x - 8, ground - 14, x + 8, ground - 8, BlightArt.CHITIN);
        c.fill(x - 8, ground - 14, x + 8, ground - 13, BlightArt.SHEEN);
        c.fill(x - 5, ground - 19, x + 5, ground - 14, BlightArt.RESIN);
        for (int l = 0; l < 4; l++) {
            int lx = x - 7 + l * 5 + ((l & 1) == 0 ? step : -step);
            c.fill(lx, ground - 8, lx + 1, ground, BlightArt.CHITIN);
        }
        c.fill(x + 7, ground - 12, x + 9, ground - 10, BlightArt.TEAL);
    }
}
