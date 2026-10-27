package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.interstice.Plating;

/**
 * The Blight's road (guide pass 2026-10-27, Q5 A; expansion 4.5, {@link Plating}): plating creeps out along the Strands
 * from the Annex's own, as far as the world's Blight strain reaches, a day or so behind it. Each stretch carries
 * {@link Plating#KNOTS} lit knots; break them and it falls away clean, and stays clean for a while. The strain meter on
 * the left rises and falls, and the plating follows it.
 */
public final class PlatingDemo extends Anim {
    private static final int PERIOD = 360;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), ph = t % PERIOD;
        StrandArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        // The world's strain, rising then easing off.
        double strain = ph < 180 ? ph / 180.0 : 1 - (ph - 180) / 360.0;
        int mx = x + 10, my0 = y + 14, my1 = y + 104;
        c.fill(mx, my0, mx + 6, my1, Draw.TRACK);
        c.fill(mx, my1 - (int) ((my1 - my0) * strain), mx + 6, my1, Draw.alpha(StrandArt.KNOT, 0.8));
        c.tip(mx - 2, my0, 10, my1 - my0, "guide.relicforge.ui.plating.strain.tip");
        // Three Strands out from the Annex's road (left), each plated a little less far.
        int x0 = x + 30, x1 = x + w - 10, seg = (x1 - x0) / 3;
        for (int s = 0; s < 3; s++) {
            int sy = y + 22 + s * 32;
            StrandArt.strand(c, x0, x1, sy, 10);
            double reach = Math.max(0, Math.min(1, strain * 3 - s * 0.9));
            int end = x0 + (int) ((x1 - x0) * reach);
            // The middle stretch of the top Strand is cut clean late in the climb: a gap the plating goes round.
            boolean cleaned = s == 0 && ph > 120 && ph < 300;
            if (end > x0) {
                if (cleaned) {
                    StrandArt.plating(c, x0, Math.min(end, x0 + seg), sy, 10, t, x0 + 10, x0 + 34);
                    if (end > x0 + 2 * seg) StrandArt.plating(c, x0 + 2 * seg, end, sy, 10, t, x0 + 2 * seg + 10, x0 + 2 * seg + 34);
                    Draw.sparkle(c, x0 + seg + seg / 2, sy - 6, 2, StrandArt.BIND);
                    c.tip(x0 + seg, sy - 6, seg, 18, "guide.relicforge.ui.plating.clean.tip");
                } else {
                    int[] knots = new int[6];
                    for (int k = 0; k < 3; k++) {
                        knots[2 * k] = x0 + k * seg + 10;
                        knots[2 * k + 1] = x0 + k * seg + 34;
                    }
                    StrandArt.plating(c, x0, end, sy, 10, t, knots);
                }
                c.tip(x0, sy - 8, Math.max(1, end - x0), 20, "guide.relicforge.ui.plating.plate.tip");
            }
        }
        c.text("guide.relicforge.ui.plating.road", x0, y + h - 12, Draw.MUTED);
    }
}
