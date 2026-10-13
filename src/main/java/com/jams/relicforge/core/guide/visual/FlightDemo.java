package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * How a winged Facsimile hunts, side on: it circles high over the smith, out of reach, then folds
 * its wings and dives, and climbs back up to circle again.
 */
public final class FlightDemo extends Anim {
    private static final int CIRCLE = 120, DIVE = 24, CLIMB = 46, ROUND = CIRCLE + DIVE + CLIMB;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), r = t % ROUND;
        int ground = y + h - 14, px = x + 120;
        // Mountains and ground.
        for (int i = 0; i < w; i += 2) {
            int mh = (int) (18 + 12 * Math.sin(i * 0.05) + 8 * Math.sin(i * 0.13 + 1));
            c.fill(x + i, ground - mh, x + i + 2, ground, Draw.PAPER);
        }
        c.fill(x, ground, x + w, ground + 2, Draw.FRAME);
        Draw.player(c, px, ground, 24);
        double fx, fy, ang;
        String phase;
        int cy = y + 26;
        if (r < CIRCLE) {
            double a = r / CIRCLE * Math.PI * 4;
            fx = px + Math.cos(a) * 70;
            fy = cy + Math.sin(a) * 12;
            ang = Math.sin(a) > 0 ? 1 : -1;
            phase = "guide.relicforge.ui.fly.circle";
        } else if (r < CIRCLE + DIVE) {
            double f = (r - CIRCLE) / DIVE;
            fx = px + 70 - 66 * f;
            fy = cy + (ground - 22 - cy) * f * f;
            ang = -1;
            phase = "guide.relicforge.ui.fly.dive";
        } else {
            double f = (r - CIRCLE - DIVE) / CLIMB;
            fx = px + 4 - 74 * f;
            fy = ground - 22 - (ground - 22 - cy) * Math.sin(f * Math.PI / 2);
            ang = -1;
            phase = "guide.relicforge.ui.fly.climb";
        }
        // The flier: a body and wings, beating while it soars, folded in the dive.
        boolean diving = r >= CIRCLE && r < CIRCLE + DIVE;
        int bx = (int) fx, by = (int) fy;
        int dir = ang > 0 ? 1 : -1;
        c.fill(bx - 10, by - 3, bx + 10, by + 3, 0xFF8A7A90);
        c.fill(dir > 0 ? bx + 9 : bx - 14, by - 5, dir > 0 ? bx + 14 : bx - 9, by + 1, 0xFFB09080);
        c.fill(dir > 0 ? bx - 16 : bx + 10, by - 1, dir > 0 ? bx - 10 : bx + 16, by + 1, 0xFF6A5A70);
        int span = diving ? 6 : 28;
        double beat = diving ? 0 : Math.sin(t * 0.5) * 8;
        for (int s = -1; s <= 1; s += 2) {
            double tipX = bx + s * (3 + span / 2.0), tipY = by - 2 - beat - span / 4.0;
            Draw.line(c, bx + s * 2, by - 2, tipX, tipY, 0xFF4A3A50, 2);
            Draw.line(c, tipX, tipY, bx + s * 4, by + 2, 0x904A3A50, 2);
        }
        if (diving) {
            for (int k = 1; k < 5; k++) c.fill(bx + k * 4, by - k * 4, bx + k * 4 + 2, by - k * 4 + 1, Draw.alpha(Draw.WHITE, 0.5 - k * 0.1));
        }
        // The reach a sword has, drawn round the smith.
        Draw.dashedRing(c, px, ground - 12, 22, 22, 0x60E89A3C, 0);
        Draw.pill(c, phase, x + 6 + c.width(phase) / 2, y + 4, diving ? Draw.BAD : Draw.TEXT);
    }
}
