package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.workshop.RuneScript;
import com.jams.relicforge.core.workshop.Weave;

import java.util.List;

/**
 * The Inscription Table (rf191): a ghost hand draws a slot's word of runes dot to dot on the lattice. The first is
 * guided (its guide fades once the quill touches it); the second is from memory (glimpsed, then gone). Then the slot
 * offers its candidates, each with its aspect, and the chosen rite takes its place on the binding ring, singing with
 * the might beside it.
 */
public final class RuneDemo extends Anim {
    private static final int STEP = 7, GLIMPSE = 34, VERDICT = 18, CHOOSE = 70;
    private static final String[][] WORD = {{"ward", "when", "qaq"}, {"enemies", "who", "dad"}};
    private static final Weave.Aspect[] CARDS = {Weave.Aspect.MIGHT, Weave.Aspect.RITE, Weave.Aspect.WARD};
    private final List<Stroke> strokes = List.of(RuneScript.place(WORD[0][2]), RuneScript.place(WORD[1][2]));

    /** When each part of the loop starts: rune 0 drawn, rune 1 glimpsed then drawn, choosing. */
    private int drawTicks(int i) {
        return (strokes.get(i).points().size() - 1) * STEP + 4;
    }

    private int start(int i) {
        return i == 0 ? 6 : start(0) + drawTicks(0) + VERDICT + GLIMPSE + 8;
    }

    private int choosing() {
        return start(1) + drawTicks(1) + VERDICT;
    }

    private int loop() {
        return choosing() + CHOOSE;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % loop();
        int size = h - 12, sx = x + 8, sy = y + 6;
        Draw.box(c, sx - 2, sy - 2, size + 4, size + 4, 0xFFE8DCC0, 0xFF6B4A2B);
        for (Hex d : Slate.dots()) {
            double[] p = px(d, sx, sy, size);
            c.fill((int) p[0], (int) p[1], (int) p[0] + 1, (int) p[1] + 1, 0xA0806850);
        }
        int lx = sx + size + 12;
        int rune = t < start(1) - GLIMPSE - 8 ? 0 : t < choosing() ? 1 : 2;
        for (int i = 0; i < 2; i++) {
            Stroke s = strokes.get(i);
            float local = t - start(i);
            boolean memory = i == 1;
            // The guide: shown until the quill touches (then fading); a memory rune's only during its glimpse.
            double alpha;
            if (memory) {
                float g = t - (start(1) - GLIMPSE - 8);
                alpha = g >= 0 && g < GLIMPSE ? Math.min(1, (GLIMPSE - g) / 6.0) : 0;
            } else {
                alpha = local < 0 ? 1 : Math.max(0.15, 1 - local / 40.0);
                if (t >= start(0) + drawTicks(0) + VERDICT) alpha = 0;
            }
            if (alpha > 0) {
                int a = (int) (alpha * 0xC0);
                path(c, s.points(), s.points().size(), 1, a << 24 | 0x7A5AC0, 2, sx, sy, size);
                double[] p0 = px(s.points().get(0), sx, sy, size);
                Draw.disc(c, p0[0], p0[1], 2.5, a << 24 | 0x3FB55A);
            }
            // The ink: drawn dot by dot, then shown in its verdict's colour, then gone.
            if (local >= 0 && local < drawTicks(i) + VERDICT) {
                double upto = Math.min(s.points().size() - 1, local / STEP);
                boolean done = local >= drawTicks(i);
                int ink = done ? (memory ? 0xFFC8901A : 0xFF2A6A3A) : 0xFF1A1020;
                path(c, s.points(), (int) Math.floor(upto) + 1, upto - Math.floor(upto), ink, 2, sx, sy, size);
                if (!done) {
                    double[] at = along(s, upto, sx, sy, size);
                    Draw.cursor(c, (int) at[0], (int) at[1], true);
                } else {
                    Draw.centred(c, memory ? "guide.relicforge.ui.inscribe.over" : "guide.relicforge.ui.inscribe.clean", sx + size / 2, sy + size - 10,
                            memory ? 0xFFFFD86B : Draw.GOOD);
                }
            }
        }
        // Beside it: the rune and how it's shown, the slot's pips; then the choice and the ring.
        if (rune < 2) {
            String[] r = WORD[rune];
            c.text("guide.relicforge.ui.inscribe.rune", lx, y + 8, Draw.MUTED, rune + 1, 2);
            int nx = c.text("rune.relicforge.name." + r[0], lx, y + 20, Draw.WHITE);
            c.text("rune.relicforge.clause." + r[1], lx + nx + 6, y + 20, Draw.MUTED);
            c.text(rune == 0 ? "guide.relicforge.ui.inscribe.guided" : "guide.relicforge.ui.inscribe.memory", lx, y + 32, 0xFFC9A0FF);
        } else {
            float k = t - choosing();
            c.text("guide.relicforge.ui.choices", lx, y + 8, Draw.GOOD, 3);
            for (int i = 0; i < 3; i++) {
                int cx0 = lx + (int) (i * 30 * Math.min(1, k / 10f)), cy0 = y + 22;
                c.fill(cx0, cy0, cx0 + 26, cy0 + 34, 0xFF3A3150);
                c.fill(cx0 + 1, cy0 + 1, cx0 + 25, cy0 + 33, 0xFF241E2E);
                c.fill(cx0 + 1, cy0 + 1, cx0 + 5, cy0 + 33, colour(CARDS[i]));
                c.fill(cx0 + 8, cy0 + 6, cx0 + 22, cy0 + 8, Draw.MUTED);
                c.fill(cx0 + 8, cy0 + 12, cx0 + 19, cy0 + 13, Draw.MUTED);
                c.fill(cx0 + 8, cy0 + 16, cx0 + 21, cy0 + 17, Draw.MUTED);
                if (i == 1 && k > 26) Draw.outline(c, cx0 - 1, cy0 - 1, 28, 36, Draw.EMBER);
            }
        }
        // The slot's pips: guided clean (green), from memory over-inscribed (gold).
        int py = y + 64;
        c.text("guide.relicforge.ui.inscribe.slot", lx, py, Draw.MUTED);
        for (int i = 0; i < 2; i++) {
            boolean done = t >= start(i) + drawTicks(i);
            c.fill(lx + 34 + i * 9, py + 1, lx + 40 + i * 9, py + 7, !done ? 0xFF3A3150 : i == 1 ? 0xFFFFD86B : Draw.GOOD);
        }
        // The binding ring: three slots, the first two already set; the new one sings with its might neighbour.
        int rcx = lx + 90, rcy = y + 92, rr = 18;
        Draw.ring(c, rcx, rcy, rr, 0xFF5B4A7A, 1);
        Weave.Aspect[] ring = {Weave.Aspect.MIGHT, Weave.Aspect.MIGHT, rune == 2 && t - choosing() > 30 ? Weave.Aspect.RITE : null};
        double[][] at = new double[3][];
        for (int i = 0; i < 3; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 3;
            at[i] = new double[]{rcx + Math.cos(a) * rr, rcy + Math.sin(a) * rr};
        }
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            if (ring[i] == null || ring[j] == null) continue;
            int l = Weave.link(ring[i], ring[j]);
            if (l != 0) Draw.line(c, at[i][0], at[i][1], at[j][0], at[j][1], l > 0 ? Draw.GOOD : Draw.BAD, 2);
        }
        for (int i = 0; i < 3; i++) {
            Draw.disc(c, at[i][0], at[i][1], 4.5, 0xFF1E1A26);
            Draw.disc(c, at[i][0], at[i][1], 3.5, ring[i] == null ? 0xFF3A3150 : colour(ring[i]));
        }
        c.text("guide.relicforge.ui.inscribe.weave", lx, y + 86, Draw.MUTED);
    }

    private static int colour(Weave.Aspect a) {
        return switch (a) {
            case MIGHT -> 0xFFE0603A;
            case WARD -> 0xFF7FA8D8;
            case FLOW -> 0xFF5FD4A0;
            case RITE -> 0xFFC77DFF;
        };
    }

    /** The stroke's first {@code n} dots joined, and {@code part} of the way to the next. */
    private static void path(Canvas c, List<Hex> pts, int n, double part, int colour, int width, int sx, int sy, int size) {
        for (int k = 0; k + 1 < Math.min(n, pts.size()); k++) {
            double[] a = px(pts.get(k), sx, sy, size), b = px(pts.get(k + 1), sx, sy, size);
            Draw.line(c, a[0], a[1], b[0], b[1], colour, width);
        }
        if (part > 0 && n < pts.size()) {
            double[] a = px(pts.get(n - 1), sx, sy, size), b = px(pts.get(n), sx, sy, size);
            Draw.line(c, a[0], a[1], a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part, colour, width);
        }
    }

    private static double[] along(Stroke s, double upto, int sx, int sy, int size) {
        int k = (int) Math.floor(upto);
        double f = upto - k;
        double[] a = px(s.points().get(k), sx, sy, size);
        if (k + 1 >= s.points().size()) return a;
        double[] b = px(s.points().get(k + 1), sx, sy, size);
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f};
    }

    private static double[] px(Hex h, int sx, int sy, int size) {
        double[] uv = Slate.uv(h);
        return new double[]{sx + uv[0] * size, sy + uv[1] * size};
    }
}
