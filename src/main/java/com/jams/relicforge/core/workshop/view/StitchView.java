package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.StitchGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Stitching Frame (minigame visual pass): a hide laced into its oak frame, its punched holes along the seam line.
 * The awl drives the needle through on the frame's tick (a peg that lights on the beat); the thread then pulls up out of
 * the hide like a real line, sagging as a curve until it's drawn taut. Sewn stitches lie as they were made: straight
 * on the beat, crooked off it, slack ones looping, overdrawn ones puckering the leather either side.
 */
public final class StitchView {
    private final Particles fx;
    private final Spring needle = Spring.snappy(0), flex = new Spring(0, 0.25, 0.7);
    private int flashAge = 99;
    private boolean flashGood;

    public StitchView(long seed) {
        fx = new Particles(seed);
    }

    public static int[] hide(int[] s) {
        return new int[] {s[0] + 22, s[1] + 22, s[2] - 44, 108};
    }

    public void drove(boolean good, double x, double y) {
        needle.pos = 1;
        flashAge = 0;
        flashGood = good;
        fx.dust(x - 2, y, 4, 0xFF5A3A22, 3);
        if (!good) fx.chips(x, y, 0xFF8A5A34, 2, 0.6);
    }

    public void pulled(double tension) {
        flex.kick(tension > 1 ? 0.6 : 0.3);
    }

    public void tick(int[] s) {
        needle.to(0).tick();
        flex.to(0).tick();
        flashAge++;
        fx.floor = s[1] + s[3] - 8;
        fx.tick();
    }

    private static int threadColour(StitchGame g) {
        return g.thread() == StitchGame.Thread.SILK ? 0xFFF4F0FF : g.thread() == StitchGame.Thread.WAXED ? 0xFFD8C890 : 0xFFE8E0C8;
    }

    private double handX = Double.NaN, handY;

    /** rf799: where the hand has the thread's end (the mouse), or NaN for none: the thread runs from the hole to it. */
    public void hand(double x, double y) {
        handX = x;
        handY = y;
    }

    /** {@code pull} 0..1.5 how far the thread is drawn up (negative when not pulling). */
    public void draw(Canvas c, int[] s, StitchGame g, int t, double pull, float partial, float time) {
        int[] h = hide(s);
        int fx0 = h[0], fy = h[1], fw = h[2], fh = h[3], sy = fy + fh / 2;
        double gap = fw / (double) (g.holes() + 1);
        int thread = threadColour(g);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.DARK_OAK, s[0], s[1], s[2], s[3], 111);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.3, s[0] + s[2] / 2.0, s[1] + 20, 150, 0x30FFF0D0);
            // The frame: four oak bars with pegged corners.
            c.fill(fx0 - 9, fy - 9, fx0 + fw + 9, fy + fh + 9, 0xFF1A120C);
            Surfaces.planks(c, fx0 - 8, fy - 8, fw + 16, fh + 16, 3, 0xFF8A6A42, 0xFF3A2614);
            // The hide, laced to the frame: a tan field, its edge darker, laces to the bars.
            c.fill(fx0, fy, fx0 + fw, fy + fh, 0xFF8A5A34);
            for (int k = 0; k < 120; k++) {
                int x = fx0 + (Px.hash(k, 1, 3) & 0x7FFF) % fw, y = fy + (Px.hash(k, 2, 3) & 0x7FFF) % fh;
                c.fill(x, y, x + 1, y + 1, (k & 1) == 0 ? 0xFF7A4A28 : 0xFF9A6A40);
            }
            Px.vignette(c, fx0, fy, fw, fh, 6, 120);
            for (int x = fx0 + 6; x < fx0 + fw - 4; x += 14) {
                Px.capsule(c, x, fy - 6, x + 3, fy + 2, 0.6, 0xFFD8C8A0);
                Px.capsule(c, x, fy + fh + 6, x + 3, fy + fh - 2, 0.6, 0xFFD8C8A0);
            }
            // The seam's chalk line.
            for (int x = fx0 + 4; x < fx0 + fw - 4; x += 4) c.fill(x, sy, x + 2, sy + 1, 0x40FFFFFF);
            for (int i = 0; i < g.holes(); i++) {
                int hx = fx0 + (int) Math.round((i + 1) * gap);
                Px.disc(c, hx, sy, 1.5, 0xFF2A1A10);
                if (i < g.hole()) {
                    int nx = fx0 + (int) Math.round((i + 2) * gap);
                    int skew = g.spacing(i) < 1 ? 4 : 0;
                    double tension = g.tension(i);
                    double sag = tension < 0.6 ? 6 * (0.6 - tension) / 0.6 + 2 : 0;
                    // A stitch: a curve that sags when slack; puckers either side when overdrawn.
                    for (int k = 0; k <= 12; k++) {
                        double u = k / 12.0;
                        double x = hx + (nx - hx) * u, y = sy + skew * (1 - 2 * u) + Math.sin(Math.PI * u) * sag;
                        c.fill((int) Math.round(x), (int) Math.round(y), (int) Math.round(x) + 1, (int) Math.round(y) + 1, thread);
                    }
                    if (tension > 1.15) {
                        c.fill(hx + 2, sy - 3, nx - 2, sy - 2, 0x60301808);
                        c.fill(hx + 2, sy + 2, nx - 2, sy + 3, 0x60301808);
                    }
                }
            }
            if (!g.done()) {
                int hx = fx0 + (int) Math.round((g.hole() + 1) * gap);
                // The thread up from the hole: a hanging curve drawn straight as it's pulled.
                if (pull >= 0) {
                    double taut = Math.min(1.5, pull);
                    double ex = hx + 34, ey = sy - 46 * Math.min(1, taut) - flex.at(partial) * 4;
                    if (!Double.isNaN(handX)) {
                        ex = handX;
                        ey = handY;
                    }
                    double slack = Math.max(0, StitchGame.TAUT - taut) * 22;
                    // The stitch on the hide: a loop of slack thread that closes as it's drawn, flat at taut; drawn
                    // past that the hide puckers round the hole.
                    double loop = Math.max(0, StitchGame.TAUT - taut) * 12;
                    if (loop > 0.6) Px.annulus(c, hx - loop - 1, sy, loop - 0.6, loop + 0.4, thread);
                    double pucker = Math.max(0, taut - StitchGame.TAUT - 0.06) * 14;
                    for (int k = 0; k < (int) pucker; k++) {
                        c.fill(hx - 5 - k * 2, sy - 3 - k, hx - 4 - k * 2, sy + 4 + k, 0x70301808);
                        c.fill(hx + 4 + k * 2, sy - 3 - k, hx + 5 + k * 2, sy + 4 + k, 0x70301808);
                    }
                    for (int k = 0; k <= 20; k++) {
                        double u = k / 20.0;
                        double x = hx + (ex - hx) * u, y = sy + (ey - sy) * u + Math.sin(Math.PI * u) * slack;
                        c.fill((int) Math.round(x), (int) Math.round(y), (int) Math.round(x) + 1, (int) Math.round(y) + 1, thread);
                    }
                }
                // The loom's tension guide: a brass mark where taut lies on the pull.
                if (g.frame.loom()) {
                    int ty = sy - (int) Math.round(46 * StitchGame.TAUT);
                    c.fill(hx + 30, ty, hx + 40, ty + 1, 0xA0FFD86B);
                }
                // The awl and needle over the next hole, dropping through when driven.
                double drop = g.driven() ? 0 : 8;
                double ny = sy - 6 - drop + needle.at(partial) * 6;
                int nc = flashAge < 6 ? (flashGood ? 0xFFFFD86B : ForgeKit.BAD) : 0xFFD0D4DC;
                Px.bar(c, hx, ny, -Math.PI / 2, 0, 16, 0.6, nc);
                Px.bar(c, hx, ny - 16, -Math.PI / 2, 0, 12, 2.5, 0xFF6A4628);
                Px.bar(c, hx, ny - 16, -Math.PI / 2, 0, 2, 3, ForgeKit.BRASS);
            }
            fx.draw(c, partial);
            // The frame's tick: a brass peg that lights on the beat.
            boolean on = g.onBeat(t);
            int px = s[0] + s[2] - 14, py = s[1] + 8;
            Px.disc(c, px, py, 5, ForgeKit.EDGE);
            Px.disc(c, px, py, 4, on ? 0xFFFFD86B : ForgeKit.BRASS_DARK);
            if (on) Px.glow(c, px, py, 10, 0x60FFD86B);
            int[] marks = new int[g.holes()];
            for (int i = 0; i < marks.length; i++) {
                marks[i] = i >= g.hole() ? 0 : g.spacing(i) >= 1 && g.tension(i) >= 0.6 && g.tension(i) <= 1.15 ? ForgeKit.GOOD : ForgeKit.WARN;
            }
            Gauges.tally(c, s[0] + 10, s[1] + s[3] - 16, marks, 8, 2);
        });
    }
}
