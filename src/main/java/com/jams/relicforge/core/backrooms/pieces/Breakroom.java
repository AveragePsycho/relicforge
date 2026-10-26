package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Backrooms audit F: a staff breakroom. Vending machines humming along one wall with a water cooler and a bin between
 * them, coat stands and a dead fern along the other, tables with their chairs pushed back in the middle, cream
 * linoleum. The vending machines are searched like any (backrooms.Scavenge): this is where the almond water is.
 */
public final class Breakroom implements Piece {
    @Override public String id() { return "breakroom"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 9; }
    @Override public int minDepth() { return 8; }
    @Override public int maxWidth() { return 16; }
    @Override public int maxDepth() { return 13; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, -1), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return switch (mood) {
            case OPEN, HALLS -> 0.9;
            case DARK -> 0.3;
            default -> 0.6;
        };
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 1, c.rowZ(-1)};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.of(Tile.LINOLEUM, 0);
        if (ly == 5) {
            boolean lamp = Math.floorMod(u - 1, 4) == 0 && Math.floorMod(v - 1, 4) == 0;
            if (!lamp) return Tile.CEILING;
            return Tile.of(c.roll(u, v, 3) < 0.15 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
        }
        if (ly > 2) return Tile.AIR;
        // Against the north wall: vending machines in pairs, a cooler and a bin between.
        if (v == 0 && u >= 2 && u <= c.width - 3) {
            int k = Math.floorMod(u - 2, 4);
            if (k <= 1) return Tile.piece(Tile.LOBBY_FURNITURE, Tile.S, ly == 1 ? Tile.OFU_VENDING : Tile.OFU_VENDING_TOP);
            if (ly == 2) return Tile.AIR;
            return Tile.piece(Tile.LOBBY_FURNITURE, Tile.S, k == 2 ? Tile.OFU_COOLER : Tile.OFU_BIN);
        }
        if (ly == 2) return Tile.AIR;
        // Against the south wall, clear of the doorways in its row: coat stands, a fern.
        if (v == c.depth - 1 || v == c.depth - 2) return Tile.AIR;   // the doorways' row stays clear
        if (v == 1 || u == 0 || u == c.width - 1) return Tile.AIR;
        // Tables (two by one) with a chair at each end, in a grid from (2, 3).
        int tu = Math.floorMod(u - 2, 5), tv = Math.floorMod(v - 3, 3);
        if (u < 2 || u > c.width - 3 || v < 3 || v > c.depth - 4 || tv != 0) {
            if (v == 2 && u == c.width - 2) return Tile.piece(Tile.LOBBY_FURNITURE, Tile.S, Tile.OFU_FERN);
            return Tile.AIR;
        }
        if (u - tu + 3 > c.width - 2) return Tile.AIR;   // no room for a whole table here
        return switch (tu) {
            case 0 -> Tile.of(Tile.CHAIR, c.roll(u, v, 5) < 0.3 ? Tile.N : Tile.E);
            case 1 -> Tile.of(Tile.DESK, Tile.N | Tile.DESK_LEG * Tile.DESK_SECTION);
            case 2 -> Tile.of(Tile.DESK, Tile.N | Tile.DESK_PEDESTAL * Tile.DESK_SECTION);
            case 3 -> Tile.of(Tile.CHAIR, c.roll(u, v, 6) < 0.3 ? Tile.S : Tile.W);
            default -> Tile.AIR;
        };
    }
}
