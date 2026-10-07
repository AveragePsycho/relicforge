package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * A plain room with two staircases that go nowhere: one climbs the back wall to an office door set
 * halfway up it (locked), the other runs along a side wall straight up into the ceiling.
 */
public final class StairsToNowhere implements Piece {
    @Override public String id() { return "stairs_to_nowhere"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 8; }
    @Override public int minDepth() { return 7; }
    @Override public int maxWidth() { return 16; }
    @Override public int maxDepth() { return 16; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.S, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return 0.7;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 1, c.base(0) + 1, c.iz0 + c.depth - 2};
    }

    /** The z of the flight up the back (east) wall to the door. */
    private static int flight(Ctx c) {
        return c.iz0 + c.depth / 2;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0), w = c.width;
        if (c.perimeter(x, z)) {
            // The door halfway up the back wall, over the top of the flight.
            if (x == c.bx1 && z == flight(c) && (ly == 3 || ly == 4)) return Tile.door(ly == 4, Tile.W, false, c.pattern, false);
            return c.shell(x, y, z);
        }
        if (ly == 0) return Tile.CARPET;
        if (ly == 5) {
            // The second flight's top step goes through the ceiling.
            if (v == 0 && u == 5) return Tile.of(Tile.STAIR, Tile.E);
            boolean lamp = Math.floorMod(u - 2, 4) == 0 && Math.floorMod(v - 2, 4) == 0;
            return lamp ? Tile.of(c.roll(u, v, 1) < 0.15 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        // Up the back wall: a stair, a stair on a step, then a landing two high under the door.
        if (z == flight(c)) {
            int k = u - (w - 3); // 0, 1, 2 toward the wall
            if (k >= 0 && ly <= 2) {
                if (ly - 1 < k) return Tile.LEDGE;
                if (ly - 1 == k) return k == 2 ? Tile.LEDGE : Tile.of(Tile.STAIR, Tile.E);
            }
        }
        // Along the north wall, eastward, into the ceiling.
        if (v == 0 && u >= 1 && u <= 5) {
            int k = u - 1; // the step at height k + 1
            if (ly - 1 < k) return Tile.LEDGE;
            if (ly - 1 == k) return Tile.of(Tile.STAIR, Tile.E);
        }
        return Tile.AIR;
    }
}
