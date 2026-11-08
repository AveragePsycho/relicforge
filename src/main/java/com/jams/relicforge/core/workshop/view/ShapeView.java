package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.core.workshop.bench.BenchFrame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Liquid;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

import java.util.ArrayList;
import java.util.List;

/**
 * The anvil for a cast piece, seen from above (rf789, Jams 2026-11-08: free blows that spread the metal to fill the
 * shape). The anvil's face fills the middle of the bench; the cast lies on it as a lump of metal, glowing with its heat,
 * thicker metal standing lighter, thin metal dull, and the mold's outline is chalked round it in soapstone. The hammer
 * hangs wherever the mouse is, its face's ring on the metal showing what it will cover; holding lifts it toward the eye
 * (the ring widens), letting go brings it down with a bounce, sparks and scale, and the metal spreads out from under
 * it. A heavy blow on cool metal leaves a crack. The anvil is built as the station is: its bed (a long piece hangs off
 * a short one), horn, hardy hole and slack tub.
 */
public final class ShapeView {
    /** One grid cell's size on the bench, in pixels. */
    public static final int CELL = 4;
    private final Particles fx;
    /** The hammer's height over the work (0 resting on it, 1 lifted high), springy so it bounces off a blow. */
    private final Spring height = new Spring(0.25, 0.3, 0.6);
    private final List<double[]> cracks = new ArrayList<>();
    private int lastCracks, stampAge = 99, steam, ringAge = 99;
    private ShapeGame.Blow lastBlow;
    private double stampX, stampY, ringR;

    public ShapeView(long seed) {
        fx = new Particles(seed);
    }

    /** The grid's top-left corner on the bench, for the screen's aiming. */
    public static int gx(int[] s) {
        return s[0] + (s[2] - ShapeGame.GX * CELL) / 2;
    }

    public static int gy(int[] s) {
        return s[1] + 30;
    }

    /** A point on the bench as a place on the grid, in cells. */
    public static double cellX(int[] s, double px) {
        return (px - gx(s)) / CELL;
    }

    public static double cellY(int[] s, double py) {
        return (py - gy(s)) / CELL;
    }

    private static double px(int[] s, double cx) {
        return gx(s) + cx * CELL;
    }

    private static double py(int[] s, double cy) {
        return gy(s) + cy * CELL;
    }

    /** The hammer came down at ({@code x, y}) in cells: a bounce, sparks and scale by how it went. */
    public void blow(ShapeGame g, ShapeGame.Blow b, double x, double y, double radius, int tick, int[] s) {
        lastBlow = b;
        double bx = px(s, x), by = py(s, y);
        height.pos = -0.04;
        height.vel = b == ShapeGame.Blow.HEAVY ? 0.14 : 0.09;
        double heat = g.heatAt(tick);
        switch (b) {
            case CLEAN -> {
                fx.sparks(bx, by, 0.9 * (0.4 + heat), 16);
                fx.chips(bx, by, 0xFF2A2420, 4 + (int) ((1 - heat) * 6), 1.2);
            }
            case HEAVY -> {
                fx.sparks(bx, by, 1.3 * (0.4 + heat), 26);
                fx.chips(bx, by, 0xFF2A2420, 8, 1.6);
            }
            case TAP -> fx.sparks(bx, by, 0.3, 4);
            case WHIFF -> fx.chips(bx, by, 0xFF3A3430, 2, 0.6);
        }
        if (g.cracks() > lastCracks) {
            cracks.add(new double[] {x, y, fx.rand() * 1000, radius});
            lastCracks = g.cracks();
        }
        stampAge = 0;
        ringAge = 0;
        ringR = radius * CELL;
        stampX = bx;
        stampY = by;
    }

    /** The slack tub's dip: steam roars up off the piece. */
    public void dipped() {
        steam = 20;
    }

    public void tick(ShapeGame g, int tick, boolean lifting, double meter, int[] s) {
        height.to(lifting ? 0.25 + Math.min(1.2, meter) * 0.75 : 0.25).tick();
        stampAge++;
        ringAge++;
        double heat = g.heatAt(tick);
        int w = ShapeGame.GX * CELL;
        if (heat > 0.4 && fx.rand() < heat * 0.25) fx.embers(gx(s) + w * 0.2, gy(s) + ShapeGame.GY * CELL / 2.0, w * 0.6, 1);
        if (steam > 0) {
            steam--;
            fx.steam(gx(s) + w * 0.15, gy(s) + ShapeGame.GY * CELL / 2.0, w * 0.7, 3);
        }
        fx.floor = gy(s) + ShapeGame.GY * CELL + 20;
        fx.tick();
    }

    /** {@code ax, ay} where the hammer is aimed, in cells. */
    public void draw(Canvas c, int[] s, ShapeGame g, int tick, double meter, double ax, double ay, ShapeGame.Stroke stroke,
                     ShapeGame.Hammer hammer, boolean lifting, float partial, float time) {
        double heat = g.heatAt(tick);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.KILN, s[0], s[1], s[2], s[3], 41);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.45, s[0] - 20, s[1] + s[3], 140, 0x40FF7A20);
            drawAnvil(c, s, g, stroke);
            drawPiece(c, s, g, heat);
            drawOutline(c, s, g);
            drawCracks(c, s);
            double hx = px(s, ax), hy = py(s, ay);
            drawFootprint(c, g, hx, hy, meter, stroke, hammer, lifting);
            fx.draw(c, partial);
            drawHammer(c, hx, hy, hammer, stroke, heat, partial);
            drawReadouts(c, s, g, heat, meter, hammer, lifting);
            if (lastBlow != null && stampAge < 18) {
                String key = "screen.relicforge.bench.blow." + lastBlow.name().toLowerCase(java.util.Locale.ROOT);
                int col = switch (lastBlow) {
                    case CLEAN -> 0xFFFFE08A;
                    case HEAVY -> 0xFFFF8A4A;
                    case TAP -> 0xFFC8C0B0;
                    case WHIFF -> 0xFF9A9088;
                };
                BenchFrame.stamp(c, key, stampX, stampY - 30, stampAge + partial, col);
            }
        });
    }

    /** The anvil's face from above, the horn off its far end, the hardy hole near the near end; a stump's rim round it. */
    private void drawAnvil(Canvas c, int[] s, ShapeGame g, ShapeGame.Stroke stroke) {
        int x0 = gx(s) - 6, y0 = gy(s) - 6, w = ShapeGame.GX * CELL, h = ShapeGame.GY * CELL;
        int bedEnd = g.overhang() >= ShapeGame.GX ? x0 + w + 12 : gx(s) + g.overhang() * CELL;
        int y1 = y0 + h + 12;
        // The stump under it, wider than the face, then the face's shadow.
        int mid = (x0 + bedEnd) / 2;
        Px.ellipse(c, mid, y1 + 10, (bedEnd - x0) / 2.0 - 10, 14, 0xFF4A3420);
        Px.annulus(c, mid, y1 + 10, (bedEnd - x0) / 2.0 - 18, (bedEnd - x0) / 2.0 - 16, 0x40000000);
        c.fill(x0 + 3, y0 + 4, bedEnd + 3, y1 + 4, 0x70000000);
        if (g.anvil.horn()) {
            int cy = (y0 + y1) / 2;
            Px.poly(c, new double[] {bedEnd, bedEnd + 19, bedEnd}, new double[] {y0 + 6, cy, y1 - 6}, 0xFF101114);
            Px.poly(c, new double[] {bedEnd, bedEnd + 17, bedEnd}, new double[] {y0 + 7, cy, y1 - 7}, 0xFF4A4E56);
            Px.poly(c, new double[] {bedEnd, bedEnd + 17, bedEnd}, new double[] {y0 + 7, cy, cy - 3}, 0xFF6A6E76);
            if (stroke == ShapeGame.Stroke.DRAW) Px.glow(c, bedEnd + 8, cy, 14, 10, 0x608FD0FF);
        }
        c.fill(x0 - 1, y0 - 1, bedEnd + 1, y1 + 1, 0xFF101114);
        c.fill(x0, y0, bedEnd, y1, 0xFF4A4E56);
        for (int y = y0 + 2; y < y1; y += 3) c.fill(x0 + 1, y, bedEnd - 1, y + 1, 0x08FFFFFF);
        c.fill(x0, y0, bedEnd, y0 + 1, 0xFF8A8E96);
        c.fill(x0, y0 + 1, x0 + 1, y1, 0xFF6A6E76);
        c.fill(x0, y1 - 1, bedEnd, y1, 0xFF2E3036);
        // Past a short bed, the work hangs over the floor.
        if (bedEnd < x0 + w) c.fill(bedEnd + 1, y0, x0 + w + 12, y1, 0x50000000);
        if (g.anvil.hardy()) {
            Px.sunk(c, x0 + 2, y1 - 9, 6, 6, 0xFF0A0A0C);
            if (stroke == ShapeGame.Stroke.CUT) Px.glow(c, x0 + 5, y1 - 6, 8, 0x60FF9A5A);
        }
        // The slack tub beside the stump.
        if (g.anvil.slack()) {
            int tx = s[0] + 6, ty = s[1] + s[3] - 30;
            Px.disc(c, tx + 12, ty + 12, 12, 0xFF3A2614);
            Px.annulus(c, tx + 12, ty + 12, 10, 12, 0xFF6A6C72);
            Px.disc(c, tx + 12, ty + 12, 9, g.dipped() ? 0xFF2A3A44 : 0xFF3A5A6A);
            Px.arc(c, tx + 12, ty + 12, 5, 8, Math.PI * 1.1, Math.PI * 1.5, 0x40FFFFFF);
        }
    }

    /** The metal, cell by cell: hot and glowing or dull and scaled, thick metal standing lighter, thin metal dark. */
    private void drawPiece(Canvas c, int[] s, ShapeGame g, double heat) {
        int x0 = gx(s), y0 = gy(s);
        int hot = Liquid.molten(Math.max(0, heat * 0.78)), cold = 0xFF3A3632;
        int body = heat > 0.15 ? Px.mix(cold, hot, Math.min(1, (heat - 0.1) * 1.6)) : cold;
        if (heat > 0.3) {
            Px.glow(c, x0 + ShapeGame.GX * CELL / 2.0, y0 + ShapeGame.GY * CELL / 2.0, ShapeGame.GX * CELL / 2.0, ShapeGame.GY * CELL / 2.0 + 6,
                    Px.alpha(hot, 0.2 * heat));
        }
        int off = Math.min(ShapeGame.GX, g.overhang());
        for (int i = 0; i < ShapeGame.GX; i++) {
            for (int j = 0; j < ShapeGame.GY; j++) {
                double t = g.thickness(i, j);
                if (t < 0.08) continue;
                int x = x0 + i * CELL, y = y0 + j * CELL;
                int col = Px.mix(Px.darker(body, 0.45), Px.lighter(body, 0.3), Math.min(1, t / 2.2));
                if (i >= off) col = Px.mix(col, 0xFF101014, 0.4);
                if (t < ShapeGame.COVER) {
                    // Thin: a skin of metal with the anvil showing through.
                    c.fill(x, y, x + CELL, y + CELL, Px.alpha(col, 0.25 + t));
                    continue;
                }
                c.fill(x, y, x + CELL, y + CELL, col);
                // The edge of the metal: lit on its upper and left sides, shadowed below and right.
                if (j == 0 || g.thickness(i, j - 1) < t - 0.35) c.fill(x, y, x + CELL, y + 1, Px.lighter(col, 0.35));
                if (i == 0 || g.thickness(i - 1, j) < t - 0.35) c.fill(x, y, x + 1, y + CELL, Px.lighter(col, 0.2));
                if (j == ShapeGame.GY - 1 || g.thickness(i, j + 1) < t - 0.35) c.fill(x, y + CELL - 1, x + CELL, y + CELL, Px.darker(col, 0.45));
                if (i == ShapeGame.GX - 1 || g.thickness(i + 1, j) < t - 0.35) c.fill(x + CELL - 1, y, x + CELL, y + CELL, Px.darker(col, 0.3));
                // Scale: dark flecks that thicken as it cools.
                if ((Px.hash(i, j, 5) & 7) < (int) ((1 - heat) * 4)) {
                    int sx = x + (Px.hash(i, j, 6) & 3), sy = y + (Px.hash(j, i, 7) & 3);
                    c.fill(sx, sy, sx + 1, sy + 1, 0x90201810);
                }
            }
        }
    }

    /** The mold's outline, chalked in soapstone along every edge between inside and out. */
    private void drawOutline(Canvas c, int[] s, ShapeGame g) {
        int x0 = gx(s), y0 = gy(s);
        for (int i = 0; i < ShapeGame.GX; i++) {
            for (int j = 0; j < ShapeGame.GY; j++) {
                if (!g.inside(i, j)) continue;
                int x = x0 + i * CELL, y = y0 + j * CELL;
                int chalk = ((i + j) % 2 == 0) ? 0xE0F0F4F0 : 0x80F0F4F0;
                if (j == 0 || !g.inside(i, j - 1)) c.fill(x, y - 1, x + CELL, y, chalk);
                if (j == ShapeGame.GY - 1 || !g.inside(i, j + 1)) c.fill(x, y + CELL, x + CELL, y + CELL + 1, chalk);
                if (i == 0 || !g.inside(i - 1, j)) c.fill(x - 1, y, x, y + CELL, chalk);
                if (i == ShapeGame.GX - 1 || !g.inside(i + 1, j)) c.fill(x + CELL, y, x + CELL + 1, y + CELL, chalk);
            }
        }
    }

    private void drawCracks(Canvas c, int[] s) {
        for (double[] k : cracks) {
            double x = px(s, k[0]), y = py(s, k[1]), len = Math.max(6, k[3] * CELL * 1.4);
            double a = k[2] % 3.14;
            for (int step = 0; step < len; step++) {
                double d = step - len / 2;
                double jx = x + Math.cos(a) * d + Math.sin(step * 0.9 + k[2]) * 1.2, jy = y + Math.sin(a) * d;
                c.fill((int) jx, (int) jy, (int) jx + 1, (int) jy + 1, 0xFF0A0604);
            }
        }
    }

    /**
     * The hammer face's ring on the metal: what it will cover. It widens as the hammer lifts and turns the colour of the
     * blow it would be let go now; a draw shows the way the metal will go, a cut a chisel's edge.
     */
    private void drawFootprint(Canvas c, ShapeGame g, double hx, double hy, double meter, ShapeGame.Stroke stroke, ShapeGame.Hammer hammer,
                               boolean lifting) {
        double r = g.radius(hammer, lifting ? meter : 0.3) * CELL;
        int col = !lifting ? 0x70F0F4F0 : switch (g.blow(meter)) {
            case WHIFF -> 0x80A09888;
            case TAP -> 0xC0E8D25A;
            case CLEAN -> 0xD06BE08A;
            case HEAVY -> 0xE0E8743C;
        };
        Px.annulus(c, hx, hy, r - 0.8, r + 0.4, col);
        if (stroke == ShapeGame.Stroke.DRAW) {
            for (int side = -1; side <= 1; side += 2) {
                double ex = hx + side * (r + 6);
                Px.poly(c, new double[] {ex, ex - side * 4, ex - side * 4}, new double[] {hy, hy - 3, hy + 3}, 0xC08FD0FF);
            }
        } else if (stroke == ShapeGame.Stroke.CUT) {
            Px.capsule(c, hx - r, hy, hx + r, hy, 0.6, 0xC0FF9A5A);
        }
        // The ring a landed blow leaves, spreading.
        if (ringAge < 10) Px.annulus(c, stampX, stampY, ringR + ringAge * 1.2 - 0.6, ringR + ringAge * 1.2 + 0.6, Px.alpha(0xFFFFF0C0, 0.6 * (1 - ringAge / 10.0)));
    }

    /**
     * The hammer from above: its shaft runs down to the grip at the bottom right, its head over the aim. Lifted, it rises
     * toward the eye (the head grows and slides up off its shadow); at rest it hovers just over the work.
     */
    private void drawHammer(Canvas c, double hx, double hy, ShapeGame.Hammer hammer, ShapeGame.Stroke stroke, double heat, float partial) {
        boolean heavy = hammer == ShapeGame.Hammer.SLEDGE, light = hammer == ShapeGame.Hammer.LIGHT;
        double up = Math.max(-0.05, height.at(partial));
        double grow = 1 + 0.35 * up;
        double len = (heavy ? 58 : light ? 42 : 50) * grow;
        double hw = (heavy ? 10 : light ? 5.5 : 7.5) * grow, hd = (heavy ? 6 : light ? 3 : 4.5) * grow;
        double headX = hx + up * 6, headY = hy - up * 22;
        Px.ellipse(c, hx + 2, hy + 2, hw + 2, hd + 1, Px.alpha(0xFF000000, Math.max(0.15, 0.55 - up * 0.3)));
        double angle = Math.atan2(-0.9, -0.55); // from the grip, up and to the left to the head
        double gripX = headX - Math.cos(angle) * len, gripY = headY - Math.sin(angle) * len;
        Tools.hammer(c, gripX, gripY, angle, len, hw, hd, 1, up < 0.05 ? Math.max(0, heat - 0.4) : 0, heavy);
        if (stroke == ShapeGame.Stroke.DRAW) Px.glow(c, headX, headY, 12, 10, 0x408FD0FF);
    }

    /** The swings struck, the lift dial, the heat, the form. */
    private void drawReadouts(Canvas c, int[] s, ShapeGame g, double heat, double meter, ShapeGame.Hammer hammer, boolean lifting) {
        int[] marks = new int[g.swings];
        for (int i = 0; i < g.swings; i++) {
            marks[i] = i >= g.blows().size() ? 0 : switch (g.blows().get(i)) {
                case CLEAN -> 0xFF6BE08A;
                case HEAVY -> 0xFFE8743C;
                case TAP -> 0xFFE8D25A;
                case WHIFF -> 0xFFE0524D;
            };
        }
        int size = Math.min(10, (s[2] - 60) / Math.max(1, g.swings) - 2);
        Gauges.tally(c, s[0] + 8, s[1] + 8, marks, size, 2);
        // The lift: how high the hammer is, against the tap, clean and heavy bands.
        int dx = s[0] + s[2] - 26, dy = s[1] + s[3] - 26;
        Gauges.dial(c, dx, dy, 16, Math.PI * 0.75, Math.PI * 2.25, lifting ? Math.min(1.05, meter) : 0,
                new double[][] {{0.12, ShapeGame.TAP_BELOW, 0xFF8A7A3A}, {ShapeGame.TAP_BELOW, 0.98, 0xFF4A8A4A}, {0.98, 1, 0xFF8A2A1A}});
        // The heat: a tube on the left, the cool line marked.
        int tx = s[0] + 10, ty = s[1] + s[3] - 50;
        if (g.anvil.slack()) tx += 30;
        Gauges.tube(c, tx, ty, 6, 42, heat, Liquid.molten(Math.max(0.15, heat)), new double[] {ShapeGame.COOL, 1});
        // The form, on a plate at the foot.
        Gauges.plate(c, "=" + Math.round(g.form() * 100) + "%", s[0] + s[2] / 2, s[1] + s[3] - 18, g.form() >= g.startForm() ? ForgeKit.GOOD : ForgeKit.TEXT);
        if (hammer != ShapeGame.Hammer.HAND) {
            String hn = "screen.relicforge.shape.hammer." + hammer.name().toLowerCase(java.util.Locale.ROOT);
            c.text(hn, s[0] + s[2] - 50 - c.width(hn), s[1] + s[3] - 12, ForgeKit.MUTED);
        }
    }
}
