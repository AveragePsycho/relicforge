package com.jams.relicforge.core.visual;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Psychic rune tablets (rf133): stone slabs carved with a glowing glyph that wrench up out of the
 * ground where a psychic power lands, hang in the air drifting round the spot as if held by a mind,
 * then drop and break. An area's edge raises a standing circle of them facing in. Pure maths; the
 * client draws them ({@code client/vfx/RuneTablets}). Distances in blocks, time in ticks.
 *
 * A tablet sits {@code dist} out from the centre at {@code angle}, its face turned {@code yaw} from
 * facing the centre and leaning back by {@code tilt}; held, it circles at {@code orbit} radians a tick
 * and bobs. Its glyph is one or two strokes in face space (x, y each -1..1).
 */
public final class TabletShape {
    private TabletShape() {}

    public static final int RISE_TICKS = 9;
    /** At the end a tablet drops this far over {@link #DROP_TICKS}, then breaks. */
    public static final int DROP_TICKS = 6;

    public record Tablet(double angle, double dist, double width, double height, double thick, double hover,
                         double yaw, double tilt, double orbit, double phase, List<double[]> glyph) {}

    /** A few tablets drifting round an impact, about {@code size} tall. */
    public static List<Tablet> cluster(Random r, double size) {
        List<Tablet> out = new ArrayList<>();
        int n = 3 + r.nextInt(2) + (size > 1.4 ? 1 : 0);
        double start = r.nextDouble() * Math.PI * 2;
        double dir = r.nextBoolean() ? 1 : -1;
        for (int i = 0; i < n; i++) {
            double h = size * (0.55 + r.nextDouble() * 0.3);
            out.add(new Tablet(start + i * Math.PI * 2 / n + (r.nextDouble() - 0.5) * 0.5, size * (0.55 + r.nextDouble() * 0.35),
                    h * (0.6 + r.nextDouble() * 0.15), h, Math.max(0.07, h * 0.12), size * (0.5 + r.nextDouble() * 0.5),
                    (r.nextDouble() - 0.5) * 0.9, (r.nextDouble() - 0.5) * 0.5, dir * (0.012 + r.nextDouble() * 0.01),
                    r.nextDouble() * Math.PI * 2, glyph(r)));
        }
        return out;
    }

    /** A standing circle of tablets around an edge {@code radius} out, faces turned in, hardly moving. */
    public static List<Tablet> circle(Random r, double radius, double size) {
        List<Tablet> out = new ArrayList<>();
        int n = Math.max(5, Math.min(12, (int) Math.round(radius * 1.6)));
        for (int i = 0; i < n; i++) {
            double h = size * (0.8 + r.nextDouble() * 0.3);
            out.add(new Tablet((i + r.nextDouble() * 0.3) / n * Math.PI * 2, radius, h * 0.62, h, Math.max(0.08, h * 0.12),
                    h * 0.5 + 0.25 + r.nextDouble() * 0.2, (r.nextDouble() - 0.5) * 0.15, -0.1 - r.nextDouble() * 0.1,
                    0.0015, r.nextDouble() * Math.PI * 2, glyph(r)));
        }
        return out;
    }

    /**
     * A glyph: one or two strokes walked on a hex grid the way runes are drawn on a slate (straight on,
     * or turning a sixth or a third each step, never straight back), scaled to fill the face.
     */
    public static List<double[]> glyph(Random r) {
        List<List<double[]>> strokes = new ArrayList<>();
        int count = r.nextDouble() < 0.35 ? 2 : 1;
        for (int s = 0; s < count; s++) {
            List<double[]> pts = new ArrayList<>();
            double x = s * 0.9, y = (r.nextDouble() - 0.5) * 0.6;
            int dir = r.nextInt(6);
            pts.add(new double[]{x, y});
            int steps = 4 + r.nextInt(5);
            for (int k = 0; k < steps; k++) {
                if (k > 0) {
                    int[] turns = {0, 0, 1, -1, 2, -2};
                    dir = Math.floorMod(dir + turns[r.nextInt(turns.length)], 6);
                }
                x += Math.cos(dir * Math.PI / 3);
                y += Math.sin(dir * Math.PI / 3);
                pts.add(new double[]{x, y});
            }
            strokes.add(pts);
        }
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (List<double[]> st : strokes) for (double[] p : st) {
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
        }
        double scale = 1.4 / Math.max(1e-6, Math.max(maxX - minX, maxY - minY));
        double cx = (minX + maxX) / 2, cy = (minY + maxY) / 2;
        // Flattened into one list with NaN breaks between strokes, so a record can hold it.
        List<double[]> out = new ArrayList<>();
        for (List<double[]> st : strokes) {
            if (!out.isEmpty()) out.add(new double[]{Double.NaN, Double.NaN});
            for (double[] p : st) out.add(new double[]{(p[0] - cx) * scale, (p[1] - cy) * scale});
        }
        return out;
    }

    /**
     * Where a tablet's centre is {@code age} ticks in, in a field lasting {@code life} ticks:
     * {x, y, z} from the field's centre on the ground, plus its turn about the vertical (radians) and how
     * much its glyph glows (0..1). It wrenches up from below the ground, hangs and circles, then drops.
     */
    public static double[] pose(Tablet t, double age, int life) {
        double rise = Math.min(1, Math.max(0, age / RISE_TICKS));
        rise = 1 - Math.pow(1 - rise, 3);
        double y = -t.height() * 0.6 + (t.hover() + t.height() * 0.6) * rise;
        double drop = age - (life - DROP_TICKS);
        if (drop > 0) y -= 0.5 * 0.06 * drop * drop;
        else y += Math.sin(age * 0.11 + t.phase()) * 0.05 * rise;
        double ang = t.angle() + t.orbit() * age;
        double glow = rise * (0.75 + 0.25 * Math.sin(age * 0.2 + t.phase()));
        if (drop > 0) glow *= 1 + drop * 0.25;
        return new double[]{Math.cos(ang) * t.dist(), y, Math.sin(ang) * t.dist(), ang, Math.min(1.5, glow)};
    }
}
