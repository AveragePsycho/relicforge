package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * A stairwell that climbs forever. A two-wide stair winds round a square core, rising one storey
 * per lap, with a door onto every floor it passes. Climb from one floor's door and you reach the
 * next floor's; keep climbing and, half a lap on, a fold drops you a storey without a seam, so you
 * pass that same door again, and again. Going down does the same with the door below. The tower
 * stands six floors tall so every lap you might glimpse above or below you is really there; doors
 * on the outer floors lead in, but only the middle two lead out.
 *
 * <p>The lap: 24 steps of path round an 8 by 8 interior (u, v) with a 4 by 4 core, starting at the
 * north-west corner by the doors and going clockwise. Six of them are stairs, all mid-side.
 */
public final class PenroseStair implements Piece {
    /** Floors, and which one (offset) is the middle the folds keep you on. */
    static final int SPAN = 6, MIDDLE = 2;
    static final int SIZE = 8, LAP = 24;
    /** Path indices that are stairs: two on the north side, one east, two south, one west. */
    static final int[] STEPS = {2, 4, 9, 14, 16, 21};
    /** Where the folds sit: the south-east corner, opposite the doors. */
    static final int FOLD_AT = 12;

    @Override public String id() { return "penrose_stair"; }
    @Override public int span() { return SPAN; }
    @Override public int minWidth() { return SIZE; }
    @Override public int minDepth() { return SIZE; }
    @Override public int maxWidth() { return SIZE + 6; }
    @Override public int maxDepth() { return SIZE + 6; }

    @Override
    public List<Entrance> entrances() {
        return java.util.stream.IntStream.range(0, SPAN).mapToObj(f -> new Entrance(f, Tile.W, 0)).toList();
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.OPEN ? 0.4 : 1.0;
    }

    /** The path index of a ring block, or -1 for the core. */
    static int index(int u, int v) {
        if (v <= 1) return u;                      // north side, west to east (corners included)
        if (u >= 6) return 8 + (v - 2);            // east side, north to south (south-east corner included)
        if (v >= 6) return 14 + (5 - u);           // south side, east to west (south-west corner included)
        if (u <= 1) return 20 + (5 - v);           // west side, south to north
        return -1;
    }

    /** Height of the walking surface above the lap's start. */
    static int rise(int i) {
        int h = 0;
        for (int s : STEPS) if (s <= i) h++;
        return h;
    }

    static boolean step(int i) {
        for (int s : STEPS) if (s == i) return true;
        return false;
    }

    /** Which way you walk at path index i (the way a stair there faces). */
    static int heading(int i) {
        if (i < 8) return Tile.E;
        if (i < 14) return Tile.S;
        if (i < 20) return Tile.W;
        return Tile.N;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(MIDDLE) + 1, c.iz0};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, rel = y - c.base(0);
        int wall = Tile.of(Tile.WALL, c.pattern);
        if (rel == c.top() - c.base(0)) return Tile.CEILING;
        if (u >= SIZE || v >= SIZE) return wall;
        int i = index(u, v);
        if (i < 0) {
            // The core, with two lamps on each face for every lap.
            int face = v == 2 && (u == 3 || u == 4) ? Tile.N : u == 5 && (v == 3 || v == 4) ? Tile.E
                    : v == 5 && (u == 3 || u == 4) ? Tile.S : u == 2 && (v == 3 || v == 4) ? Tile.W : -1;
            if (face >= 0) {
                int beside = switch (face) {
                    case Tile.N -> index(u, 1);
                    case Tile.E -> index(6, v);
                    case Tile.S -> index(u, 6);
                    default -> index(1, v);
                };
                if (Math.floorMod(rel - rise(beside) - 3, BackroomsLayout.STOREY) == 0) return Tile.wallLight(Tile.LIGHT, face, c.pattern);
            }
            return wall;
        }
        if (rel == 0) return Tile.LEDGE;
        int h = rise(i);
        int lap = Math.floorDiv(rel - h, BackroomsLayout.STOREY);
        if (Math.floorMod(rel - h, BackroomsLayout.STOREY) != 0 || lap < 0 || lap >= SPAN) return Tile.AIR;
        // The top lap runs into the ceiling: wall it off where there's no headroom left.
        if (rel + 3 > c.top() - c.base(0)) return wall;
        return step(i) ? Tile.of(Tile.STAIR, heading(i)) : Tile.LEDGE;
    }

    @Override
    public void folds(Ctx c, List<Fold> out) {
        double x0 = c.ix0 + 6, z0 = c.iz0 + 6;
        int h = rise(FOLD_AT);
        int s = BackroomsLayout.STOREY;
        // A lap too high: down a storey. A lap too low: up a storey.
        double above = c.base(MIDDLE + 1) + h + 1, below = c.base(MIDDLE - 1) + h + 1;
        out.add(new Fold(x0, above, z0, x0 + 2, above + 3, z0 + 2, 0, -s, 0));
        out.add(new Fold(x0, below, z0, x0 + 2, below + 3, z0 + 2, 0, s, 0));
    }
}
