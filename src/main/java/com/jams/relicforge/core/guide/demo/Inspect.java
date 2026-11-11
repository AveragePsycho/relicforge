package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.WritScene;

import java.util.List;

/**
 * rf795 (Jams 2026-11-09): what the cursor points at in Ponder's identify mode, worked out without Minecraft: where a ray
 * through the scene crosses a carved face, which writ cell holds that spot, and which rune or groove on a face is nearest.
 */
public final class Inspect {
    private Inspect() {}

    /**
     * Where the ray {@code from} to {@code to} crosses the plane of face {@code face} of the block at {@code pos}: u, v on
     * that face (in blocks from the face's own corner, as {@link Slate#point} lays them, and running on past 1 across a
     * wall), the ray's t (0-1), and the block the hit lies on (x, y, z). Null when the ray runs along the face or misses it
     * between its ends.
     */
    public static double[] onFace(double[] from, double[] to, int[] pos, String face) {
        double[] o = Slate.point(face, 0, 0), pu = Slate.point(face, 1, 0), pv = Slate.point(face, 0, 1);
        int[] n = Slate.normal(face);
        double[] d = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
        double denom = d[0] * n[0] + d[1] * n[1] + d[2] * n[2];
        if (Math.abs(denom) < 1e-9) return null;
        double[] p0 = {pos[0] + o[0], pos[1] + o[1], pos[2] + o[2]};
        double t = ((p0[0] - from[0]) * n[0] + (p0[1] - from[1]) * n[1] + (p0[2] - from[2]) * n[2]) / denom;
        if (t < 0 || t > 1) return null;
        double[] hit = {from[0] + d[0] * t, from[1] + d[1] * t, from[2] + d[2] * t};
        double[] e = {hit[0] - p0[0], hit[1] - p0[1], hit[2] - p0[2]};
        double[] eu = {pu[0] - o[0], pu[1] - o[1], pu[2] - o[2]}, ev = {pv[0] - o[0], pv[1] - o[1], pv[2] - o[2]};
        double u = dot(e, eu) / dot(eu, eu), v = dot(e, ev) / dot(ev, ev);
        // The block the hit lies on: just behind the face, against its normal.
        int bx = (int) Math.floor(hit[0] - n[0] * 1e-3), by = (int) Math.floor(hit[1] - n[1] * 1e-3), bz = (int) Math.floor(hit[2] - n[2] * 1e-3);
        return new double[] {u, v, t, bx, by, bz};
    }

    /**
     * rf803 (Jams 2026-11-10: six topics ran down into Ponder's bottom bar): where topic button {@code i} of {@code n} goes
     * on a Ponder screen {@code height} tall. Ponder stacks them down the left edge 30 apart from y 81 however many there
     * are; here they wrap into a second column (and on) once the next would reach the bar of buttons along the bottom.
     */
    public static int[] tagSpot(int i, int n, int height) {
        int rows = Math.max(1, (height - 126) / 30);
        if (n <= rows) return new int[] {31, 81 + i * 30};
        return new int[] {31 + (i / rows) * 30, 81 + (i % rows) * 30};
    }

    /** The cell of {@code cells} whose square holds wall point (u, v), or -1. A great glyph's square is its whole face. */
    public static int cellAt(List<WritScene.Cell> cells, double u, double v) {
        for (int i = 0; i < cells.size(); i++) {
            double[] c = cells.get(i).corner();
            double s = cells.get(i).span();
            if (u >= c[0] && u < c[0] + s && v >= c[1] && v < c[1] + s) return i;
        }
        return -1;
    }

    /** The stroke of {@code strokes} nearest face point (u, v, 0-1), or -1 with none. */
    public static int strokeAt(List<Stroke> strokes, double u, double v) {
        int best = -1;
        double near = Double.MAX_VALUE;
        for (int i = 0; i < strokes.size(); i++) {
            List<Hex> pts = strokes.get(i).points();
            for (int k = 0; k < pts.size(); k++) {
                double[] a = Slate.uv(pts.get(k)), b = Slate.uv(pts.get(Math.min(k + 1, pts.size() - 1)));
                double dist = segment(u, v, a, b);
                if (dist < near) {
                    near = dist;
                    best = i;
                }
            }
        }
        return best;
    }

    /** How far (u, v) lies from the segment a-b. */
    static double segment(double u, double v, double[] a, double[] b) {
        double du = b[0] - a[0], dv = b[1] - a[1], len = du * du + dv * dv;
        double t = len < 1e-12 ? 0 : Math.max(0, Math.min(1, ((u - a[0]) * du + (v - a[1]) * dv) / len));
        return Math.hypot(u - a[0] - du * t, v - a[1] - dv * t);
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }
}
