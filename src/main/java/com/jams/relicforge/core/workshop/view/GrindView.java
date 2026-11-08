package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.GrindGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

/**
 * The Grindstone Mill (minigame visual pass): a sandstone wheel in its oak frame, turning on its axle with the crank
 * (or the treadle, or a belt from the water wheel) and slowing when left. The blade lies edge up beneath it and slides
 * along as the smith moves, so the spot being ground is always the one under the wheel. Pressed, the wheel throws a fan
 * of sparks along its turn when the angle bites, a few dull ones when it's flat, and grinds a scrape with no fan when
 * it's steep. Each stretch of the edge shines as it gets keen, and goes straw, then blue, if held too long.
 */
public final class GrindView {
    private final Particles fx;
    private final Spring slide = Spring.snappy(0), tilt = Spring.snappy(0.5);
    private double turn, lastTurn;
    private boolean slideSet;

    public GrindView(long seed) {
        fx = new Particles(seed);
    }

    private int cx, cy, r, ey, ew;

    private void layout(int[] s) {
        cx = s[0] + s[2] / 2 - 10;
        r = 44;
        cy = s[1] + 12 + r;
        ey = cy + r + 3;
        ew = (int) Math.round((s[2] - 40) * 1.4);
    }

    /** One tick: {@code x} the step under the wheel (0..X_STEPS-1), {@code angle} 0..ANGLE_STEPS-1, {@code bite} 1 true, 0.3 flat, -0.6 steep. */
    public void tick(GrindGame g, int x, int angle, boolean pressing, double bite, int[] s) {
        layout(s);
        lastTurn = turn;
        turn += g.speed() * 0.35;
        double along = (x + 0.5) / GrindGame.X_STEPS * ew;
        if (!slideSet) {
            slide.set(along);
            slideSet = true;
        }
        slide.to(along).tick();
        tilt.to(angle / (double) (GrindGame.ANGLE_STEPS - 1)).tick();
        fx.floor = s[1] + s[3] - 10;
        if (pressing && g.speed() > 0.05) {
            double px = cx + 2, py = cy + r;
            if (bite > 0.5) fx.spray(px, py, 0.25, 3 + g.speed() * 3, 3 + (int) (g.speed() * 5), 0.35);
            else if (bite > 0) fx.spray(px, py, 0.3, 2, 1, 0.3);
            else fx.dust(px - 3, py, 6, 0xFF8A8478, 2);
            fx.dust(px - 6, py - 2, 12, 0xFFB0A890, 1);
        }
        fx.tick();
    }

    public void draw(Canvas c, int[] s, GrindGame g, GrindGame.Grit grit, float partial, float time) {
        layout(s);
        double angle = lastTurn + (turn - lastTurn) * partial;
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.STONE, s[0], s[1], s[2], s[3], 71);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.35, s[0] + s[2] * 0.3, s[1], 160, 0x30FFE8C0);
            drawFrame(c, s, g, angle);
            drawWheel(c, grit, angle, g.speed());
            drawCrank(c, s, g, angle);
            drawBlade(c, s, g, partial);
            fx.draw(c, partial);
            drawReadouts(c, s, g, partial);
        });
    }

    /** The oak frame the axle runs in, the crank on the near end, the treadle or the belt. */
    private void drawFrame(Canvas c, int[] s, GrindGame g, double angle) {
        // Legs and the trough under the wheel.
        for (int side = -1; side <= 1; side += 2) {
            int lx = cx + side * (r + 10);
            c.fill(lx - 3, cy - 6, lx + 3, s[1] + s[3], 0xFF4A3420);
            c.fill(lx - 3, cy - 6, lx - 2, s[1] + s[3], 0xFF7A5A36);
        }
        c.fill(cx - r - 14, cy - 2, cx + r + 14, cy + 3, 0xFF5A3E22);
        c.fill(cx - r - 14, cy - 2, cx + r + 14, cy - 1, 0xFF8A6A42);
        if (g.mill.cooler()) {
            // The drip cooler: a cauldron's spout over the wheel, a bead falling.
            c.fill(cx - 30, s[1] + 2, cx - 24, s[1] + 8, 0xFF3A3C42);
            int dy = (int) Math.floorMod((long) (angle * 40), 20L);
            c.fill(cx - 27, s[1] + 9 + dy, cx - 26, s[1] + 11 + dy, 0xC06AA8E0);
        }
    }

    /** The drive over the wheel: a belt, or the crank turning with it (and the treadle's rod). */
    private void drawCrank(Canvas c, int[] s, GrindGame g, double angle) {
        if (g.mill.powered()) {
            // A belt from off to the right, where the water wheel turns.
            Px.capsule(c, cx, cy, s[0] + s[2] + 10, cy - 20, 1.2, 0xFF3A2614);
        } else {
            // The crank: an arm on the axle with a handle, turning with the wheel.
            double ca = angle * 1.0;
            double hx = cx + Math.cos(ca) * 20, hy = cy + Math.sin(ca) * 20;
            Tools.rod(c, cx, cy, hx, hy, 1.5, 0xFF4A4E56);
            Px.capsule(c, hx, hy - 1, hx + 6, hy - 1, 2, 0xFF6A4628);
            if (g.mill.treadle()) {
                // The treadle: a board at the foot, rocking with the turn, its rod up to the crank.
                double rock = Math.sin(ca) * 4;
                Px.bar(c, cx - 30, s[1] + s[3] - 8, Math.atan2(rock, 60), 0, 60, 2, 0xFF6A4A2A);
                Tools.rod(c, hx, hy, cx + 20, s[1] + s[3] - 8 + rock * 0.8, 0.8, 0xFF3A3C42);
            }
        }
    }

    /** The stone: rings of grit turning, coarse dark and pitted, fine pale and smooth. */
    private void drawWheel(Canvas c, GrindGame.Grit grit, double angle, double speed) {
        int face = grit == GrindGame.Grit.COARSE ? 0xFF7A6A58 : grit == GrindGame.Grit.FINE ? 0xFFC8BCA6 : 0xFFA4927A;
        Px.disc(c, cx + 3, cy + 4, r + 1, 0x60000000);
        Px.disc(c, cx, cy, r + 1, 0xFF2A2218);
        Px.disc(c, cx, cy, r, face);
        Px.annulus(c, cx, cy, r - 3, r, Px.darker(face, 0.15));
        Px.annulus(c, cx, cy, r - 1, r, Px.lighter(face, 0.15));
        // Grit flecks, turning with it (blurred into rings when it spins fast).
        int flecks = grit == GrindGame.Grit.COARSE ? 70 : grit == GrindGame.Grit.FINE ? 30 : 50;
        for (int i = 0; i < flecks; i++) {
            double rr = 6 + (Px.hash(i, 1, 33) & 0x7FFF) % (r - 9);
            double a = angle + (Px.hash(i, 2, 33) & 0xFFFF) / 65535.0 * Math.PI * 2;
            int col = (i & 1) == 0 ? Px.darker(face, 0.3) : Px.lighter(face, 0.2);
            if (speed > 0.6) {
                Px.arc(c, cx, cy, rr, rr + 0.8, a - 0.3 * speed, a, Px.alpha(col, 0.5));
            } else {
                int x = (int) Math.round(cx + Math.cos(a) * rr), y = (int) Math.round(cy + Math.sin(a) * rr);
                c.fill(x, y, x + 1, y + 1, col);
            }
        }
        // The light across the upper left, the wet sheen where it meets the blade.
        Px.arc(c, cx, cy, r * 0.55, r - 2, Math.PI * 1.1, Math.PI * 1.45, 0x18FFFFFF);
        Px.disc(c, cx, cy, 7, 0xFF3A3C42);
        Px.disc(c, cx, cy, 4, 0xFF6A6E76);
        Px.disc(c, cx - 1, cy - 1, 1.5, 0xFFB0B4BC);
    }

    /** The blade, edge up, slid so its ground spot is under the wheel. */
    private void drawBlade(Canvas c, int[] s, GrindGame g, float partial) {
        double along = slide.at(partial);
        double x0 = cx - along;
        double sw = ew / (double) GrindGame.SEGMENTS;
        double bevel = 2 + tilt.at(partial) * 4;
        // The spine and flat of the blade under the edge, with a fuller.
        int top = ey, bot = ey + 16;
        c.fill((int) x0 - 1, top - 1, (int) (x0 + ew) + 1, bot + 1, 0xFF101114);
        c.fill((int) x0, top, (int) (x0 + ew), bot, 0xFF5A5E66);
        c.fill((int) x0, top + 9, (int) (x0 + ew), top + 10, 0xFF3A3C42);
        c.fill((int) x0, bot - 2, (int) (x0 + ew), bot, 0xFF3A3C42);
        // A grip off the left end.
        c.fill((int) x0 - 22, top + 3, (int) x0, bot - 3, 0xFF5A3A22);
        c.fill((int) x0 - 3, top - 3, (int) x0, bot + 3, 0xFF8A7448);
        for (int i = 0; i < GrindGame.SEGMENTS; i++) {
            int a = (int) Math.round(x0 + i * sw), b = (int) Math.round(x0 + (i + 1) * sw);
            if (b < s[0] || a > s[0] + s[2]) continue;
            double keen = g.keen(i);
            int steel = Px.mix(0xFF4A4C52, 0xFFF2F4F8, keen);
            if (g.blued(i)) steel = Px.mix(steel, 0xFF3A5EC8, 0.7);
            else if (g.heat(i) > 0.4) steel = Px.mix(steel, 0xFFE0C068, Math.min(1, (g.heat(i) - 0.4) / 0.6));
            c.fill(a, top, b, top + (int) Math.round(bevel), steel);
            if (keen > 0.7) c.fill(a, top, b, top + 1, Px.lighter(steel, 0.6));
        }
        // The tip, off the right end.
        Px.poly(c, new double[] {x0 + ew, x0 + ew + 14, x0 + ew}, new double[] {top, top + 4, bot}, 0xFF5A5E66);
    }

    /** The speed dial, the bevel's angle on a little protractor, the time rail and the edge so far. */
    private void drawReadouts(Canvas c, int[] s, GrindGame g, float partial) {
        int dx = s[0] + s[2] - 26, dy = s[1] + 26;
        Gauges.dial(c, dx, dy, 16, Math.PI * 0.75, Math.PI * 2.25, Math.min(1, g.speed()), new double[][] {{0, 0.3, 0xFF5A2A1A}, {0.3, 1, 0xFF3A6A3A}});
        // The protractor: a brass quadrant, the blade's tilt as a steel needle.
        int qx = s[0] + s[2] - 40, qy = s[1] + 84;
        Px.arc(c, qx, qy, 14, 17, -Math.PI / 2, 0, ForgeKit.BRASS_DARK);
        Px.arc(c, qx, qy, 15, 16, -Math.PI / 2, 0, ForgeKit.BRASS);
        double t = tilt.at(partial) * Math.PI / 2.2;
        Px.bar(c, qx, qy, -t, 0, 16, 1, 0xFFE8E8F0);
        Px.disc(c, qx, qy, 2, ForgeKit.BRASS_LIGHT);
        int rx = s[0] + 10, ry = s[1] + s[3] - 10, rw = s[2] - 80;
        Gauges.rail(c, rx, ry, rw, 4);
        c.fill(rx, ry + 1, rx + (int) Math.round(rw * (1 - g.ticks() / (double) GrindGame.MAX_TICKS)), ry + 3, 0x80E8D8A0);
        Gauges.plate(c, "=" + Math.round(g.score() * 100) + "%", s[0] + 26, s[1] + 10, ForgeKit.GOOD);
    }
}
