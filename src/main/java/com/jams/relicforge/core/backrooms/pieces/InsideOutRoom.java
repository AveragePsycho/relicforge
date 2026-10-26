package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Generation G5 (quiet wrongness): a room put together inside out. Carpet up the walls, wallpaper underfoot, and in the
 * middle of one wall a door that opens onto that wall. Never explained. The lining stands one block in from the
 * room's own wall and leaves the doorways' fronts clear, so the corridors outside see nothing odd.
 */
public final class InsideOutRoom implements Piece {
    @Override public String id() { return "inside_out"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 8; }
    @Override public int minDepth() { return 8; }
    @Override public int maxWidth() { return 14; }
    @Override public int maxDepth() { return 12; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.S, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return 0.25;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 2, c.base(0) + 1, c.iz0 + 2};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.of(Tile.WALL, c.pattern);
        if (ly == 5) {
            boolean lamp = Math.floorMod(u - 2, 4) == 0 && Math.floorMod(v - 2, 4) == 0;
            return lamp ? Tile.of(c.roll(u, v, 1) < 0.2 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        boolean ring = u == 0 || v == 0 || u == c.width - 1 || v == c.depth - 1;
        int mid = c.width / 2;
        if (!ring && !(v == 1 && u == mid)) return Tile.AIR;
        // Clear in front of a doorway (the doorway is the perimeter block beside this one).
        if (ly <= 3) {
            if (u == 0 && c.doorway(x - 1, y, z) || u == c.width - 1 && c.doorway(x + 1, y, z)
                    || v == 0 && c.doorway(x, y, z - 1) || v == c.depth - 1 && c.doorway(x, y, z + 1)) return Tile.AIR;
        }
        // The door to nowhere, in the middle of the north lining, facing in, with the lining's carpet behind it.
        if (v == 1 && u == mid && (ly == 1 || ly == 2)) return Tile.door(ly == 2, Tile.S, false, c.pattern, false);
        return ring ? Tile.CARPET : Tile.AIR;
    }
}
