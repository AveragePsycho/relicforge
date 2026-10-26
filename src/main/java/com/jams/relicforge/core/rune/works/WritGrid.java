package com.jams.relicforge.core.rune.works;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A writ as the writ language reads it (design automation/writ-language): its wall split into cells, two by two to a
 * block face, and the glyph each cell holds. Cell (c, r) of the block at wall spot (a, b) has c = 2a or 2a + 1 and
 * r = 2b or 2b + 1, so columns run along u (rightward as you face the wall) and rows down it. Pure.
 *
 * @param cells  every cell of the wall
 * @param glyphs what each cell holds that reads as a glyph (scratches and empty cells aren't here)
 * @param seal   the cell the quill starts from, or null when there's no seal on the keystone's face
 * @param fused  ligatures (WritJoins): each cell whose glyph runs on into the next, to that next cell
 * @param great  each cell under a great glyph, to its face's top-left cell (the great deed is in {@code glyphs} at all four)
 */
public record WritGrid(Set<Long> cells, Map<Long, Glyph> glyphs, Long seal, Map<Long, Long> fused, Map<Long, Long> great) {
    public WritGrid {
        cells = Collections.unmodifiableSet(new LinkedHashSet<>(cells));
        glyphs = Collections.unmodifiableMap(new LinkedHashMap<>(glyphs));
        fused = Map.copyOf(fused);
        great = Map.copyOf(great);
    }

    public WritGrid(Set<Long> cells, Map<Long, Glyph> glyphs, Long seal) {
        this(cells, glyphs, seal, Map.of(), Map.of());
    }

    /** This grid with ligatures {@code fused} and great glyphs over {@code great} (only those still on its cells). */
    public WritGrid joined(Map<Long, Long> fused, Map<Long, Long> great) {
        Map<Long, Long> f = new LinkedHashMap<>(), g = new LinkedHashMap<>();
        fused.forEach((a, b) -> {
            if (glyphs.containsKey(a) && glyphs.containsKey(b)) f.put(a, b);
        });
        great.forEach((k, a) -> {
            if (glyphs.containsKey(k)) g.put(k, a);
        });
        return new WritGrid(cells, glyphs, seal, f, g);
    }

    /** Cells to a block face, each way. */
    public static final int PER_BLOCK = 2;

    public static long key(int c, int r) {
        return ((long) c << 32) ^ (r & 0xFFFFFFFFL);
    }

    public static int col(long key) {
        return (int) (key >> 32);
    }

    public static int row(long key) {
        return (int) key;
    }

    /** The cells of the wall {@code wall}. */
    public static Set<Long> cells(Set<WritLattice.Spot> wall) {
        Set<Long> out = new LinkedHashSet<>();
        for (WritLattice.Spot s : wall) {
            for (int i = 0; i < PER_BLOCK; i++) for (int j = 0; j < PER_BLOCK; j++) out.add(key(PER_BLOCK * s.a() + i, PER_BLOCK * s.b() + j));
        }
        return out;
    }

    /** The block a cell is on. */
    public static WritLattice.Spot spot(long key) {
        return new WritLattice.Spot(Math.floorDiv(col(key), PER_BLOCK), Math.floorDiv(row(key), PER_BLOCK));
    }

    /**
     * A grid of {@code wall}'s cells holding {@code glyphs}; its seal is the first seal glyph (in reading order) on the
     * block at spot {@code keystone}. Seals anywhere else read as nothing.
     */
    public static WritGrid of(Set<WritLattice.Spot> wall, Map<Long, Glyph> glyphs, WritLattice.Spot keystone) {
        Set<Long> cells = cells(wall);
        Map<Long, Glyph> kept = new LinkedHashMap<>();
        Long seal = null;
        for (long k : order(glyphs.keySet())) {
            Glyph g = glyphs.get(k);
            if (!cells.contains(k) || g == null) continue;
            if (g.op() == Glyph.Op.SEAL) {
                if (seal != null || keystone == null || !spot(k).equals(keystone)) continue;
                seal = k;
            }
            kept.put(k, g);
        }
        return new WritGrid(cells, kept, seal);
    }

    /** Keys in reading order: row by row from the top, left to right. */
    public static java.util.List<Long> order(java.util.Collection<Long> keys) {
        java.util.List<Long> out = new java.util.ArrayList<>(keys);
        out.sort((x, y) -> row(x) != row(y) ? Integer.compare(row(x), row(y)) : Integer.compare(col(x), col(y)));
        return out;
    }

    public boolean has(int c, int r) {
        return cells.contains(key(c, r));
    }

    public Glyph at(int c, int r) {
        return glyphs.get(key(c, r));
    }
}
