package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a writ is cut (design automation/inscriptions/writs-design.md): one hex lattice laid across a whole flat wall
 * of frame blocks, four dots to a block, centred on the middle of the writ's anchor block (the block its first line
 * was cut on). Its dots fall wherever they fall on the wall's blocks; a line crosses a seam between two blocks like
 * any other point. A wall is the frame blocks in one plane, joined edge to edge, with their faces open to the air on
 * the writ's side, that belong to a module or touch one (a tablet of frame laid beside a small module).
 *
 * <p>Wall coordinates run as {@link com.jams.relicforge.core.rune.Slate} runs a face's: u to the right as you face the
 * side, v down; on top, u east and v south. A spot (a, b) is the block a steps along u and b along v from the anchor.
 */
public final class WritLattice {
    private WritLattice() {}

    /** One lattice step, in blocks. */
    public static final double SPACING = 0.25;
    /** How close to an open edge of the wall a dot may sit, in blocks. */
    public static final double MARGIN = 0.06;
    /** Furthest a wall reaches from its anchor, each way, in blocks. */
    public static final int REACH = 6;

    /** A block of a wall, as steps along u and v from the anchor. */
    public record Spot(int a, int b) {}

    /** Where dot {@code h} lies on the wall, in blocks from the anchor block's top-left corner: u, v. */
    public static double[] uv(Hex h) {
        return new double[] {0.5 + SPACING * (h.q() + h.r() / 2.0), 0.5 + SPACING * h.r() * Math.sqrt(3) / 2};
    }

    /** The dot nearest wall point (u, v). */
    public static Hex nearest(double u, double v) {
        return Hex.nearest(u - 0.5, v - 0.5, SPACING);
    }

    public static Spot spot(double u, double v) {
        return new Spot((int) Math.floor(u), (int) Math.floor(v));
    }

    /** Whether dot {@code h} lies on the wall, clear of its open edges. */
    public static boolean on(Set<Spot> wall, Hex h) {
        double[] p = uv(h);
        for (double du : new double[] {-MARGIN, MARGIN}) {
            for (double dv : new double[] {-MARGIN, MARGIN}) if (!wall.contains(spot(p[0] + du, p[1] + dv))) return false;
        }
        return true;
    }

    /** Every dot on the wall. */
    public static List<Hex> dots(Set<Spot> wall) {
        List<Hex> out = new ArrayList<>();
        if (wall.isEmpty()) return out;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (Spot s : wall) {
            lo = Math.min(lo, Math.min(s.a(), s.b()));
            hi = Math.max(hi, Math.max(s.a(), s.b()));
        }
        int n = (int) Math.ceil((Math.max(Math.abs(lo), Math.abs(hi)) + 2) / SPACING) + 2;
        for (int r = -n; r <= n; r++) for (int q = -2 * n; q <= 2 * n; q++) if (on(wall, new Hex(q, r))) out.add(new Hex(q, r));
        return out;
    }

    /** The world step for +u and +v on a face on side {@code face}, matching Slate.point. */
    public static Side[] axes(Side face) {
        return switch (face) {
            case NORTH -> new Side[] {Side.WEST, Side.DOWN};
            case SOUTH -> new Side[] {Side.EAST, Side.DOWN};
            case WEST -> new Side[] {Side.SOUTH, Side.DOWN};
            case EAST -> new Side[] {Side.NORTH, Side.DOWN};
            case UP -> new Side[] {Side.EAST, Side.SOUTH};
            case DOWN -> new Side[] {Side.EAST, Side.NORTH};
        };
    }

    /** The block at spot {@code s} of a wall anchored at {@code anchor} on side {@code face}. */
    public static Cell cell(Cell anchor, Side face, Spot s) {
        Side[] ax = axes(face);
        return anchor.step(ax[0], s.a()).step(ax[1], s.b());
    }

    /** The spot block {@code c} is at on the wall, or null when it isn't in the wall's plane. */
    public static Spot spot(Cell anchor, Side face, Cell c) {
        int dx = c.x() - anchor.x(), dy = c.y() - anchor.y(), dz = c.z() - anchor.z();
        if (dx * face.dx + dy * face.dy + dz * face.dz != 0) return null;
        Side[] ax = axes(face);
        return new Spot(dx * ax[0].dx + dy * ax[0].dy + dz * ax[0].dz, dx * ax[1].dx + dy * ax[1].dy + dz * ax[1].dz);
    }

    /**
     * The wall a writ anchored at {@code anchor} on side {@code face} is cut on: frame blocks in the plane joined to the
     * anchor, open on that side, within {@link #REACH}; empty when the anchor can't hold one (not frame, covered, or
     * neither part of the module's blocks {@code module} nor touching them).
     */
    public static Set<Spot> wall(Terrain t, Cell anchor, Side face, Set<Cell> module) {
        Set<Spot> out = new LinkedHashSet<>();
        if (!open(t, anchor, face)) return out;
        Side[] ax = axes(face);
        Deque<Spot> todo = new ArrayDeque<>();
        todo.add(new Spot(0, 0));
        out.add(new Spot(0, 0));
        boolean touches = false;
        while (!todo.isEmpty()) {
            Spot s = todo.poll();
            Cell c = cell(anchor, face, s);
            if (!touches && (module.contains(c) || besides(c, module))) touches = true;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Spot n = new Spot(s.a() + d[0], s.b() + d[1]);
                if (Math.abs(n.a()) > REACH || Math.abs(n.b()) > REACH || out.contains(n)) continue;
                if (!open(t, cell(anchor, face, n), face)) continue;
                out.add(n);
                todo.add(n);
            }
        }
        if (!touches) out.clear();
        return out;
    }

    private static boolean open(Terrain t, Cell c, Side face) {
        return t.frame(c) && !t.solid(c.step(face));
    }

    private static boolean besides(Cell c, Set<Cell> module) {
        for (Side s : Side.values()) if (module.contains(c.step(s))) return true;
        return false;
    }

    /** {@code s} moved by whole blocks: (a, b) in the old anchor's spots is (a - da, b - db) in a new anchor's. */
    public static Set<Spot> shift(Set<Spot> wall, int da, int db) {
        Set<Spot> out = new LinkedHashSet<>();
        for (Spot s : wall) out.add(new Spot(s.a() - da, s.b() - db));
        return out;
    }
}
