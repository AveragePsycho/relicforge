package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Generation G5 (quiet wrongness): a room at the wrong scale. Two storeys tall, and in it an office desk and its chair
 * built for something four times your size, out of plain blocks: concrete legs, a laminate top you can walk under, an
 * upholstered seat over your head. Never explained.
 */
public final class OversizedRoom implements Piece {
    @Override public String id() { return "oversized"; }
    @Override public int span() { return 2; }
    @Override public int minWidth() { return 14; }
    @Override public int minDepth() { return 15; }
    @Override public int maxWidth() { return 20; }
    @Override public int maxDepth() { return 20; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, -1), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.OPEN ? 0.4 : 0.2;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 1, c.rowZ(-1)};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int rel = y - c.base(0), top = c.top() - c.base(0);
        if (c.perimeter(x, z)) {
            int t = c.shell(x, y, z);
            // One space two storeys tall: no carpet or ceiling bands across its walls.
            if (rel > 0 && rel < top && (Tile.kind(t) == Tile.CARPET || Tile.kind(t) == Tile.CEILING)) return c.wall(y);
            return t;
        }
        int u = x - c.ix0, v = z - c.iz0;
        if (rel == 0) return Tile.CARPET;
        if (rel == top) {
            boolean lamp = Math.floorMod(u - 2, 5) == 0 && Math.floorMod(v - 2, 5) == 0;
            return lamp ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        int mid = c.width / 2;
        // The desk: eight by four, its top five up, a leg at each corner.
        int du = u - (mid - 4), dv = v - 3;
        if (du >= 0 && du < 8 && dv >= 0 && dv < 4) {
            if (rel == 5) return Tile.of(Tile.LINOLEUM, 0);
            boolean leg = (du == 0 || du == 7) && (dv == 0 || dv == 3);
            if (leg && rel < 5) return Tile.of(Tile.CONCRETE, 0);
            return Tile.AIR;
        }
        // The chair, pushed back from it: three by three, the seat three up, the back to seven.
        int cu = u - (mid - 1), cv = v - 8;
        if (cu >= 0 && cu < 3 && cv >= 0 && cv < 3) {
            if (rel == 3) return Tile.CARPET;
            if (cv == 2 && rel >= 4 && rel <= 7) return Tile.CARPET;
            boolean leg = (cu == 0 || cu == 2) && (cv == 0 || cv == 2);
            if (leg && rel < 3) return Tile.of(Tile.CONCRETE, 0);
        }
        return Tile.AIR;
    }
}
