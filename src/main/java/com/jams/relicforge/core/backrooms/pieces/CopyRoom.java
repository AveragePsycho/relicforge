package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Backrooms audit F: the copy room. Rows of photocopiers back to back, boxes of paper at the row ends, a buzzing
 * flicker overhead. The machines are all copying the same page. Now and then one copies whoever walks in, and
 * something wearing their face climbs out of it (backrooms.LobbyPieces).
 */
public final class CopyRoom implements Piece {
    @Override public String id() { return "copy_room"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 10; }
    @Override public int minDepth() { return 9; }
    @Override public int maxWidth() { return 18; }
    @Override public int maxDepth() { return 15; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return switch (mood) {
            case CRAMPED, MAZE -> 0.9;
            case DARK -> 0.5;
            default -> 0.6;
        };
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 1, c.rowZ(0)};
    }

    /** Whether row offset {@code v} holds a line of copiers, and which way they face (-1: none). */
    static int row(Ctx c, int v) {
        if (v < 3 || v > c.depth - 4) return -1;
        int k = Math.floorMod(v - 3, 4);
        return k == 0 ? Tile.N : k == 1 ? Tile.S : -1;
    }

    /** Whether a block column holds a copier (the server looks for them to print from). */
    public static boolean copier(Ctx c, int u, int v) {
        return row(c, v) >= 0 && u >= 3 && u <= c.width - 4;
    }

    /** Whether the copiers on row {@code v} face north (their front, where a copy climbs out, is at v - 1). */
    public static boolean facesNorth(Ctx c, int v) {
        return row(c, v) == Tile.N;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.of(Tile.CARPET, c.roll(u, v, 1) < 0.05 ? Tile.MOLD : 0);
        if (ly == 5) {
            boolean lamp = Math.floorMod(u - 1, 3) == 0 && Math.floorMod(v - 1, 4) == 0;
            if (!lamp) return Tile.CEILING;
            double r = c.roll(u, v, 2);
            return Tile.of(r < 0.35 ? Tile.LIGHT_FLICKER : r < 0.5 ? Tile.LIGHT_DEAD : Tile.LIGHT, Tile.DOWN);
        }
        if (ly != 1 && ly != 2) return Tile.AIR;
        int face = row(c, v);
        if (face < 0) return Tile.AIR;
        if (copier(c, u, v)) return ly == 1 ? Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_COPIER) : Tile.AIR;
        // Boxes of paper at the row ends, stacked now and then.
        if (u == 2 || u == c.width - 3) {
            if (ly == 1) return Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_BOXES);
            return c.roll(u, v, 4) < 0.5 ? Tile.piece(Tile.LOBBY_FURNITURE, face, Tile.OFU_BOXES) : Tile.AIR;
        }
        return Tile.AIR;
    }
}
