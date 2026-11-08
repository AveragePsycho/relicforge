package com.jams.relicforge.core.workshop.view;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.bench.Particles;
import com.jams.relicforge.core.workshop.bench.Px;
import com.jams.relicforge.core.workshop.bench.Spring;
import com.jams.relicforge.core.workshop.bench.Surfaces;

import java.util.List;

/**
 * The Inscription Table (minigame visual pass): a sheet of vellum tacked to a dark writing desk under a candle, its lattice
 * pricked into it as tiny holes. A quill follows the hand on a spring, leaning with its motion, lifting off the sheet
 * between strokes and dipping its nib when it touches. Ink goes down wet and glossy, beading at each dot, and dries matt
 * behind the nib. The guide is a faint violet chalk tracing that fades; a finished rune glows in its verdict (green, gold
 * over-inscribed) or bleeds red with spattered ink when it breaks. Beside the sheet a leather pad holds the slip the text
 * is written on, with the inkwell and a candle at the desk's back.
 */
public final class InscriptionView {
    private final Particles fx;
    private final Spring qx = Spring.snappy(0), qy = Spring.snappy(0), lift = new Spring(1, 0.35, 0.6);
    private boolean aimed;
    private double lean;

    public InscriptionView(long seed) {
        fx = new Particles(seed);
    }

    /** Where the hand is, and whether the nib is on the sheet. */
    public void quill(double x, double y, boolean down) {
        if (!aimed) {
            qx.set(x);
            qy.set(y);
            aimed = true;
        }
        qx.to(x);
        qy.to(y);
        lift.to(down ? 0 : 1);
    }

    /** A rune finished: {@code verdict} 0 clean, 1 over-inscribed, 2 broken; {@code pts} its ink, dot by dot. */
    public void inked(int verdict, List<double[]> pts) {
        if (pts.isEmpty()) return;
        double[] end = pts.get(pts.size() - 1);
        if (verdict == 2) {
            fx.splash(end[0], end[1], 0xFF2A0E0A, 8, 1.2);
            fx.chips(end[0], end[1], 0xFFB5302A, 4, 0.9);
        } else {
            for (int i = 0; i < pts.size(); i += Math.max(1, pts.size() / 4)) {
                double[] p = pts.get(i);
                fx.glint(p[0], p[1], verdict == 1 ? 0xFFFFD86B : 0xFFB8F0C0);
            }
            if (verdict == 1) fx.sparks(end[0], end[1], 0.08, 4);
        }
    }

    public void tick(int[] s) {
        double vx = qx.vel;
        qx.tick();
        qy.tick();
        lift.tick();
        lean += (Math.max(-0.4, Math.min(0.4, vx * 0.05)) - lean) * 0.3;
        fx.floor = s[1] + s[3] - 4;
        fx.tick();
    }

    /**
     * The desk, the sheet ({@code sheet} x, y, size), the leather pad ({@code pad} x, y, w, h), the lattice ({@code dots},
     * {@code hover} the dot under the hand or null), the guide's path at {@code guideAlpha}, the ink being drawn, and the
     * last rune's ink ({@code last}) {@code age} ticks after it was judged {@code verdict}.
     */
    public void draw(Canvas c, int[] s, int[] sheet, int[] pad, List<double[]> dots, double[] hover, List<double[]> guide, double guideAlpha,
                     List<double[]> ink, boolean drawing, double mx, double my, List<double[]> last, int verdict, int age, boolean quillShown,
                     float partial, float time) {
        int x0 = sheet[0], y0 = sheet[1], w = sheet[2];
        c.batch(() -> {
            Surfaces.fill(c, Surfaces.Kind.DARK_OAK, s[0], s[1], s[2], s[3], 141);
            double flick = 0.85 + 0.15 * Math.sin(time * 0.9) * Math.sin(time * 0.37);
            Surfaces.light(c, s[0], s[1], s[2], s[3], 0.5, x0 + w + 20, s[1] + 10, 190 * flick, 0x40FFD8A0);
            drawSheet(c, x0, y0, w);
            drawPad(c, pad);
            drawProps(c, s, pad, time, flick);
            // The lattice: pricked holes, the one under the hand ringed.
            for (double[] d : dots) {
                c.fill((int) d[0], (int) d[1], (int) d[0] + 1, (int) d[1] + 1, 0xA0806850);
                c.fill((int) d[0] + 1, (int) d[1] + 1, (int) d[0] + 2, (int) d[1] + 2, 0x40FFFFFF);
            }
            if (hover != null) Px.annulus(c, hover[0] + 0.5, hover[1] + 0.5, 2.2, 3.2, 0xC0B08A48);
            // The guide: violet chalk, softly smudged; a green start dot, a rust end dot.
            if (guideAlpha > 0 && guide.size() > 1) {
                path(c, guide, 2.6, Px.alpha(0xFFA07CFF, guideAlpha * 0.25));
                path(c, guide, 1.0, Px.alpha(0xFF7A5AC0, guideAlpha * 0.75));
                double[] a = guide.get(0), b = guide.get(guide.size() - 1);
                Px.disc(c, a[0] + 0.5, a[1] + 0.5, 3, Px.alpha(0xFF3FB55A, guideAlpha * 0.8));
                Px.disc(c, b[0] + 0.5, b[1] + 0.5, 2.2, Px.alpha(0xFFB5523F, guideAlpha * 0.8));
            }
            // The last rune: its ink glowing in its verdict, then drying back to plain ink.
            if (!last.isEmpty() && age < 24) {
                double f = 1 - age / 24.0;
                int col = verdict == 2 ? 0xFFB5302A : verdict == 1 ? 0xFFE0A82A : 0xFF3A9A52;
                if (verdict != 2) path(c, last, 3.2, Px.alpha(col, 0.35 * f));
                path(c, last, 1.3, Px.mix(0xFF1A120C, col, f));
                if (verdict == 2) for (int k = 0; k < last.size(); k += 2) {
                    double[] p = last.get(k);
                    Px.disc(c, p[0] + 0.5 + (Px.hash(k, 1, 2) & 3) - 1.5, p[1] + 1.5 + age * 0.15, 1.4 * f + 0.4, Px.alpha(0xFF5A1410, f));
                }
            }
            // The ink being drawn: wet and glossy near the nib, beaded at each dot.
            if (!ink.isEmpty()) {
                path(c, ink, 1.4, 0xFF1A120C);
                for (int i = 0; i < ink.size(); i++) {
                    double[] p = ink.get(i);
                    boolean wet = i >= ink.size() - 3;
                    Px.disc(c, p[0] + 0.5, p[1] + 0.5, wet ? 2 : 1.6, wet ? 0xFF120A06 : 0xFF2A1C12);
                    if (wet) c.fill((int) p[0], (int) p[1] - 1, (int) p[0] + 1, (int) p[1], 0x80FFFFFF);
                }
                if (drawing) {
                    double[] p = ink.get(ink.size() - 1);
                    Px.capsule(c, p[0] + 0.5, p[1] + 0.5, mx, my, 0.5, 0x501A120C);
                }
            }
            fx.draw(c, partial);
            if (quillShown) drawQuill(c, partial);
        });
    }

    private static void path(Canvas c, List<double[]> pts, double r, int colour) {
        for (int i = 0; i + 1 < pts.size(); i++) {
            double[] a = pts.get(i), b = pts.get(i + 1);
            Px.capsule(c, a[0] + 0.5, a[1] + 0.5, b[0] + 0.5, b[1] + 0.5, r, colour);
        }
    }

    /** The vellum: warm, fibred, darker at the edges, tacked down at the corners. */
    private void drawSheet(Canvas c, int x0, int y0, int w) {
        c.fill(x0 + 2, y0 + 3, x0 + w + 4, y0 + w + 5, 0x60000000);
        c.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + w + 1, 0xFF8A7050);
        c.fill(x0, y0, x0 + w, y0 + w, 0xFFE8DCC0);
        for (int k = 0; k < 220; k++) {
            int x = x0 + (Px.hash(k, 1, 77) & 0x7FFF) % w, y = y0 + (Px.hash(k, 2, 77) & 0x7FFF) % w;
            int len = 1 + (Px.hash(k, 3, 77) & 3);
            c.fill(x, y, Math.min(x0 + w, x + len), y + 1, (k & 1) == 0 ? 0x18704020 : 0x20FFFFFF);
        }
        Px.vignette(c, x0, y0, w, w, 10, 70);
        int[][] tacks = {{x0 + 4, y0 + 4}, {x0 + w - 5, y0 + 4}, {x0 + 4, y0 + w - 5}, {x0 + w - 5, y0 + w - 5}};
        for (int[] t : tacks) {
            Px.disc(c, t[0] + 1, t[1] + 1, 2.4, 0x50000000);
            Px.disc(c, t[0], t[1], 2.2, ForgeKit.BRASS_DARK);
            Px.disc(c, t[0] - 0.5, t[1] - 0.5, 1.2, ForgeKit.BRASS_LIGHT);
        }
    }

    /** The leather pad the slip lies on: tooled border, dark enough for the writing on it. */
    private void drawPad(Canvas c, int[] p) {
        c.fill(p[0] + 2, p[1] + 3, p[0] + p[2] + 3, p[1] + p[3] + 4, 0x60000000);
        c.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], 0xFF1A100A);
        c.fill(p[0] + 1, p[1] + 1, p[0] + p[2] - 1, p[1] + p[3] - 1, 0xFF3A2418);
        for (int x = p[0] + 4; x < p[0] + p[2] - 4; x += 3) {
            c.fill(x, p[1] + 3, x + 1, p[1] + 4, 0x50C89A5A);
            c.fill(x, p[1] + p[3] - 4, x + 1, p[1] + p[3] - 3, 0x50C89A5A);
        }
        for (int y = p[1] + 4; y < p[1] + p[3] - 4; y += 3) {
            c.fill(p[0] + 3, y, p[0] + 4, y + 1, 0x50C89A5A);
            c.fill(p[0] + p[2] - 4, y, p[0] + p[2] - 3, y + 1, 0x50C89A5A);
        }
    }

    /** The inkwell and the candle behind the sheet, at the desk's far corner. */
    private void drawProps(Canvas c, int[] s, int[] pad, float time, double flick) {
        int ix = pad[0] + pad[2] - 16, iy = s[1] + s[3] - 16;
        if (iy > pad[1] + pad[3] + 6) {
            Px.ellipse(c, ix + 1, iy + 6, 9, 3, 0x60000000);
            Px.raised(c, ix - 7, iy - 4, 14, 10, 0xFF2A3038);
            Px.ellipse(c, ix, iy - 4, 6, 2, 0xFF101418);
            Px.ellipse(c, ix - 1, iy - 4.5, 3, 1, 0x60FFFFFF);
        }
        int cx = pad[0] + 10, cy = s[1] + s[3] - 10;
        if (cy > pad[1] + pad[3] + 10) {
            Px.ellipse(c, cx, cy + 2, 8, 2.5, ForgeKit.BRASS_DARK);
            c.fill(cx - 2, cy - 12, cx + 3, cy + 1, 0xFFE8DCB8);
            c.fill(cx - 2, cy - 12, cx - 1, cy + 1, 0xFFFFF4D8);
            double sway = Math.sin(time * 0.8) * 0.8;
            Px.glow(c, cx + sway, cy - 16, 12 * flick, 0x40FFC860);
            Px.ellipse(c, cx + 0.5 + sway, cy - 16, 1.6, 3.5, 0xFFFFC040);
            Px.ellipse(c, cx + 0.5 + sway, cy - 15, 0.8, 2, 0xFFFFF4C0);
        }
    }

    /** The quill: a feather leaning with the hand, its shadow on the sheet, the nib lifting between strokes. */
    private void drawQuill(Canvas c, float partial) {
        double x = qx.at(partial), y = qy.at(partial), up = Math.max(0, Math.min(1, lift.at(partial))) * 7;
        double a = -Math.PI / 3 + lean;
        double ny = y - up;
        // Shadow on the sheet, further off the higher the nib.
        Px.bar(c, x + 2 + up * 0.6, y + 1, a, 0, 50, 0.5, 3.5, 0x30000000);
        // Shaft and vane: a long tapered feather, pale with a darker rachis.
        double[] xs = new double[8], ys = new double[8];
        double cos = Math.cos(a), sin = Math.sin(a), nx = -sin, nyv = cos;
        double[][] prof = {{6, 1}, {16, 4}, {32, 5.5}, {50, 2.5}};
        for (int i = 0; i < 4; i++) {
            xs[i] = x + cos * prof[i][0] + nx * prof[i][1];
            ys[i] = ny + sin * prof[i][0] + nyv * prof[i][1];
            xs[7 - i] = x + cos * prof[i][0] - nx * prof[i][1] * 0.6;
            ys[7 - i] = ny + sin * prof[i][0] - nyv * prof[i][1] * 0.6;
        }
        double[] ox = xs.clone(), oy = ys.clone();
        for (int i = 0; i < 8; i++) {
            ox[i] += 1;
            oy[i] += 1;
        }
        Px.poly(c, ox, oy, 0xFF6A5A48);
        Px.poly(c, xs, ys, 0xFFF0EAE0);
        for (int k = 10; k < 48; k += 3) {
            Px.capsule(c, x + cos * k, ny + sin * k, x + cos * (k + 3) + nx * 3.2, ny + sin * (k + 3) + nyv * 3.2, 0.25, 0x40806850);
        }
        Px.capsule(c, x + cos * 2, ny + sin * 2, x + cos * 52, ny + sin * 52, 0.6, 0xFFA89878);
        // The nib, inked.
        Px.capsule(c, x, ny, x + cos * 6, ny + sin * 6, 0.7, 0xFF3A2A1E);
        Px.disc(c, x, ny, 0.8, 0xFF0E0806);
    }
}
