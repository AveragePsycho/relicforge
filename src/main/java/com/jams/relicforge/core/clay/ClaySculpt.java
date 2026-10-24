package com.jams.relicforge.core.clay;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A design on the sculpting board (core.clay.ClayBook): a lump of clay worked into the design's silhouette one touch at a
 * time before it dries. Pure and immutable.
 *
 * <p>The rules:
 * <ul>
 *   <li>It starts as {@link ClayDesign#lump}: exactly as much clay as the design takes, packed in the middle. Clay is never
 *       added; it's moved. Pick a cell of clay up, then set it on an empty cell touching the rest (corners count).</li>
 *   <li>The clay must hold together: after a move, any bit no longer joined to the main body (by sides or corners)
 *       crumbles away and is lost.</li>
 *   <li>Scoring cuts a line in a cell of clay (an eye, a wing's edge), or smooths one out. A moved cell loses its line.</li>
 *   <li>Every move or score is a touch, and each touch dries it ({@link #wet}). With both hands, a touch is mirrored
 *       across the middle column too, for one touch. Squashing it back into the lump costs {@link #SQUASH} touches.</li>
 *   <li>Its match: the silhouette's cells shared over the cells either has, times 80% plus 20% of how well its lines match.</li>
 * </ul>
 *
 * @param clay    the board's clay (bit row * GRID + col)
 * @param scored  cells with a line scored in them (always clay)
 * @param held    the cell picked up, or -1
 * @param wet     touches left before it sets
 * @param scoring whether a touch scores lines instead of moving clay
 * @param mirror  whether a touch is made with both hands
 */
public record ClaySculpt(String design, long clay, long scored, int held, int wet, boolean scoring, boolean mirror) {

    /** Touches a squash costs. */
    public static final int SQUASH = 2;
    private static final int G = ClayDesign.GRID;
    private static final long ALL = (1L << (G * G)) - 1;

    /** What a touch did, for the runtime's sound. */
    public enum Touch { NONE, PICK, DROP, MOVE, CRUMBLE, SCORE }

    public record Step(ClaySculpt after, Touch touch) {}

    public ClaySculpt {
        clay &= ALL;
        scored &= clay;
        held = held >= 0 && held < G * G && (clay & (1L << held)) != 0 ? held : -1;
        wet = Math.max(0, wet);
    }

    public static ClaySculpt start(ClayDesign d, int wet) {
        return new ClaySculpt(d.id(), d.lump(), 0, -1, wet, false, false);
    }

    public ClayDesign designOf() {
        return ClayDesign.byId(design);
    }

    public boolean cell(int row, int col) {
        return in(row, col) && (clay & bit(row * G + col)) != 0;
    }

    public boolean scoredAt(int row, int col) {
        return in(row, col) && (scored & bit(row * G + col)) != 0;
    }

    public boolean heldAt(int row, int col) {
        return in(row, col) && held == row * G + col;
    }

    public boolean set() {
        return wet <= 0;
    }

    /** A touch on cell (row, col). Refused (unchanged, {@link Touch#NONE}) when it's set or the touch can't be made. */
    public Step touch(int row, int col) {
        if (set() || !in(row, col)) return new Step(this, Touch.NONE);
        int i = row * G + col;
        boolean has = (clay & bit(i)) != 0;
        if (scoring) {
            if (!has) return new Step(this, Touch.NONE);
            boolean cut = (scored & bit(i)) == 0;
            long s = cut ? scored | bit(i) : scored & ~bit(i);
            int m = mirror(i);
            if (mirror && m != i && (clay & bit(m)) != 0) s = cut ? s | bit(m) : s & ~bit(m);
            return new Step(new ClaySculpt(design, clay, s, -1, wet - 1, true, mirror), Touch.SCORE);
        }
        if (held < 0) return has ? new Step(with(clay, scored, i), Touch.PICK) : new Step(this, Touch.NONE);
        if (held == i) return new Step(with(clay, scored, -1), Touch.DROP);
        if (has) return new Step(with(clay, scored, i), Touch.PICK);
        long c = clay & ~bit(held);
        if (!touches(c, i)) return new Step(this, Touch.NONE);
        c |= bit(i);
        long s = scored & ~bit(held);
        int ms = mirror(held), mt = mirror(i);
        if (mirror && ms != held && mt != i && ms != i && mt != held && (c & bit(ms)) != 0 && (c & bit(mt)) == 0) {
            long c2 = c & ~bit(ms);
            if (touches(c2, mt)) {
                c = c2 | bit(mt);
                s &= ~bit(ms);
            }
        }
        long kept = body(c);
        return new Step(new ClaySculpt(design, kept, s, -1, wet - 1, false, mirror), kept == c ? Touch.MOVE : Touch.CRUMBLE);
    }

    /** Back into the lump it started as, its lines smoothed, for {@link #SQUASH} touches. */
    public ClaySculpt squashed() {
        ClayDesign d = designOf();
        return d == null || set() ? this : new ClaySculpt(design, d.lump(), 0, -1, wet - SQUASH, scoring, mirror);
    }

    /** {@code touches} more before it sets, up to {@code max}. */
    public ClaySculpt dampened(int touches, int max) {
        return new ClaySculpt(design, clay, scored, held, Math.min(max, wet + touches), scoring, mirror);
    }

    public ClaySculpt withScoring(boolean on) {
        return new ClaySculpt(design, clay, scored, -1, wet, on, mirror);
    }

    public ClaySculpt withMirror(boolean on) {
        return new ClaySculpt(design, clay, scored, held, wet, scoring, on);
    }

    /** How well it matches its design, 0 to 1. */
    public double match() {
        ClayDesign d = designOf();
        if (d == null || clay == 0) return 0;
        double shape = d.match(clay);
        long want = d.details();
        int either = Long.bitCount(want | scored);
        double lines = either == 0 ? 1 : Long.bitCount(want & scored) / (double) either;
        return shape * (0.8 + 0.2 * lines);
    }

    /** Cells of clay crumbled away (the design's count less what's left). */
    public int lost() {
        ClayDesign d = designOf();
        return d == null ? 0 : Math.max(0, d.cells() - Long.bitCount(clay));
    }

    private ClaySculpt with(long c, long s, int h) {
        return new ClaySculpt(design, c, s, h, wet, scoring, mirror);
    }

    /** The cell mirrored across the middle column. */
    public static int mirror(int i) {
        return i / G * G + (G - 1 - i % G);
    }

    /** Whether cell {@code i} borders any clay in {@code c} (sides or corners). */
    static boolean touches(long c, int i) {
        int r = i / G, k = i % G;
        for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
            if ((dr != 0 || dc != 0) && in(r + dr, k + dc) && (c & bit((r + dr) * G + k + dc)) != 0) return true;
        }
        return false;
    }

    /** The biggest piece of {@code c} joined by sides or corners (ties: the one reaching the earliest cell). */
    public static long body(long c) {
        long left = c, best = 0;
        while (left != 0) {
            int start = Long.numberOfTrailingZeros(left);
            long piece = bit(start), frontier = piece;
            while (frontier != 0) {
                int i = Long.numberOfTrailingZeros(frontier);
                frontier &= ~bit(i);
                int r = i / G, k = i % G;
                for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                    if (!in(r + dr, k + dc)) continue;
                    long b = bit((r + dr) * G + k + dc);
                    if ((c & b) != 0 && (piece & b) == 0) {
                        piece |= b;
                        frontier |= b;
                    }
                }
            }
            if (Long.bitCount(piece) > Long.bitCount(best)) best = piece;
            left &= ~piece;
        }
        return best;
    }

    private static boolean in(int r, int c) {
        return r >= 0 && r < G && c >= 0 && c < G;
    }

    private static long bit(int i) {
        return 1L << i;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("design", design);
        m.put("clay", String.valueOf(clay));
        if (scored != 0) m.put("scored", String.valueOf(scored));
        if (held >= 0) m.put("held", (double) held);
        m.put("wet", (double) wet);
        if (scoring) m.put("scoring", true);
        if (mirror) m.put("mirror", true);
        return m;
    }

    /** Read back from {@link #toMap}, or null if it names no design. */
    public static ClaySculpt fromMap(Object o) {
        if (!(o instanceof Map<?, ?> m) || !(m.get("design") instanceof String d) || ClayDesign.byId(d) == null) return null;
        return new ClaySculpt(d, parse(m.get("clay")), parse(m.get("scored")), m.get("held") instanceof Number n ? n.intValue() : -1,
                m.get("wet") instanceof Number w ? w.intValue() : 0, Boolean.TRUE.equals(m.get("scoring")), Boolean.TRUE.equals(m.get("mirror")));
    }

    private static long parse(Object o) {
        try {
            return o instanceof String s ? Long.parseLong(s) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
