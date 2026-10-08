package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Stroke;

import java.util.List;

/**
 * Armour and flesh awling, side by side. Left: runes engraved in a breastplate, full of the focus's colour; a
 * creature strikes, the runes flare and the focus's hit throws it back, and the charge drops. Right: runes cut
 * as scars into a bare chest, the last hearts greyed by their tax; an arrow wounds the bearer, the scars flare,
 * a little blood is spent and the wound closes.
 */
public final class BodyDemo extends Anim {
    private static final int ROUND = 160, STRIKE = 70, ARROW = 100;
    /** Struck, Enemies, Emit; Wounded, Mend (the shipped shapes). */
    private static final String[] WORN = {"eae", "dad", "qwq"}, FLESH = {"dqdq", "wqwq"};
    private static final int SKIN = 0xFFC69680, IRON = 0xFFB8BEC6, IRON_DARK = 0xFF7C838C, FOCUS = 0xFF6FB8FF, SCAR = 0xFF4A0E0E,
            WELT = 0xFFE09A90, BLOOD = 0xFFD02828;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        int ground = y + h - 10;
        c.fill(x, ground, x + w, ground + 2, 0xFF4A4038);
        c.fill(x + w / 2, y + 4, x + w / 2 + 1, ground - 4, Draw.FRAME);
        Draw.pill(c, "guide.relicforge.ui.rune.armour", x + w / 4, y + 4, IRON);
        Draw.pill(c, "guide.relicforge.ui.rune.flesh", x + w * 3 / 4, y + 4, BLOOD);
        armour(c, x, y + 18, w, ground, t);
        flesh(c, x + w / 2, y + 18, w, ground, t);
    }

    private static void armour(Canvas c, int x, int top, int w, int ground, float t) {
        int cx = x + w / 4 + 10, u = 3;
        float since = t - STRIKE;
        float flare = since >= 0 && since < 20 ? 1 - since / 20 : 0;
        float charge = since < 0 ? 1 : 0.72f;
        figure(c, cx, ground, u, true);
        // The breastplate's runes: a dark cut, a bright lip, the focus's colour as deep as the charge.
        runes(c, cx - 4 * u + 2, ground - 24 * u + 2, 8 * u - 4, 12 * u - 4, WORN, 0xFF1C1A1E, 0xFFE8E4D8,
                Draw.lerp(Draw.lerp(0xFF1C1A1E, FOCUS, 0.4 + 0.6 * charge), 0xFFFFFFFF, flare * 0.6), charge);
        Draw.bar(c, cx - 12, top, 24, 3, charge, FOCUS);
        // A creature walks in and strikes; the focus's hit throws it back.
        float walk = Math.min(1, t / STRIKE);
        int zx = (int) (x + 6 + walk * (cx - 3 * u - 14 - x - 6) - (since > 0 ? Math.min(1, since / 10) * 16 : 0));
        boolean hurt = since >= 0 && since < 12;
        c.fill(zx - 4, ground - 24, zx + 4, ground - 9, hurt ? 0xFFE0524D : 0xFF4E7A44);
        c.fill(zx - 3, ground - 30, zx + 3, ground - 24, hurt ? 0xFFF08070 : 0xFF6A9A5A);
        c.fill(zx - 4, ground - 9, zx - 1, ground, 0xFF3A4E7A);
        c.fill(zx + 1, ground - 9, zx + 4, ground, 0xFF3A4E7A);
        float swing = since > -8 && since < 0 ? (since + 8) / 8 : 0;
        c.fill(zx + 4, ground - 22, zx + 4 + (int) (4 + swing * 6), ground - 19, 0xFF6A9A5A);
        if (flare > 0) {
            Draw.line(c, cx, ground - 18 * u, zx + 2, ground - 18, Draw.alpha(FOCUS, flare), 2);
            Draw.sparkle(c, zx + 2, ground - 18, 6, Draw.alpha(0xFFFFFFFF, flare));
            Draw.sparkle(c, cx, ground - 18 * u, 5 + (int) (flare * 4), Draw.alpha(FOCUS, flare));
        }
    }

    private static void flesh(Canvas c, int x, int top, int w, int ground, float t) {
        int cx = x + w / 4 - 6, u = 3;
        float since = t - ARROW;
        float flare = since >= 4 && since < 24 ? 1 - (since - 4) / 20 : 0;
        figure(c, cx, ground, u, false);
        int pulse = Draw.lerp(SCAR, BLOOD, 0.25 + 0.15 * Math.sin(t * 0.2) + 0.6 * flare);
        runes(c, cx - 4 * u + 3, ground - 24 * u + 4, 8 * u - 6, 12 * u - 8, FLESH, SCAR, WELT, pulse, 1);
        // Hearts: ten, the last two greyed by the runes' tax. The arrow takes four; the cut takes half of one; Mend gives four back.
        float hp = since < 0 ? 7 : since < 4 ? 3 : since < 10 ? 2.5f : Math.min(6.5f, 2.5f + (since - 10) / 6f);
        int hx = cx - 25, hy = top;
        for (int i = 0; i < 10; i++) {
            int col = i >= 8 ? 0xFF4A4458 : i + 1 <= hp ? BLOOD : i + 0.5f <= hp ? 0xFF8A2020 : 0xFF2A1A1A;
            c.fill(hx + i * 5, hy, hx + i * 5 + 4, hy + 4, col);
        }
        // The arrow.
        if (since > -12 && since < 4) {
            float k = (since + 12) / 16;
            int ax = (int) (x + w / 2 - 18 - k * (x + w / 2 - 18 - cx - 3 * u));
            Draw.line(c, ax, ground - 17 * u, ax + 12, ground - 17 * u, 0xFFC8A060, 2);
            c.fill(ax + 10, ground - 17 * u - 2, ax + 13, ground - 17 * u + 3, 0xFFE8E4D8);
        }
        if (flare > 0) {
            Draw.sparkle(c, cx, ground - 18 * u, 5 + (int) (flare * 5), Draw.alpha(BLOOD, flare));
            for (int d = 0; d < 6; d++) {
                float k = Math.min(1, (since - 4) / 14f);
                int px = cx - 8 + d * 3, py = (int) (ground - 17 * u + k * k * 40 + d % 3 * 2);
                if (py < ground) c.fill(px, py, px + 2, py + 2, Draw.alpha(BLOOD, 1 - k));
            }
        }
    }

    /** A front-on figure: armoured, or bare-chested. */
    private static void figure(Canvas c, int cx, int ground, int u, boolean armoured) {
        int legs = armoured ? IRON_DARK : 0xFF3A3A8A, body = armoured ? IRON : SKIN;
        c.fill(cx - 4 * u, ground - 12 * u, cx, ground, legs);
        c.fill(cx, ground - 12 * u, cx + 4 * u, ground, Draw.lerp(legs, 0xFF000000, 0.15));
        c.fill(cx - 4 * u, ground - 24 * u, cx + 4 * u, ground - 12 * u, body);
        c.fill(cx - 8 * u, ground - 24 * u, cx - 4 * u, ground - 13 * u, armoured ? IRON_DARK : SKIN);
        c.fill(cx + 4 * u, ground - 24 * u, cx + 8 * u, ground - 13 * u, armoured ? IRON_DARK : Draw.lerp(SKIN, 0xFF000000, 0.12));
        c.fill(cx - 4 * u, ground - 32 * u, cx + 4 * u, ground - 24 * u, SKIN);
        c.fill(cx - 4 * u, ground - 32 * u, cx + 4 * u, ground - 30 * u, armoured ? IRON : 0xFF4A2E1A);
        c.fill(cx - 2 * u, ground - 28 * u, cx - u, ground - 27 * u, 0xFF2A2A40);
        c.fill(cx + u, ground - 28 * u, cx + 2 * u, ground - 27 * u, 0xFF2A2A40);
        if (armoured) Draw.outline(c, cx - 4 * u, ground - 24 * u, 8 * u, 12 * u, IRON_DARK);
    }

    /** Runes in a box {@code side} wide and {@code tall} high, one under another: an edge, the cut, and its fill (as much as {@code fill} of them). */
    private static void runes(Canvas c, int x0, int y0, int side, int tall, String[] shapes, int cut, int lip, int fill, float share) {
        int n = shapes.length;
        double cell = tall / (double) n;
        for (int i = 0; i < n; i++) {
            List<Hex> pts = Stroke.draw(shapes[i], new Hex(0, 0), 0).points();
            double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
            for (Hex p : pts) {
                double[] s = p.screen(1);
                minX = Math.min(minX, s[0]);
                maxX = Math.max(maxX, s[0]);
                minY = Math.min(minY, s[1]);
                maxY = Math.max(maxY, s[1]);
            }
            double step = Math.min(7, Math.min((side - 2) / Math.max(1e-6, maxX - minX), (cell - 3) / Math.max(1e-6, maxY - minY)));
            double ox = x0 + side / 2.0 - (minX + maxX) / 2 * step, oy = y0 + cell * i + cell / 2 - (minY + maxY) / 2 * step;
            boolean lit = (i + 1) / (double) n <= share + 1e-6;
            for (int k = 0; k + 1 < pts.size(); k++) {
                double[] a = pts.get(k).screen(step), b = pts.get(k + 1).screen(step);
                Draw.line(c, ox + a[0], oy + a[1] + 1, ox + b[0], oy + b[1] + 1, lip, 1);
                Draw.line(c, ox + a[0], oy + a[1], ox + b[0], oy + b[1], lit ? fill : cut, 1);
            }
        }
    }
}
