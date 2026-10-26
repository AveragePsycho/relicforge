package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Glyphs cut by hand that join across cells (design automation/writ-language, "By hand"). A ligature: one glyph's stroke
 * runs to its cell's edge and the next cell's glyph starts from the facing edge at the same point, as if the awl never
 * lifted; the quill reads the pair in one beat, in the way it was drawn. A great glyph: a deed drawn across a whole block
 * face, kept on the face's top-left cell, covering all four. Pure.
 */
public final class WritJoins {
    private WritJoins() {}

    /** How near a slate's edge a stroke's end must come to run over it (outermost dots only). */
    static final double EDGE_U = 0.37, EDGE_V = 0.40;
    /** How far apart two ends may sit along the edge and still meet. */
    static final double MEET_ALONG_ROW = 0.01, MEET_ALONG_COLUMN = 0.05;

    /** Whether {@code a}, in one cell, runs on into {@code b} in the cell {@code (dc, dr)} from it (one step: right, left, down or up). */
    public static boolean fused(Stroke a, Stroke b, int dc, int dr) {
        if (a == null || b == null || a.points().isEmpty() || b.points().isEmpty() || Math.abs(dc) + Math.abs(dr) != 1) return false;
        double[] end = at(a.points().get(a.points().size() - 1)), start = at(b.points().get(0));
        if (dc != 0) return end[0] * dc >= EDGE_U && start[0] * dc <= -EDGE_U && Math.abs(end[1] - start[1]) <= MEET_ALONG_ROW;
        return end[1] * dr >= EDGE_V && start[1] * dr <= -EDGE_V && Math.abs(end[0] - start[0]) <= MEET_ALONG_COLUMN;
    }

    /** A dot's place on its slate, from the centre (u right, v down). */
    private static double[] at(Hex h) {
        double[] uv = Slate.uv(h);
        return new double[] {uv[0] - 0.5, uv[1] - 0.5};
    }

    /**
     * The ligatures among {@code cells}: each cell whose glyph runs on into a neighbour's, to that neighbour. Only cells in
     * {@code glyphs} (read as glyphs, not cracked) join, and never a cell under a great glyph or one {@code skip} names.
     */
    public static Map<Long, Long> ligatures(Map<Long, Stroke> cells, Set<Long> glyphs, Map<Long, Long> great, Set<Long> skip) {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (long k : WritGrid.order(cells.keySet())) {
            if (!glyphs.contains(k) || great.containsKey(k) || skip.contains(k)) continue;
            int c = WritGrid.col(k), r = WritGrid.row(k);
            for (int[] d : List.of(new int[] {1, 0}, new int[] {-1, 0}, new int[] {0, 1}, new int[] {0, -1})) {
                long n = WritGrid.key(c + d[0], r + d[1]);
                if (!glyphs.contains(n) || great.containsKey(n) || skip.contains(n)) continue;
                if (fused(cells.get(k), cells.get(n), d[0], d[1])) {
                    out.put(k, n);
                    break;
                }
            }
        }
        return out;
    }

    /** The top-left cell of the block face cell {@code k} is on. */
    public static long face(long k) {
        int per = WritGrid.PER_BLOCK;
        return WritGrid.key(Math.floorDiv(WritGrid.col(k), per) * per, Math.floorDiv(WritGrid.row(k), per) * per);
    }

    /** The four cells of the block face whose top-left cell is {@code anchor}. */
    public static List<Long> cellsOf(long anchor) {
        int c = WritGrid.col(anchor), r = WritGrid.row(anchor);
        return List.of(anchor, WritGrid.key(c + 1, r), WritGrid.key(c, r + 1), WritGrid.key(c + 1, r + 1));
    }

    /** Each cell under one of the great glyphs whose faces' top-left cells are {@code anchors}, to its anchor. */
    public static Map<Long, Long> covered(Set<Long> anchors) {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (long a : anchors) for (long k : cellsOf(a)) out.put(k, a);
        return out;
    }
}
