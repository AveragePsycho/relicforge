package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * A room hung the wrong way up: carpet overhead, ceiling tiles underfoot with the lamps set into them
 * shining up, baseboards along the top of the walls. Half walls hang from the ceiling with their
 * office doors upside down in them, and a flight of stairs hangs head-down in a corner.
 */
public final class UpsideDownRoom implements Piece {
    @Override public String id() { return "upside_down_room"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 10; }
    @Override public int minDepth() { return 10; }
    @Override public int maxWidth() { return 20; }
    @Override public int maxDepth() { return 20; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return 0.6;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 2, c.base(0) + 1, c.iz0 + 2};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0), w = c.width, d = c.depth;
        // A lining inside the outer wall, its trim along the top.
        boolean lining = u == 0 || u == w - 1 || v == 0 || v == d - 1;
        if (lining) {
            if (ly == 0) return Tile.CEILING;
            if (ly == 5) return Tile.CARPET;
            int px = u == 0 ? c.bx0 : u == w - 1 ? c.bx1 : x, pz = v == 0 ? c.bz0 : v == d - 1 ? c.bz1 : z;
            boolean door = (px != x && c.doorway(px, y, z)) || (pz != z && c.doorway(x, y, pz));
            if (door) return ly == 4 ? c.wall(y) : Tile.AIR;
            return Tile.of(ly == 4 ? Tile.CROWN : Tile.WALL, c.pattern);
        }
        if (ly == 0) {
            boolean lamp = Math.floorMod(u - 2, 5) == 0 && Math.floorMod(v - 2, 5) == 0;
            return lamp ? Tile.of(Tile.LIGHT, Tile.UP) : Tile.CEILING;
        }
        if (ly == 5) return Tile.CARPET;
        // A half wall hanging from the ceiling across the middle, short of both ends, with a door in it upside down.
        int mid = d / 2;
        if (v == mid && u >= 3 && u <= w - 4 && ly >= 2) {
            int door = w / 2;
            if (u == door && (ly == 3 || ly == 4)) return Tile.door(ly == 3, Tile.S, false, c.pattern, true);
            return Tile.of(ly == 4 ? Tile.CROWN : Tile.WALL, c.pattern);
        }
        // Stairs hanging head-down from the ceiling in the far corner.
        if (u >= w - 3 && u <= w - 2) {
            int k = (d - 2) - v;
            if (k >= 0 && k <= 2 && ly == 4 - k) return Tile.of(Tile.STAIR_TOP, Tile.N);
        }
        return Tile.AIR;
    }
}
