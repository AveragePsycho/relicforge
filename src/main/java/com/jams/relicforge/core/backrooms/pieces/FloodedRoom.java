package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Something burst a while ago. A room standing a block deep in still water over black carpet, its
 * ceiling stained through and a few tiles fallen in, most of the lamps drowned out. A step at each
 * doorway holds the water in; a few chairs and a desk stand in it where they were left.
 */
public final class FloodedRoom implements Piece {
    @Override public String id() { return "flooded_room"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 8; }
    @Override public int minDepth() { return 8; }
    @Override public int maxWidth() { return 24; }
    @Override public int maxDepth() { return 24; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return switch (mood) {
            case DARK -> 1.3;
            case HALLS, CRAMPED -> 0.8;
            default -> 0.5;
        };
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 2, c.rowZ(0)}; // on the step inside the west doorway
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.of(Tile.CARPET, Tile.MOLD);
        if (ly == 5) {
            boolean lamp = Math.floorMod(u - 2, 5) == 0 && Math.floorMod(v - 2, 5) == 0;
            double r = c.roll(u, v, 1);
            if (lamp) return Tile.of(r < 0.4 ? Tile.LIGHT_DEAD : r < 0.6 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
            return Tile.of(Tile.CEILING, r < 0.04 ? Tile.MISSING : r < 0.5 ? Tile.STAINED : 0);
        }
        if (ly == 1) {
            // The step inside each doorway: water beside an open doorway would pour out through it.
            if (nextToDoorway(c, x, y, z)) return Tile.LEDGE;
            int t = clutter(c, u, v);
            return t >= 0 ? t : Tile.WATER;
        }
        return Tile.AIR;
    }

    /** A few things left standing in the water (waterlogged): chairs turned every which way, a desk. -1 for none. */
    private static int clutter(Ctx c, int u, int v) {
        if (u < 2 || v < 2 || u > c.width - 3 || v > c.depth - 3) return -1;
        double r = c.roll(u, v, 7);
        if (r < 0.025) return Tile.of(Tile.CHAIR, (int) Math.floor(c.roll(u, v, 8) * 4) | Tile.WET);
        if (r < 0.032) return Tile.of(Tile.DESK, (int) Math.floor(c.roll(u, v, 9) * 4) | Tile.WET);
        return -1;
    }

    private static boolean nextToDoorway(Ctx c, int x, int y, int z) {
        return c.doorway(x - 1, y, z) || c.doorway(x + 1, y, z) || c.doorway(x, y, z - 1) || c.doorway(x, y, z + 1);
    }
}
