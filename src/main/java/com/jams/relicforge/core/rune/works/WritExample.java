package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * A writ cut the way the Smith's Guide shows it (design automation/inscriptions/writs-design.md): regular hexagons
 * round the dot (0, 0), spokes to their corners, each word drawn in the middle of its chamber. The guide draws these;
 * the tests read every one back whole, so the book never shows a writ that wouldn't wake. Pure.
 */
public final class WritExample {
    private WritExample() {}

    /**
     * The hub's, ring's and girdle's sizes, in steps, by tier. A Crude ring's two side corners are pulled in a step
     * ({@link #notched}), so it fits a three-wide wheel.
     */
    public static int[] radii(int tier) {
        return tier <= 0 ? new int[] {3, 6, 0} : tier == 1 ? new int[] {3, 9, 0} : new int[] {3, 9, 13};
    }

    /** {@link #radii} of {@code spec}: a narrow one's ring is a Crude one's (notched), its girdle three steps out from it. */
    public static int[] radii(Writs.Spec spec) {
        if (!spec.narrow() || spec.tier() <= 0) return radii(spec.tier());
        return spec.tier() == 1 ? new int[] {3, 6, 0} : new int[] {3, 6, 9};
    }

    /** Whether its ring has its side corners pulled in (a Crude or narrow writ). */
    static boolean notch(Writs.Spec spec) {
        return spec.tier() <= 0 || spec.narrow();
    }

    /**
     * The writ {@code spec} asks for on {@code wall}, its bond (when it needs one) run from a corner of its outermost
     * loop straight out to the wall's edge, the first way round from the right with room.
     */
    public static List<Stroke> on(Writs.Spec spec, WritBook book, RuneBook runes, java.util.Set<WritLattice.Spot> wall) {
        List<Stroke> out = build(spec, book, runes, 0, wall);
        if (!spec.bond()) return out;
        int[] r = radii(spec);
        for (int way = 0; way < 6; way++) {
            int from = spec.loops() > 2 ? r[2] : notch(spec) && way % 3 == 0 ? r[1] - 1 : r[1];
            int to = from;
            int[] d = Hex.DIRS[way];
            while (WritLattice.on(wall, new Hex(d[0] * (to + 1), d[1] * (to + 1)))) to++;
            if (to > from && WritLattice.on(wall, new Hex(d[0] * from, d[1] * from))) {
                out.add(spoke(way, from, to));
                return out;
            }
        }
        return out;
    }

    /** The writ {@code spec} asks for, words looked up in {@code book} and {@code runes}. */
    public static List<Stroke> of(Writs.Spec spec, WritBook book, RuneBook runes) {
        return of(spec, book, runes, 3);
    }

    /**
     * The writ {@code spec} asks for; a grand folio's bond runs {@code bond} steps on past its outermost loop, out to the
     * right (where the wall's edge must be for it to read).
     */
    public static List<Stroke> of(Writs.Spec spec, WritBook book, RuneBook runes, int bond) {
        return build(spec, book, runes, bond, null);
    }

    /** {@link #of}; with a {@code wall}, every word kept on it when it can be. */
    private static List<Stroke> build(Writs.Spec spec, WritBook book, RuneBook runes, int bond, java.util.Set<WritLattice.Spot> wall) {
        int[] r = radii(spec);
        List<Stroke> out = new ArrayList<>();
        if (!spec.eye()) out.add(place(spec.seal(), 0, 0, null, 0, r[0], wall));
        int[] corners = spec.spokes() == 3 ? new int[] {0, 2, 4} : new int[] {0, 1, 2, 3, 4, 5};
        out.add(hexagon(r[0]));
        boolean notch = notch(spec);
        out.add(notch ? notched(r[1]) : hexagon(r[1]));
        if (spec.loops() > 2) out.add(hexagon(r[2]));
        for (int c : corners) out.add(spoke(c, r[0], notch && c % 3 == 0 ? r[1] - 1 : r[1]));
        // Chamber middles clockwise from the top: between the spokes, halfway out.
        double[] mids = spec.spokes() == 3 ? new double[] {60, 300, 180} : new double[] {90, 30, 330, 270, 210, 150};
        for (int k = 0; k < spec.words().size() && k < mids.length; k++) {
            String shape = spec.words().get(k) == null ? null : book.shape(spec.words().get(k), runes);
            if (shape != null) out.add(place(shape, mids[k], (r[0] + r[1]) / 2.0, corners, r[0], notch ? -r[1] : r[1], wall));
        }
        int beads = spec.beads();
        for (int k = 0; k < beads; k++) {
            // The spokes stop at the ring. Beads sit in the girdle's corners, a countersign's three every other one.
            String shape = spec.beadWords() == null ? spec.seal() : book.shape(spec.beadWords().get(k), runes);
            if (shape != null) out.add(place(shape, 360.0 * k / beads, (r[1] + r[2]) / 2.0, null, r[1], r[2], wall));
        }
        if (spec.bond() && bond > 0) {
            int outer = spec.loops() > 2 ? r[2] : notch ? r[1] - 1 : r[1];
            out.add(spoke(0, outer, outer + bond));
        }
        return out;
    }

    /** A closed regular hexagon of {@code radius} steps round (0, 0), its corners on the six lattice ways. */
    public static Stroke hexagon(int radius) {
        List<Hex> pts = new ArrayList<>();
        Hex at = new Hex(radius, 0);
        pts.add(at);
        for (int side = 0; side < 6; side++) {
            for (int s = 0; s < radius; s++) {
                at = at.step(side + 2);
                pts.add(at);
            }
        }
        return new Stroke(pts);
    }

    /** {@link #hexagon} with its corners at the right and left pulled in a step. */
    public static Stroke notched(int radius) {
        List<Hex> pts = new ArrayList<>();
        for (Hex h : hexagon(radius).points()) pts.add(h.r() == 0 && Math.abs(h.q()) == radius ? new Hex(h.q() - Integer.signum(h.q()), 0) : h);
        return new Stroke(pts);
    }

    /** A straight line out along lattice way {@code corner} from the hub's corner to the ring's. */
    public static Stroke spoke(int corner, int from, int to) {
        List<Hex> pts = new ArrayList<>();
        int[] d = Hex.DIRS[corner];
        for (int s = from; s <= to; s++) pts.add(new Hex(d[0] * s, d[1] * s));
        return new Stroke(pts);
    }

    /**
     * {@code shape} drawn with its middle as near as it goes to {@code steps} out along {@code angle} (degrees
     * counter-clockwise from the right), every dot kept between the {@code inner} and {@code outer} hexagons and off
     * the spokes (out along the lattice ways {@code spokes}) when it can be; touching the hexagons when it can't (a
     * Crude writ on a small wheel is tight); as near as it goes when it can't do that either.
     */
    static Stroke place(String shape, double angle, double steps, int[] spokes, int inner, int outer) {
        return place(shape, angle, steps, spokes, inner, outer, null);
    }

    /** {@link #place}, never off {@code wall} (when given) if it can help it. */
    static Stroke place(String shape, double angle, double steps, int[] spokes, int inner, int outer, java.util.Set<WritLattice.Spot> wall) {
        double a = Math.toRadians(angle);
        double[] o = WritLattice.uv(new Hex(0, 0));
        double tx = o[0] + Math.cos(a) * steps * WritLattice.SPACING, ty = o[1] - Math.sin(a) * steps * WritLattice.SPACING;
        Hex near = WritLattice.nearest(tx, ty);
        Stroke best = null;
        int bestFit = Integer.MAX_VALUE;
        double bestD = Double.MAX_VALUE;
        for (int dq = -5; dq <= 5; dq++) {
            for (int dr = -5; dr <= 5; dr++) {
                for (int dir = 0; dir < 6; dir++) {
                    for (String s : new String[] {shape, Stroke.reversed(shape)}) {
                        Stroke st = Stroke.draw(s, new Hex(near.q() + dq, near.r() + dr), dir);
                        if (st.problem() != null) continue;
                        double[] c = Writs.centroid(Writs.uvs(st), false);
                        double d = Math.hypot(c[0] - tx, c[1] - ty);
                        int fit = d >= 2.5 * WritLattice.SPACING ? 2 : fit(st, steps > 0 ? inner : 0, outer, spokes);
                        // A word's middle must fall in its own chamber, as the reader finds chambers (a narrow writ's are tight).
                        if (spokes != null && steps > 0 && off(angle, Math.toDegrees(Math.atan2(-(c[1] - o[1]), c[0] - o[0]))) > 180.0 / spokes.length - 4) {
                            fit = 2;
                        }
                        if (wall != null && st.points().stream().anyMatch(h -> !WritLattice.on(wall, h))) fit = 3;
                        if (fit < bestFit || (fit == bestFit && d < bestD)) {
                            bestFit = fit;
                            bestD = d;
                            best = st;
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * How well {@code st} keeps to its band: 0 with every dot strictly between the {@code inner} and {@code outer}
     * hexagons and off the spokes, 1 touching the hexagons but never past them or on a spoke, 2 otherwise. A negative
     * {@code outer} is a {@link #notched} one.
     */
    private static int fit(Stroke st, int inner, int outer, int[] spokes) {
        boolean notch = outer < 0;
        outer = Math.abs(outer);
        int fit = 0;
        for (Hex h : st.points()) {
            int d = ring(h);
            if (notch && h.r() == 0 && d >= outer - 1) return 2; // the notch, or past it
            if (d > outer || (inner > 0 && d < inner) || onSpoke(h, spokes)) return 2;
            if (d == outer || (inner > 0 && d == inner)) fit = 1;
        }
        return fit;
    }

    /** Degrees between two angles, 0 to 180. */
    private static double off(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 360) % 360);
        return Math.min(d, 360 - d);
    }

    /** Which hexagon round (0, 0) a dot lies on: its distance out in steps. */
    static int ring(Hex h) {
        return (Math.abs(h.q()) + Math.abs(h.r()) + Math.abs(h.q() + h.r())) / 2;
    }

    /** Whether a dot lies on one of the spokes' lattice ways out of (0, 0). */
    private static boolean onSpoke(Hex h, int[] spokes) {
        if (spokes == null) return false;
        for (int c : spokes) {
            int[] d = Hex.DIRS[c];
            for (int k = 0; k <= 32; k++) if (h.q() == d[0] * k && h.r() == d[1] * k) return true;
        }
        return false;
    }
}
