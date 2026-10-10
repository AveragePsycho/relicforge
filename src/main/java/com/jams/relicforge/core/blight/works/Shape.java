package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Work's blocks, relative to its origin: later puts win, so a shape is drawn coarse to fine (ground, then body, then
 * detail). {@link #cells()} lists them bottom up, nearest the middle first, the order they are built in.
 */
public final class Shape {
    public record Cell(int x, int y, int z, Part part) {}

    private final Map<Long, Cell> cells = new LinkedHashMap<>();

    public static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (z & 0x3FFFFF);
    }

    public void put(int x, int y, int z, Part p) {
        cells.put(key(x, y, z), new Cell(x, y, z, p));
    }

    /** Puts p unless the cell already holds a built block (ground parts never overwrite the body). */
    public void ground(int x, int y, int z, Part p) {
        Cell c = cells.get(key(x, y, z));
        if (c == null || !c.part().built) put(x, y, z, p);
    }

    public void remove(int x, int y, int z) {
        cells.remove(key(x, y, z));
    }

    public Part at(int x, int y, int z) {
        Cell c = cells.get(key(x, y, z));
        return c == null ? null : c.part();
    }

    public int size() {
        return cells.size();
    }

    /** Every cell, bottom up, then outward from the middle. */
    public List<Cell> cells() {
        List<Cell> out = new ArrayList<>(cells.values());
        out.sort(Comparator.comparingInt(Cell::y).thenComparingInt(c -> c.x() * c.x() + c.z() * c.z())
                .thenComparingInt(Cell::x).thenComparingInt(Cell::z));
        return out;
    }

    /** The same shape moved by (dx, dy, dz). */
    public Shape moved(int dx, int dy, int dz) {
        Shape s = new Shape();
        for (Cell c : cells.values()) s.put(c.x() + dx, c.y() + dy, c.z() + dz, c.part());
        return s;
    }

    /** Draws other over this one. */
    public void add(Shape other) {
        for (Cell c : other.cells.values()) put(c.x(), c.y(), c.z(), c.part());
    }

    // --- the Hive's geometry -------------------------------------------------------------------------------

    /**
     * Distance of (x, z) to the middle of a regular n-gon turned by {@code turn} radians, scaled so its flat sides are
     * at 1 for a polygon of inradius 1 (so "d &lt;= r" is the polygon of inradius r).
     */
    public static double poly(double x, double z, int n, double turn) {
        double r = Math.hypot(x, z);
        if (r == 0) return 0;
        double sector = 2 * Math.PI / n;
        double a = Math.atan2(z, x) - turn;
        a = a - Math.floor(a / sector) * sector - sector / 2;
        return r * Math.cos(a);
    }

    /** Whether (x, z) is within {@code slack} blocks of one of the n-gon's corner rays (its spokes, at turn + k * 2pi/n). */
    public static boolean onSpoke(double x, double z, int n, double turn, double slack) {
        double r = Math.hypot(x, z);
        if (r == 0) return true;
        double sector = 2 * Math.PI / n;
        double a = Math.atan2(z, x) - turn;
        double off = a - Math.round(a / sector) * sector;
        return Math.abs(Math.sin(off) * r) <= slack && Math.cos(off) > 0;
    }

    /**
     * Whether (x, z) is on the rim of the n-gon of inradius r: inside it, with a side-neighbour outside, so a rim drawn
     * this way is closed (nothing walks through it).
     */
    public static boolean rim(int x, int z, int n, double turn, double r) {
        if (poly(x, z, n, turn) > r) return false;
        return poly(x + 1, z, n, turn) > r || poly(x - 1, z, n, turn) > r || poly(x, z + 1, n, turn) > r
                || poly(x, z - 1, n, turn) > r;
    }

    /** How far a loop over the n-gon of inradius r has to reach to cover its corners. */
    public static int reach(int n, double r) {
        return (int) Math.ceil(r / Math.cos(Math.PI / n)) + 1;
    }

    /**
     * The inradius of the n-gon whose mean of in- and circumradius is {@code mean}, so a triangle and a heptagon drawn
     * at the same size cover about the same ground (a triangle's corners reach twice its inradius).
     */
    public static double fit(int n, double mean) {
        return 2 * mean / (1 + 1 / Math.cos(Math.PI / n));
    }
}
