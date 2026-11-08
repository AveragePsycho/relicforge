package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.LatheGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Lathe (minigame visual pass): the blank spins between the headstock and the tailstock, its grain rolling over and
 * shaded round like a turned spindle, the drive pulley's spokes blurring as it speeds up. The pencil marks of the
 * shape it should take run along it. The chisel rests on the tool rest and reaches up to where it's aimed; pressed into
 * the turning wood it peels curling shavings off. A catch jolts the chisel back with a crack.
 */
public final class LatheView {
    public static final double SCALE = 40;
    private final Particles fx;
    private final Spring reach = Spring.snappy(0), slide = Spring.snappy(0), kick = new Spring(0, 0.4, 0.5);
    private double turn, lastTurn;
    private int lastCatches;
    private boolean set;

    public LatheView(long seed) {
        fx = new Particles(seed);
    }

    public static int lx(int[] s) {
        return s[0] + 22;
    }

    public static int lw(int[] s) {
        return s[2] - 44;
    }

    public static int cy(int[] s) {
        return s[1] + 78;
    }

    public void tick(LatheGame g, int column, int aim, boolean press, int[] s) {
        lastTurn = turn;
        turn += g.spin() * 0.8;
        double cw = lw(s) / (double) LatheGame.COLUMNS;
        double x = lx(s) + (column + 0.5) * cw, r = LatheGame.aimRadius(aim) * SCALE;
        if (!set) {
            slide.set(x);
            reach.set(r);
            set = true;
        }
        slide.to(x).tick();
        reach.to(r).tick();
        kick.to(0).tick();
        if (g.catches() > lastCatches) {
            kick.pos = 1;
            fx.chips(x, cy(s) + r, 0xFFB08850, 6, 1.6);
        }
        lastCatches = g.catches();
        fx.floor = s[1] + s[3] - 10;
        if (press && g.spin() > 0.05 && g.radius(column) * SCALE > r - 1) {
            // Shavings: curls of the wood's own colour flung off down the turn.
            fx.chips(x, cy(s) + g.radius(column) * SCALE, 0xFFD8B880, 1 + (int) (g.spin() * 2), 1 + g.spin());
            if (fx.rand() < 0.4) fx.dust(x - 3, cy(s) + r, 6, 0xFFC8A870, 1);
        }
        fx.tick();
    }

    public void draw(Canvas c, int[] s, LatheGame g, LatheGame.Chisel chisel, float partial, float time) {
        int lx = lx(s), lw = lw(s), cy = cy(s);
        double cw = lw / (double) LatheGame.COLUMNS;
        double t = lastTurn + (turn - lastTurn) * partial;
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.OAK, s[0], s[1], s[2], s[3], 101);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.4, s[0] + s[2] / 2.0, s[1], 160, 0x30FFF0D0);
            // The bed: two iron rails under the work.
            c.fill(lx - 18, cy + 50, lx + lw + 18, cy + 58, 0xFF2E3036);
            c.fill(lx - 18, cy + 50, lx + lw + 18, cy + 51, 0xFF6A6E76);
            // Headstock with its pulley, tailstock with its centre.
            Px.raised(c, lx - 20, cy - 56, 16, 106, 0xFF4A4E56);
            Px.disc(c, lx - 12, cy - 50, 12, 0xFF2A2C30);
            Px.disc(c, lx - 12, cy - 50, 10, 0xFF6A4A2A);
            Px.annulus(c, lx - 12, cy - 50, 9, 10, 0xFF8A6A42);
            for (int k = 0; k < 4; k++) {
                double a = t * 0.6 + k * Math.PI / 2;
                if (g.spin() > 0.6) Px.arc(c, lx - 12, cy - 50, 2, 9, a, a + 0.6, 0x60302010);
                else Px.bar(c, lx - 12, cy - 50, a, 0, 9, 1, 0xFF3A2614);
            }
            Px.disc(c, lx - 12, cy - 50, 2, ForgeKit.BRASS);
            // The drive spur biting the blank's end.
            Px.poly(c, new double[] {lx - 4, lx - 4, lx + 2}, new double[] {cy - 3, cy + 3, cy}, 0xFFB8BCC4);
            Px.raised(c, lx + lw + 4, cy - 12, 12, 62, 0xFF4A4E56);
            Px.poly(c, new double[] {lx + lw + 4, lx + lw + 4, lx + lw - 2}, new double[] {cy - 3, cy + 3, cy}, 0xFFB8BCC4);
            drawBlank(c, g, lx, cy, cw, t);
            drawChisel(c, s, chisel, partial);
            fx.draw(c, partial);
            // Spin, time, match.
            Gauges.dial(c, s[0] + s[2] - 20, s[1] + 18, 12, Math.PI * 0.75, Math.PI * 2.25, Math.min(1, g.spin()),
                    new double[][] {{0, 0.3, 0xFF5A2A1A}, {0.3, 1, 0xFF3A6A3A}});
            int rx = s[0] + 70, ry = s[1] + s[3] - 10, rw = s[2] - 150;
            Gauges.rail(c, rx, ry, rw, 4);
            c.fill(rx, ry + 1, rx + (int) Math.round(rw * (1 - g.ticks() / (double) LatheGame.MAX_TICKS)), ry + 3, 0x80E8D8A0);
            Gauges.plate(c, "=" + Math.round(g.match() * 100) + "%", s[0] + 28, s[1] + s[3] - 16, ForgeKit.GOOD);
        });
    }

    /** The spinning blank: rings of grain that roll, a highlight along its top, the pencil marks. */
    private void drawBlank(Canvas c, LatheGame g, int lx, int cy, double cw, double t) {
        for (int col = 0; col < LatheGame.COLUMNS; col++) {
            int x0 = lx + (int) Math.round(col * cw), x1 = lx + (int) Math.round((col + 1) * cw);
            int h = (int) Math.round(g.radius(col) * SCALE);
            if (h <= 0) continue;
            c.fill(x0, cy - h - 1, x1, cy + h + 1, 0xFF2A1A0C);
            for (int y = -h; y < h; y++) {
                // A turned surface: lit near the top, dark toward the bottom; grain streaks rolling down with the turn.
                double v = y / (double) h;
                double shade = Math.max(0, Math.cos((v + 0.3) * 1.25));
                double grain = Math.sin((Math.asin(Math.max(-1, Math.min(1, v))) * 3 + t * 0.9) * 2.2);
                int col2 = Px.mix(0xFF5A3A1E, 0xFFE8C890, Math.min(1, shade * 0.95 + (grain > 0.7 ? 0.12 : 0)));
                if (Math.abs(v + 0.45) < 0.06) col2 = Px.mix(col2, 0xFFFFF0D0, 0.5);
                c.fill(x0, cy + y, x1, cy + y + 1, col2);
            }
            int tg = (int) Math.round(g.target(col) * SCALE);
            if (col % 2 == 0) {
                c.fill(x0, cy - tg, x1, cy - tg + 1, 0xC0302826);
                c.fill(x0, cy + tg, x1, cy + tg + 1, 0xC0302826);
            }
        }
    }

    /** The chisel on its rest, reaching up into the work. */
    private void drawChisel(Canvas c, int[] s, LatheGame.Chisel chisel, float partial) {
        int cy = cy(s);
        double x = slide.at(partial), r = reach.at(partial) + kick.at(partial) * 8;
        // The tool rest: a T bar under the work.
        c.fill(lx(s) - 4, cy + 44, lx(s) + lw(s) + 4, cy + 47, 0xFF5A5E66);
        c.fill(lx(s) - 4, cy + 44, lx(s) + lw(s) + 4, cy + 45, 0xFF9A9EA6);
        double tipY = cy + r;
        int half = chisel == LatheGame.Chisel.PARTING ? 1 : chisel == LatheGame.Chisel.SCRAPER ? 4 : 2;
        // The blade up from the rest, the handle angling down off the bench.
        Px.bar(c, x, tipY, Math.PI / 2, 0, cy + 46 - tipY, half + 1, 0xFF101114);
        Px.bar(c, x, tipY, Math.PI / 2, 0, cy + 46 - tipY, half, 0xFFC8CCD4);
        Px.bar(c, x, tipY, Math.PI / 2, 0, cy + 46 - tipY, -half, -half + 1, 0xFFF0F2F6);
        if (chisel == LatheGame.Chisel.GOUGE) Px.ellipse(c, x, tipY, half, 1.2, 0xFF8A8E96);
        if (chisel == LatheGame.Chisel.SKEW) Px.poly(c, new double[] {x - half, x + half + 2, x + half}, new double[] {tipY + 2, tipY - 1, tipY + 3}, 0xFFE0E4EA);
        Px.bar(c, x, cy + 46, Math.PI / 2 + 0.25, 0, 40, 2.5, 0xFF5A3A22);
        Px.bar(c, x, cy + 46, Math.PI / 2 + 0.25, 0, 3, 3, ForgeKit.BRASS);
    }
}
