package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.Rune;

import java.util.ArrayList;
import java.util.List;

/**
 * The Inscription Table: a real rune, traced in one stroke from its green end to its red one by a
 * slightly shaky ghost hand, scored the way the table scores it. A clean trace earns a choice, shown
 * as cards fanning out.
 */
public final class RuneDemo extends Anim {
    private static final int TRACE = 70, SHOW = 60;
    private Rune rune;
    private final List<double[]> samples = new ArrayList<>();
    private int slot, at;
    private double precision = -1;

    public RuneDemo() {
        restart();
    }

    private void restart() {
        rune = Rune.of(0xC0FFEEL, slot, 1.3);
        samples.clear();
        at = 0;
        precision = -1;
    }

    @Override
    public void tick() {
        super.tick();
        at++;
        if (at <= TRACE) {
            double[] p = along(at / (double) TRACE);
            double wob = (slot % 3 == 2 ? 0.05 : 0.018);
            samples.add(new double[]{p[0] + Math.sin(at * 0.7 + slot) * wob, p[1] + Math.cos(at * 0.53 + slot) * wob});
        } else if (precision < 0) {
            precision = rune.precision(samples);
        } else if (at > TRACE + SHOW) {
            slot++;
            restart();
        }
    }

    /** The point {@code f} (0..1) of the way along the stroke. */
    private double[] along(double f) {
        double want = f * rune.length(), sofar = 0;
        for (int i = 1; i < rune.points.size(); i++) {
            double[] a = rune.points.get(i - 1), b = rune.points.get(i);
            double seg = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (sofar + seg >= want) {
                double t = (want - sofar) / seg;
                return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
            }
            sofar += seg;
        }
        return rune.points.get(rune.points.size() - 1);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int size = h - 16, rx = x + 14, ry = y + 8;
        Draw.box(c, rx, ry, size, size, 0xFF2A2230, Draw.FRAME);
        // The rune, faint and wide as the tolerance.
        int thick = Math.max(3, (int) Math.round(rune.tolerance * size * 2));
        for (int i = 1; i < rune.points.size(); i++) {
            double[] a = rune.points.get(i - 1), b = rune.points.get(i);
            Draw.line(c, rx + a[0] * size, ry + a[1] * size, rx + b[0] * size, ry + b[1] * size, 0x40C77DFF, thick);
            Draw.line(c, rx + a[0] * size, ry + a[1] * size, rx + b[0] * size, ry + b[1] * size, 0x90C77DFF, 1);
        }
        double[] s0 = rune.points.get(0), s1 = rune.points.get(rune.points.size() - 1);
        Draw.disc(c, rx + s0[0] * size, ry + s0[1] * size, 3.5, Draw.GOOD);
        Draw.disc(c, rx + s1[0] * size, ry + s1[1] * size, 3.5, Draw.BAD);
        // The trace so far.
        for (int i = 1; i < samples.size(); i++) {
            double[] a = samples.get(i - 1), b = samples.get(i);
            Draw.line(c, rx + a[0] * size, ry + a[1] * size, rx + b[0] * size, ry + b[1] * size, 0xFFFFE08A, 2);
        }
        if (at <= TRACE && !samples.isEmpty()) {
            double[] p = samples.get(samples.size() - 1);
            Draw.cursor(c, (int) (rx + p[0] * size), (int) (ry + p[1] * size), true);
        }
        int lx = rx + size + 16;
        c.text("guide.relicforge.ui.trace", lx, y + 10, Draw.MUTED);
        if (precision >= 0) {
            int choices = Rune.choices(precision);
            c.text("guide.relicforge.ui.precision", lx, y + 26, Draw.TEXT, Math.round(precision * 100) + "%");
            c.text("guide.relicforge.ui.choices", lx, y + 38, choices == 3 ? Draw.GOOD : choices == 2 ? Draw.WARN : Draw.MUTED, choices);
            // The choice cards fan out.
            float f = Math.min(1, (at - TRACE) / 10f);
            for (int k = 0; k < choices; k++) {
                int cx0 = lx + (int) (k * 30 * f), cy0 = y + 56;
                c.fill(cx0, cy0, cx0 + 26, cy0 + 36, 0xFF3A3150);
                c.fill(cx0 + 1, cy0 + 1, cx0 + 25, cy0 + 35, 0xFF241E2E);
                c.fill(cx0 + 5, cy0 + 6, cx0 + 21, cy0 + 8, 0xFFC77DFF);
                c.fill(cx0 + 5, cy0 + 12, cx0 + 17, cy0 + 13, Draw.MUTED);
                c.fill(cx0 + 5, cy0 + 16, cx0 + 19, cy0 + 17, Draw.MUTED);
                c.fill(cx0 + 5, cy0 + 20, cx0 + 14, cy0 + 21, Draw.MUTED);
                if (k == 0 && at > TRACE + 30) Draw.outline(c, cx0 - 1, cy0 - 1, 28, 38, Draw.EMBER);
            }
        }
    }
}
