package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * A corridor that never ends. It zigzags east, two wide, the same every {@link #PERIOD} blocks; well
 * short of the far wall a fold carries you back a whole number of periods, so the bends ahead never
 * run out. Turn round and you walk back to the door you came in by.
 */
public final class EndlessHall implements Piece {
    static final int PERIOD = 12, DEPTH = 6;
    /** How far you can see down the zigzag: the fold keeps this much corridor either side of you. */
    static final int VIEW = 14;

    @Override public String id() { return "endless_hall"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 2 * VIEW + PERIOD + 4; }
    @Override public int minDepth() { return DEPTH; }
    @Override public int maxWidth() { return 64; }
    @Override public int maxDepth() { return DEPTH + 6; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.OPEN ? 0.1 : 0.4;
    }

    /** The zigzag: a square wave of two-wide lanes, top (v 0-1), down, bottom (v 4-5), up. */
    static boolean open(int u, int v) {
        if (v < 0 || v >= DEPTH) return false;
        int m = Math.floorMod(u, PERIOD);
        if (m == 4 || m == 5 || m == 10 || m == 11) return true;
        if (v <= 1) return m <= 5 || m >= 10;
        if (v >= 4) return m >= 4;
        return false;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.CARPET;
        if (ly == 5) {
            if (!open(u, v)) return Tile.CEILING;
            int m = Math.floorMod(u, PERIOD);
            if (v == 0 && (m == 1 || m == 2)) return Tile.of(Tile.LIGHT, Tile.DOWN);
            if (v == 5 && (m == 7 || m == 8)) return Tile.of(Tile.LIGHT_DEAD, Tile.DOWN);
            return Tile.CEILING;
        }
        if (open(u, v)) return Tile.AIR;
        return Tile.of(ly == 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern);
    }

    @Override
    public void folds(Ctx c, List<Fold> out) {
        int trigger = c.width - 1 - VIEW;
        int n = (trigger - VIEW) / PERIOD;
        if (n < 1) return;
        double y = c.base(0) + 1;
        // One period deep: anywhere in it lands a whole period or more short of it, never back inside.
        out.add(new Fold(c.ix0 + trigger, y, c.iz0, c.ix0 + trigger + PERIOD, y + 3, c.iz0 + DEPTH, -n * PERIOD, 0, 0));
    }
}
