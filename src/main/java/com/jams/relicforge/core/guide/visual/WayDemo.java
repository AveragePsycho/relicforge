package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Finding the way (rf314). Left, a Waymark relic: a sneak-cast drives the stake, then a cast rolls a ball of red
 * thread along the walking route to it, round the walls. Right, a Waygate relic: one gate here, its twin cast where
 * you want to come out, and a traveller stepping through.
 */
public final class WayDemo extends Anim {
    private static final int PERIOD = 200;
    private static final int[][] ROUTE = {{16, 92}, {50, 92}, {50, 58}, {96, 58}, {96, 30}, {130, 30}};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), p = (t % PERIOD) / PERIOD;
        Draw.centred(c, "relicforge.delivery.waymark", x + 74, y + 4, Draw.EMBER);
        c.tip(x, y + 2, 148, 12, "guide.relicforge.ui.way.waymark.tip");
        // Walls the thread has to go round.
        c.fill(x + 30, y + 66, x + 80, y + 74, Draw.FRAME);
        c.fill(x + 64, y + 38, x + 74, y + 66, Draw.FRAME);
        c.fill(x + 108, y + 40, x + 140, y + 48, Draw.FRAME);
        // The stake, driven first.
        int[] end = ROUTE[ROUTE.length - 1];
        boolean staked = p > 0.15f;
        Draw.player(c, x + ROUTE[0][0], y + ROUTE[0][1] + 8, p < 0.15f ? 18 : 24);
        if (p < 0.15f) Draw.key(c, "guide.relicforge.ui.sneak", x + 4, y + h - 18, true);
        if (staked) {
            c.fill(x + end[0], y + end[1] - 14, x + end[0] + 1, y + end[1] + 2, 0xFF8A6A40);
            c.fill(x + end[0] + 1, y + end[1] - 14, x + end[0] + 8, y + end[1] - 9, Draw.BAD);
            c.tip(x + end[0] - 2, y + end[1] - 14, 12, 16, "guide.relicforge.ui.way.stake");
        }
        // The thread, unrolling along the route.
        if (p > 0.25f) {
            double total = 0;
            for (int i = 1; i < ROUTE.length; i++) total += Math.abs(ROUTE[i][0] - ROUTE[i - 1][0]) + Math.abs(ROUTE[i][1] - ROUTE[i - 1][1]);
            double left = Math.min(1, (p - 0.25f) / 0.5f) * total;
            double bx = x + ROUTE[0][0], by = y + ROUTE[0][1];
            for (int i = 1; i < ROUTE.length && left > 0; i++) {
                double ax = x + ROUTE[i - 1][0], ay = y + ROUTE[i - 1][1], ex = x + ROUTE[i][0], ey = y + ROUTE[i][1];
                double seg = Math.abs(ex - ax) + Math.abs(ey - ay), f = Math.min(1, left / seg);
                bx = ax + (ex - ax) * f;
                by = ay + (ey - ay) * f;
                Draw.line(c, ax, ay, bx, by, 0xFFD03030, 1);
                left -= seg;
            }
            Draw.disc(c, bx, by, 2.5, 0xFFE04848);
        }
        // Waygates.
        int gx = x + 156;
        c.fill(gx - 4, y + 4, gx - 3, y + h - 4, Draw.FRAME);
        Draw.centred(c, "relicforge.delivery.waygate", gx + 44, y + 4, Draw.EMBER);
        c.tip(gx, y + 2, 92, 12, "guide.relicforge.ui.way.waygate.tip");
        int ga = gx + 18, gb = gx + 72, gy = y + 70;
        for (int g : new int[] {ga, gb}) {
            Draw.dashedRing(c, g, gy, 8, 16, 0xFFB76BFF, t * 0.6f);
            Draw.disc(c, g, gy, 5, Draw.alpha(0xFFB76BFF, 0.3 + 0.2 * Math.sin(t * 0.2)));
        }
        float q = (t % 80) / 80f;
        if (q < 0.45f) Draw.player(c, (int) (gx + 2 + q / 0.45f * 16), gy + 16, 24);
        else if (q > 0.55f) Draw.player(c, (int) (gb + (q - 0.55f) / 0.45f * 8), gy + 16, 24);
        Draw.line(c, ga + 10, gy - 20, gb - 10, gy - 20, Draw.alpha(0xFFB76BFF, 0.4), 1);
        Draw.centred(c, "guide.relicforge.ui.way.twins", gx + 44, y + h - 14, Draw.MUTED);
    }
}
