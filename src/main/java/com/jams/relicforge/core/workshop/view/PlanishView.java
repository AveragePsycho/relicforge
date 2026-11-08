package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;
import com.jams.relicforge.core.workshop.bench.Tools;

import java.util.List;

/**
 * The Armourer's Stand (minigame visual pass): the plate on its stake, its polished face catching a band of window light
 * that bends across it, dents showing as dark pits with a bright lip, rivets as domed heads that sink flush as they are
 * peened (crooked and coppery when struck off the beat). A planishing hammer follows the hand on a spring and taps down
 * where it's clicked, ringing the plate. A brass metronome on the bench swings the beat; its bob lights on the tick.
 */
public final class PlanishView {
    private final Particles fx;
    private final Spring hx = Spring.snappy(0), hy = Spring.snappy(0), tap = new Spring(0, 0.4, 0.55);
    private int ringAge = 99, ringX, ringY;
    private boolean ringGood, aimed;

    public PlanishView(long seed) {
        fx = new Particles(seed);
    }

    /** The plate: x, y, w, h inside the scene (the screen's hit tests use it too). */
    public static int[] plate(int[] s) {
        return new int[] {s[0] + 30, s[1] + 14, s[2] - 86, 134};
    }

    public static int rivetX(int[] p, int i) {
        if (i >= 4) return p[0] + p[2] / 2;
        return p[0] + (i % 2 == 0 ? 11 : p[2] - 11);
    }

    public static int rivetY(int[] p, int i) {
        if (i >= 4) return p[1] + (i == 4 ? 11 : p[3] - 11);
        return p[1] + (i < 2 ? 11 : p[3] - 11);
    }

    public void aim(double x, double y) {
        if (!aimed) {
            hx.set(x);
            hy.set(y);
            aimed = true;
        }
        hx.to(x);
        hy.to(y);
    }

    /** A tap landed at ({@code x, y}): the hammer bounces, the plate rings. */
    public void tapped(int x, int y, boolean good, boolean rivet) {
        tap.pos = 1;
        tap.vel = -0.2;
        ringAge = 0;
        ringX = x;
        ringY = y;
        ringGood = good;
        if (good) {
            fx.sparks(x, y, rivet ? 0.25 : 0.1, rivet ? 5 : 2);
            fx.glint(x + 3, y - 3, 0xFFFFFFFF);
        } else {
            fx.chips(x, y, 0xFF8A8E96, 2, 0.8);
        }
    }

    public void tick(int[] s) {
        hx.tick();
        hy.tick();
        tap.to(0).tick();
        ringAge++;
        fx.floor = s[1] + s[3] - 8;
        fx.tick();
    }

    public void draw(Canvas c, int[] s, PlanishGame g, int t, float partial, float time) {
        int[] p = plate(s);
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.OAK, s[0], s[1], s[2], s[3], 81);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.4, s[0] + s[2] * 0.7, s[1], 150, 0x30FFF0D0);
            drawStake(c, s, p);
            drawPlate(c, p, g, time);
            if (ringAge < 10) {
                double r = 4 + ringAge * 1.6;
                Px.annulus(c, ringX, ringY, r, r + 1, Px.alpha(ringGood ? 0xFFFFF2A0 : 0xFFE0522E, 1 - ringAge / 10.0));
            }
            fx.draw(c, partial);
            drawMetronome(c, s, g, t, partial);
            drawHammer(c, partial);
            Gauges.plate(c, "=" + Math.round(g.planish() * 100) + "%", s[0] + 30, s[1] + s[3] - 16, ForgeKit.GOOD);
            Gauges.plate(c, "=" + Math.round(g.rivets() * 100) + "%", s[0] + 86, s[1] + s[3] - 16, 0xFFFFD86B);
            c.text("screen.relicforge.bench.plate", s[0] + 30 - c.width("screen.relicforge.bench.plate") / 2, s[1] + s[3] - 26, ForgeKit.MUTED);
            c.text("screen.relicforge.bench.rivets", s[0] + 86 - c.width("screen.relicforge.bench.rivets") / 2, s[1] + s[3] - 26, ForgeKit.MUTED);
        });
    }

    private void drawStake(Canvas c, int[] s, int[] p) {
        int mx = p[0] + p[2] / 2;
        c.fill(mx - 4, p[1] + p[3], mx + 4, s[1] + s[3], 0xFF2E3036);
        c.fill(mx - 4, p[1] + p[3], mx - 3, s[1] + s[3], 0xFF5A5E66);
        c.fill(mx - 16, s[1] + s[3] - 6, mx + 16, s[1] + s[3], 0xFF3A2614);
    }

    /** The plate, its curve read as a band of reflected light bending across it, the dents and rivets on it. */
    private void drawPlate(Canvas c, int[] p, PlanishGame g, float time) {
        int x = p[0], y = p[1], w = p[2], h = p[3];
        // A rounded plate: drawn row by row, its edges pulled in at the corners.
        for (int yy = 0; yy < h; yy++) {
            double v = (yy - h / 2.0) / (h / 2.0);
            int inset = (int) Math.round(6 * v * v * v * v + 2);
            int row = Px.mix(0xFF8A9098, 0xFFB8BEC8, 0.5 + 0.5 * Math.cos(v * 1.4));
            c.fill(x + inset - 1, y + yy, x + w - inset + 1, y + yy + 1, 0xFF1A1C20);
            c.fill(x + inset, y + yy, x + w - inset, y + yy + 1, row);
            // The window's light: a bright band whose bend shows the plate's dome.
            double bx = w * 0.35 + v * v * w * 0.12;
            c.fill(x + (int) bx, y + yy, x + (int) bx + 8, y + yy + 1, 0x60FFFFFF);
            c.fill(x + (int) bx + 10, y + yy, x + (int) bx + 12, y + yy + 1, 0x30FFFFFF);
        }
        c.fill(x + 4, y, x + w - 4, y + 2, 0xFFE0E4EA);
        c.fill(x + 4, y + h - 2, x + w - 4, y + h, 0xFF4A4E56);
        List<PlanishGame.Dent> dents = g.dents();
        for (PlanishGame.Dent d : dents) {
            int dx = x + (int) Math.round(d.x * w), dy = y + (int) Math.round(d.y * h);
            if (d.flat()) {
                Px.annulus(c, dx, dy, 2.5, 3.5, 0x30FFFFFF);
                continue;
            }
            Px.ellipse(c, dx, dy, 4.5, 3.5, 0xFF6A7078);
            Px.ellipse(c, dx + 0.5, dy + 0.5, 3, 2.2, 0xFF4A5058);
            Px.arc(c, dx, dy, 3.5, 5, Math.PI * 0.1, Math.PI * 0.9, 0xFFE6EAF0);
        }
        for (int i = 0; i < g.rivetCount(); i++) {
            int rx = rivetX(p, i), ry = rivetY(p, i), st = g.strikes(i), sk = g.skew(i);
            double r = 4.5 - st * 0.9;
            int col = sk > 0 ? 0xFFB0703C : 0xFF6A6E78;
            Px.disc(c, rx + 1, ry + 1 + sk, r + 0.5, 0x60000000);
            Px.disc(c, rx, ry + sk * 0.5, r, col);
            Px.disc(c, rx - r * 0.3, ry - r * 0.3 + sk * 0.5, Math.max(0.8, r * 0.35), 0xFFE4E8EE);
            if (st >= PlanishGame.STRIKES) Px.annulus(c, rx, ry, r, r + 1, 0x60FFFFFF);
        }
    }

    /** The brass metronome: a pendulum on its spring-wound box, the bob lit on the tick. */
    private void drawMetronome(Canvas c, int[] s, PlanishGame g, int t, float partial) {
        int mx = s[0] + s[2] - 26, base = s[1] + 92;
        Px.poly(c, new double[] {mx - 12, mx + 12, mx + 6, mx - 6}, new double[] {base, base, base - 54, base - 54}, ForgeKit.EDGE);
        Px.poly(c, new double[] {mx - 11, mx + 11, mx + 5, mx - 5}, new double[] {base - 1, base - 1, base - 53, base - 53}, 0xFF6A4A2A);
        Px.poly(c, new double[] {mx - 4, mx + 4, mx + 2, mx - 2}, new double[] {base - 8, base - 8, base - 48, base - 48}, 0xFF2A1C10);
        double phase = (t + partial) / PlanishGame.BEAT * Math.PI;
        double sw = Math.sin(phase) * 0.45;
        double pivotY = base - 10;
        double tipX = mx + Math.sin(sw) * 46, tipY = pivotY - Math.cos(sw) * 46;
        Px.capsule(c, mx, pivotY, tipX, tipY, 0.8, ForgeKit.BRASS_LIGHT);
        boolean on = g.onBeat(t);
        double bobX = mx + Math.sin(sw) * 30, bobY = pivotY - Math.cos(sw) * 30;
        Px.bar(c, bobX, bobY, -Math.PI / 2 + sw, -3, 3, 3.5, on ? 0xFFFFD86B : ForgeKit.BRASS);
        if (on) Px.glow(c, bobX, bobY, 10, 0x60FFD86B);
        c.fill(mx - 12, base, mx + 12, base + 3, ForgeKit.BRASS_DARK);
    }

    /** The planishing hammer: a small round face, following the hand, dipping when it taps. */
    private void drawHammer(Canvas c, float partial) {
        double x = hx.at(partial), y = hy.at(partial);
        double lift = 1 - Math.max(0, Math.min(1, tap.at(partial)));
        double headY = y - 4 - lift * 8;
        Px.ellipse(c, x, y + 1, 5, 2, Px.alpha(0xFF000000, 0.2 + 0.2 * (1 - lift)));
        Tools.handle(c, x + 30, headY - 18, Math.atan2(18, -30), 30, 1.2);
        Px.bar(c, x, headY, -Math.PI / 2, -6, 6, -3.5, 3.5, 0xFF101114);
        Px.bar(c, x, headY, -Math.PI / 2, -5, 5, -2.5, 2.5, 0xFFB8BCC4);
        Px.ellipse(c, x, headY + 5.5, 3.5, 1.2, 0xFFE8ECF2);
        c.fill((int) x - 2, (int) headY - 4, (int) x - 1, (int) headY + 3, 0xFFE8ECF2);
    }
}
