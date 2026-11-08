package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.ResonanceGame;
import com.jams.relicforge.core.workshop.bench.Gauges;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

/**
 * The Resonance Altar and the Soul Font (minigame visual pass): an altar stone seen from above, its rings carved bands of
 * stone inlaid with each element's glass, set in each other like a puzzle box. Each ring carries a crystal for its notch;
 * a brass pointer stands at the top. Turned, a ring eases round with weight and the rings it sings with drift with it. A
 * ring lined up lights its glass and lifts motes; clashing rings throw crackling arcs at each other, and strain cracks the
 * altar from the rim inward, shaking dust loose. The tuning fork's ring wears a gold band that fills as it holds; a tremor
 * shivers the stone before it knocks the rings askew. The centre crystal brightens as the chord comes true.
 */
public final class ResonanceView {
    private final Particles fx;
    private final Spring shake = new Spring(0, 0.4, 0.35);
    private final double[] shown = new double[8], lastShown = new double[8];
    private boolean set;
    private int t;

    public ResonanceView(long seed) {
        fx = new Particles(seed);
    }

    public static int cx(int[] s) {
        return s[0] + 84;
    }

    public static int cy(int[] s) {
        return s[1] + 82;
    }

    public static double radius(int ring) {
        return 16 + ring * 11;
    }

    public void tick(ResonanceGame g, int[] colours, int[] s) {
        t++;
        int n = Math.min(8, g.rings());
        for (int i = 0; i < n; i++) {
            lastShown[i] = shown[i];
            double target = g.angle(i);
            if (!set) shown[i] = target;
            // Ease toward the game's angle the short way round: the ring has weight.
            double d = ((target - shown[i]) % 360 + 540) % 360 - 180;
            shown[i] += d * 0.45;
            if (Math.abs(d) > 30) lastShown[i] = shown[i];
        }
        set = true;
        shake.to(0).tick();
        if (g.tremorIn() == 0) {
            shake.kick(2.5);
            fx.chips(cx(s), cy(s), 0xFF8A8478, 10, 1.6);
        }
        int cx = cx(s), cy = cy(s);
        fx.floor = s[1] + s[3] - 6;
        for (int i = 0; i < n; i++) {
            if (g.alignment(i) >= 0.85 && fx.rand() < 0.25) {
                double a = fx.rand() * Math.PI * 2, r = radius(i);
                fx.add(com.jams.relicforge.core.workshop.bench.Particles.Kind.EMBER, cx + Math.cos(a) * r, cy + Math.sin(a) * r,
                        0, -0.3, 18, 1, Px.lighter(colours[i], 0.4));
            }
        }
        if (g.strain() > 0.5 && fx.rand() < g.strain() * 0.4) fx.dust(cx - 40 + fx.rand() * 80, cy + 50, 4, 0xFF8A8478, 1);
        fx.tick();
    }

    /** {@code colours} each ring's element colour, {@code selected} the ring in hand. */
    public void draw(Canvas c, int[] s, ResonanceGame g, int[] colours, int selected, boolean soul, float partial, float time) {
        int n = Math.min(8, g.rings());
        double near = g.tremorIn() >= 0 ? 1 - g.tremorIn() / (double) ResonanceGame.TELL : 0;
        double jx = Math.sin(time * 5.3) * (near * 1.5 + shake.at(partial)), jy = Math.cos(time * 4.1) * (near * 1.5 + shake.at(partial));
        double cx = cx(s) + jx, cy = cy(s) + jy;
        double outer = radius(n - 1) + 7;
        c.batch(() -> {
            Surfaces.fill(c, soul ? Surfaces.Kind.SLATE : Surfaces.Kind.STONE, s[0], s[1], s[2], s[3], 151);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.5, cx, cy, 130, soul ? 0x3080C8FF : 0x30FFE6A0);
            // The altar stone: a broad round slab, chamfered, with standing stones at its quarters.
            Px.disc(c, cx + 3, cy + 4, outer + 9, 0x70000000);
            Px.disc(c, cx, cy, outer + 9, 0xFF3A3632);
            Px.disc(c, cx, cy, outer + 8, soul ? 0xFF4A5060 : 0xFF6A645A);
            Px.annulus(c, cx, cy, outer + 6, outer + 8, soul ? 0xFF5A6274 : 0xFF7E776A);
            Px.arc(c, cx, cy, outer + 6, outer + 8, Math.PI * 1.05, Math.PI * 1.6, 0x40FFFFFF);
            for (int k = 0; k < 4; k++) {
                double a = Math.PI / 4 + k * Math.PI / 2;
                double sx = cx + Math.cos(a) * (outer + 16), sy = cy + Math.sin(a) * (outer + 14);
                Px.raised(c, (int) sx - 4, (int) sy - 6, 8, 12, soul ? 0xFF4A5060 : 0xFF5E5850);
                double lit = 0.3 + 0.7 * g.meanAlignment();
                c.fill((int) sx - 1, (int) sy - 3, (int) sx + 1, (int) sy + 2, Px.alpha(soul ? 0xFF8AD0FF : 0xFFFFD890, lit * 0.8));
            }
            drawCracks(c, cx, cy, outer + 8, g.strain());
            // The rings, outermost first so the inner sit on top.
            for (int i = n - 1; i >= 0; i--) drawRing(c, g, i, cx, cy, colours[i], i == selected, partial, time);
            drawArcs(c, g, n, cx, cy, time);
            // The pointer at the top, in brass.
            double py = cy - outer - 4;
            Px.poly(c, new double[] {cx - 4, cx + 4, cx}, new double[] {py - 6, py - 6, py + 2}, ForgeKit.EDGE);
            Px.poly(c, new double[] {cx - 3, cx + 3, cx}, new double[] {py - 5, py - 5, py + 1}, ForgeKit.BRASS);
            // The heart crystal.
            double m = g.meanAlignment();
            int heart = soul ? Px.mix(0xFF20304A, 0xFFB8E8FF, m) : Px.mix(0xFF4A3A28, 0xFFFFE6A0, m);
            Px.glow(c, cx, cy, 10 + 8 * m, Px.alpha(heart, 0.4 * m));
            Px.poly(c, new double[] {cx, cx + 5, cx, cx - 5}, new double[] {cy - 8, cy, cy + 8, cy}, Px.darker(heart, 0.3));
            Px.poly(c, new double[] {cx, cx + 4, cx, cx - 4}, new double[] {cy - 7, cy, cy + 7, cy}, heart);
            Px.poly(c, new double[] {cx, cx, cx - 4}, new double[] {cy - 7, cy, cy}, Px.lighter(heart, 0.4));
            fx.draw(c, partial);
            drawReadouts(c, s, g);
        });
    }

    private void drawRing(Canvas c, ResonanceGame g, int i, double cx, double cy, int colour, boolean sel, float partial, float time) {
        double r = radius(i), al = g.alignment(i);
        // The band: dark groove, carved stone face, the element's glass laid in its middle.
        Px.annulus(c, cx, cy, r - 5.5, r + 5.5, 0xFF1E1C1A);
        Px.annulus(c, cx, cy, r - 4.5, r + 4.5, sel ? 0xFF8A8478 : 0xFF6E685E);
        Px.arc(c, cx, cy, r + 3.5, r + 4.5, Math.PI * 1.05, Math.PI * 1.7, 0x50FFFFFF);
        Px.arc(c, cx, cy, r - 4.5, r - 3.5, Math.PI * 0.05, Math.PI * 0.7, 0x40000000);
        int glass = Px.mix(Px.darker(colour, 0.6), colour, 0.3 + 0.7 * al);
        Px.annulus(c, cx, cy, r - 1.5, r + 1.5, glass);
        if (al >= 0.85) Px.annulus(c, cx, cy, r - 2.5, r + 2.5, Px.alpha(Px.lighter(colour, 0.5), 0.25 + 0.15 * Math.sin(time * 0.5 + i)));
        // Carved ticks round it, turning with it.
        double ang = Math.toRadians(lastShown[i] + (shown[i] - lastShown[i]) * partial) - Math.PI / 2;
        for (int k = 0; k < 12; k++) {
            double a = ang + k * Math.PI / 6;
            Px.bar(c, cx, cy, a, r + 2.5, r + 4.5, 0.4, 0x50000000);
        }
        // The tuning fork's band: gold, filling round as it holds.
        if (i == g.forkRing()) {
            var run = g.twistRun();
            Px.annulus(c, cx, cy, r + 4.5, r + 5.5, Px.mix(0xFF6A5420, 0xFFFFD86B, al));
            double fill = run.toward();
            if (fill > 0) Px.arc(c, cx, cy, r + 4.5, r + 5.5, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * fill, 0xFFFFF4B0);
        }
        // The notch: a crystal seated in the band.
        double nx = cx + Math.cos(ang) * r, ny = cy + Math.sin(ang) * r;
        int stone = al >= 0.85 ? 0xFFFFFFFF : Px.lighter(colour, 0.2);
        Px.disc(c, nx + 1, ny + 1, 4, 0x60000000);
        Px.poly(c, new double[] {nx, nx + 3.5, nx, nx - 3.5}, new double[] {ny - 3.5, ny, ny + 3.5, ny}, Px.darker(stone, 0.4));
        Px.poly(c, new double[] {nx, nx + 2.5, nx, nx - 2.5}, new double[] {ny - 2.5, ny, ny + 2.5, ny}, stone);
        c.fill((int) nx - 1, (int) ny - 2, (int) nx, (int) ny - 1, 0xC0FFFFFF);
        if (sel) Px.annulus(c, nx, ny, 4.5, 5.5, 0xC0FFFFFF);
    }

    /** Clashing rings throw jagged arcs between their notches' sides; singing rings are joined by a soft line of light. */
    private void drawArcs(Canvas c, ResonanceGame g, int n, double cx, double cy, float time) {
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean clash = g.clashes(i, j), sing = g.synergise(i, j);
                if (!clash && !sing) continue;
                double a = Math.toRadians(shown[i]) - Math.PI / 2 + (clash ? Math.PI * 0.85 : Math.PI * 1.15) + j * 0.3;
                double r0 = radius(i) + 4, r1 = radius(j) - 4;
                double x0 = cx + Math.cos(a) * r0, y0 = cy + Math.sin(a) * r0, x1 = cx + Math.cos(a) * r1, y1 = cy + Math.sin(a) * r1;
                if (clash) {
                    if ((t + i * 3 + j) % 7 > 3) continue;
                    double px = x0, py = y0;
                    for (int k = 1; k <= 4; k++) {
                        double u = k / 4.0, w = k == 4 ? 0 : ((Px.hash(t + k, i, j) & 7) - 3.5) * 0.8;
                        double x = x0 + (x1 - x0) * u - Math.sin(a) * w, y = y0 + (y1 - y0) * u + Math.cos(a) * w;
                        Px.capsule(c, px, py, x, y, 0.5, 0xFFFF8A70);
                        px = x;
                        py = y;
                    }
                } else {
                    Px.capsule(c, x0, y0, x1, y1, 0.5, Px.alpha(0xFF9AF0B0, 0.4 + 0.2 * Math.sin(time * 0.4 + i + j)));
                }
            }
        }
    }

    /** Strain: cracks spreading in from the slab's rim, longer and more of them as it climbs. */
    private void drawCracks(Canvas c, double cx, double cy, double r, double strain) {
        if (strain <= 0.05) return;
        int count = (int) Math.ceil(strain * 7);
        for (int k = 0; k < count; k++) {
            double a = (Px.hash(k, 1, 41) & 0xFFFF) / 65535.0 * Math.PI * 2;
            double len = Math.min(1, strain * 1.3) * (14 + (Px.hash(k, 2, 41) & 15));
            double x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
            for (int seg = 0; seg < 4; seg++) {
                double b = a + Math.PI + ((Px.hash(k, seg, 43) & 7) - 3.5) * 0.12;
                double nx = x + Math.cos(b) * len / 4, ny = y + Math.sin(b) * len / 4;
                Px.capsule(c, x, y, nx, ny, 0.45, 0xFF141210);
                x = nx;
                y = ny;
            }
        }
    }

    /** The legend tablet's backing, strain and stability, and the clock with the twist's mark. */
    private void drawReadouts(Canvas c, int[] s, ResonanceGame g) {
        int tx = s[0] + 168, ty = s[1] + 4, tw = s[2] - 172, th = 136;
        c.fill(tx + 2, ty + 3, tx + tw + 2, ty + th + 3, 0x60000000);
        c.fill(tx, ty, tx + tw, ty + th, 0xFF1E1C22);
        c.fill(tx + 1, ty + 1, tx + tw - 1, ty + th - 1, 0xFF2E2C34);
        c.fill(tx + 1, ty + 1, tx + tw - 1, ty + 2, 0x30FFFFFF);
        Gauges.plate(c, "=" + Math.round(g.stability() * 100) + "%", tx + tw / 2, ty + th + 6, ForgeKit.GOOD);
        int rx = s[0] + 8, ry = s[1] + s[3] - 10, rw = 150;
        Gauges.rail(c, rx, ry, rw, 4);
        c.fill(rx, ry + 1, rx + (int) Math.round(rw * (1 - g.progress())), ry + 3, 0x80E8D8A0);
        var run = g.twistRun();
        if (run.any() && run.twist != com.jams.relicforge.core.workshop.Twist.LUCKY) {
            int m0 = rx + (int) (rw * (1 - (run.start + run.length) / (double) ResonanceGame.DURATION));
            int m1 = rx + (int) (rw * (1 - run.start / (double) ResonanceGame.DURATION));
            c.fill(m0, ry - 2, Math.max(m0 + 1, m1), ry - 1, 0xFFE0A040);
        }
    }
}
