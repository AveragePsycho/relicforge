package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Concord's Attunement (minigame visual pass): an orrery of brass rings on a slate plinth, the blank on its spindle at
 * the heart. Each relic rides a little carriage round its own ring. A striker hangs at the top over the line every
 * strike must land on; struck, it swings down and rings, a bell-note of light running round the ring it caught. Bound
 * rings burn in their relic's rank colour and dim as they slip, flickering red before they let go; a clash between two
 * rings arcs, a song between them glows. Each bound ring sets a jewel in the blank.
 */
public final class AttunementView {
    private final Particles fx;
    private final Spring striker = new Spring(0, 0.4, 0.5);
    private final int[] ringAge = new int[12];
    private int missAge = 99, t;

    public AttunementView(long seed) {
        fx = new Particles(seed);
        java.util.Arrays.fill(ringAge, 99);
    }

    public static int cx(int[] s) {
        return s[0] + 186;
    }

    public static int cy(int[] s) {
        return s[1] + 110;
    }

    public static double radius(int ring) {
        return 30 + ring * 12;
    }

    /** A strike: the rings it landed on (empty for a miss). */
    public void struck(java.util.List<Integer> landed, int[] s) {
        striker.pos = 1;
        double x = cx(s), y = cy(s);
        if (landed.isEmpty()) {
            missAge = 0;
            fx.chips(x, y - radius(0) - 6, 0xFF8A8E96, 3, 0.7);
        }
        for (int i : landed) {
            if (i < ringAge.length) ringAge[i] = 0;
            fx.sparks(x, y - radius(i), 0.12, 4);
            fx.glint(x + 2, y - radius(i) - 3, 0xFFFFFFFF);
        }
    }

    public void tick(int[] s) {
        t++;
        striker.to(0).tick();
        for (int i = 0; i < ringAge.length; i++) ringAge[i]++;
        missAge++;
        fx.floor = s[1] + s[3] - 6;
        fx.tick();
    }

    /** {@code colours} each ring's rank colour, {@code metal} the blank's. */
    public void draw(Canvas c, int[] s, AttunementGame g, int[] colours, int metal, float partial, float time) {
        int cx = cx(s), cy = cy(s), n = g.rings();
        double outer = radius(n - 1) + 8;
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.DARK_OAK, s[0], s[1], s[2], s[3], 171);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.45, cx, cy - outer, 180, 0x30E0D0FF);
            // The plinth: a slate disc, chamfered.
            Px.disc(c, cx + 3, cy + 4, outer + 6, 0x70000000);
            Px.disc(c, cx, cy, outer + 6, 0xFF20222A);
            Px.disc(c, cx, cy, outer + 5, 0xFF34363F);
            Px.annulus(c, cx, cy, outer + 3, outer + 5, 0xFF4A4C56);
            Px.arc(c, cx, cy, outer + 3, outer + 5, Math.PI * 1.05, Math.PI * 1.6, 0x40FFFFFF);
            // The strike line up from the blank's notch.
            c.fill(cx, (int) (cy - outer), cx + 1, cy - 16, missAge < 8 ? 0xC0E0522E : 0x40FFE6A0);
            for (int i = n - 1; i >= 0; i--) drawRing(c, g, i, cx, cy, colours[i], partial);
            drawLinks(c, g, n, cx, cy, time);
            drawBlank(c, g, cx, cy, metal);
            drawStriker(c, cx, cy, outer, partial);
            fx.draw(c, partial);
            drawSteps(c, s, g, colours);
            int rx = s[0] + 8, ry = s[1] + s[3] - 10, rw = s[2] - 16;
            Gauges.rail(c, rx, ry, rw, 4);
            c.fill(rx, ry + 1, rx + (int) Math.round(rw * (1 - g.progress())), ry + 3, g.progress() > 0.8 ? 0xC0E0522E : 0x80E8D8A0);
        });
    }

    private void drawRing(Canvas c, AttunementGame g, int i, int cx, int cy, int colour, float partial) {
        double r = radius(i);
        boolean bound = g.bound(i);
        double phase = g.phase(i);
        // The brass ring, and its rank colour burning in it when bound.
        Px.annulus(c, cx, cy, r - 2.5, r + 2.5, 0xFF1A1610);
        Px.annulus(c, cx, cy, r - 1.5, r + 1.5, ForgeKit.BRASS_DARK);
        Px.arc(c, cx, cy, r + 0.5, r + 1.5, Math.PI * 1.05, Math.PI * 1.7, ForgeKit.BRASS_LIGHT);
        if (bound) {
            int burn = Px.mix(Px.darker(colour, 0.7), colour, phase);
            if (phase < 0.3 && (t % 6) < 3) burn = 0xFFE0522E;
            Px.annulus(c, cx, cy, r - 1, r + 1, burn);
            Px.annulus(c, cx, cy, r - 2.5, r + 2.5, Px.alpha(burn, 0.25 * phase));
        }
        // The ring's window at the top: a brighter band of brass, lit when the carriage is in it.
        double w = Math.toRadians(g.window(i));
        Px.arc(c, cx, cy, r - 2.5, r + 2.5, -Math.PI / 2 - w, -Math.PI / 2 + w, g.open(i) ? Px.alpha(ForgeKit.GOOD, 0.8) : Px.alpha(ForgeKit.GOOD, 0.3));
        // The bell-note round the ring after a strike lands on it.
        if (ringAge[i] < 14) {
            double sweep = ringAge[i] / 14.0 * Math.PI;
            Px.arc(c, cx, cy, r - 2, r + 2, -Math.PI / 2 - sweep, -Math.PI / 2 + sweep, Px.alpha(0xFFFFFFFF, 0.6 * (1 - ringAge[i] / 14.0)));
        }
        // The carriage: a brass shoe riding the ring, the relic's socket on it.
        double a = Math.toRadians(g.angleAt(i, partial)) - Math.PI / 2;
        double nx = cx + Math.cos(a) * r, ny = cy + Math.sin(a) * r;
        Px.disc(c, nx + 1, ny + 1.5, 6, 0x60000000);
        Px.disc(c, nx, ny, 6, ForgeKit.EDGE);
        Px.disc(c, nx, ny, 5, ringAge[i] < 8 ? 0xFFFFF4D0 : ForgeKit.BRASS);
        Px.disc(c, nx, ny, 3.8, Px.darker(colour, 0.5));
    }

    /** Song and clash between rings: a soft beam, or a crackle, between their carriages. */
    private void drawLinks(Canvas c, AttunementGame g, int n, int cx, int cy, float time) {
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                int l = g.link(i, j);
                if (l == 0 || !g.bound(i) || !g.bound(j)) continue;
                double a = -Math.PI / 2 + Math.PI * 0.75 + (i + j) * 0.4;
                double x0 = cx + Math.cos(a) * (radius(i) + 3), y0 = cy + Math.sin(a) * (radius(i) + 3);
                double x1 = cx + Math.cos(a) * (radius(j) - 3), y1 = cy + Math.sin(a) * (radius(j) - 3);
                if (l > 0) Px.capsule(c, x0, y0, x1, y1, 0.6, Px.alpha(0xFF9AF0B0, 0.4 + 0.2 * Math.sin(time * 0.4 + i)));
                else if ((t + i + j) % 6 < 3) {
                    double mx = (x0 + x1) / 2 + ((Px.hash(t, i, j) & 7) - 3.5), my = (y0 + y1) / 2 + ((Px.hash(j, t, i) & 7) - 3.5);
                    Px.capsule(c, x0, y0, mx, my, 0.5, 0xFFFF8A70);
                    Px.capsule(c, mx, my, x1, y1, 0.5, 0xFFFF8A70);
                }
            }
        }
    }

    /** The blank on its spindle, in its metal, a jewel set for each bound ring. */
    private void drawBlank(Canvas c, AttunementGame g, int cx, int cy, int metal) {
        Px.disc(c, cx + 1, cy + 2, 15, 0x70000000);
        Px.disc(c, cx, cy, 15, Px.darker(metal, 0.5));
        Px.disc(c, cx, cy, 14, metal);
        Px.annulus(c, cx, cy, 9, 11, Px.darker(metal, 0.3));
        Px.arc(c, cx, cy, 12, 14, Math.PI * 1.05, Math.PI * 1.7, Px.lighter(metal, 0.5));
        int n = g.rings(), bound = g.boundCount();
        for (int k = 0; k < n; k++) {
            double a = Math.PI * 2 * k / n - Math.PI / 2;
            double x = cx + Math.cos(a) * 5, y = cy + Math.sin(a) * 5;
            Px.disc(c, x, y, 1.6, k < bound ? 0xFFB8FFC8 : Px.darker(metal, 0.6));
        }
        // The notch at the top.
        Px.poly(c, new double[] {cx - 2, cx + 3, cx + 0.5}, new double[] {cy - 15, cy - 15, cy - 11}, 0xFF101114);
    }

    /** The striker hanging over the strike line: a brass clapper on an arm, swinging down when struck. */
    private void drawStriker(Canvas c, int cx, int cy, double outer, float partial) {
        double sw = striker.at(partial);
        double px = cx + 14, py = cy - outer - 10;
        double a = Math.PI - 0.35 + sw * 0.55;
        double ex = px + Math.cos(a) * 16, ey = py + Math.sin(a) * 16;
        Px.disc(c, px, py, 3, ForgeKit.BRASS_DARK);
        Px.capsule(c, px, py, ex, ey, 1.2, ForgeKit.BRASS);
        Px.disc(c, ex, ey, 3.5, missAge < 8 ? 0xFFE0522E : ForgeKit.BRASS_LIGHT);
        Px.disc(c, ex - 1, ey - 1, 1.2, 0xC0FFFFFF);
    }

    /** Each ring's strikes toward binding, as jewels on a brass plate at the side, and how much hold a bound one has left. */
    private void drawSteps(Canvas c, int[] s, AttunementGame g, int[] colours) {
        int sx = s[0] + 6, sy = s[1] + 8, n = g.rings();
        Px.raised(c, sx - 3, sy - 4, 66, n * 12 + 6, 0xFF3A2C1C);
        for (int i = 0; i < n; i++) {
            int y = sy + i * 12;
            Px.disc(c, sx + 3, y + 3, 3, colours[i]);
            for (int k = 0; k < AttunementGame.STEPS; k++) {
                int col = k < g.steps(i) ? (g.bound(i) ? ForgeKit.GOOD : ForgeKit.WARN) : 0xFF1A1610;
                Px.disc(c, sx + 13 + k * 7, y + 3, 2.4, col);
            }
            if (g.bound(i)) {
                double ph = g.phase(i);
                c.fill(sx + 34, y + 1, sx + 58, y + 5, 0xFF1A1610);
                c.fill(sx + 34, y + 2, sx + 34 + (int) Math.round(24 * ph), y + 4, ph < 0.3 ? ForgeKit.BAD : ForgeKit.GOOD);
            }
        }
    }
}
