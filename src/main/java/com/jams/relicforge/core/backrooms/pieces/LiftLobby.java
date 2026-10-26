package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Backrooms audit F: a lift lobby on two floors, two lift cars side by side in its east wall on each. A car is a
 * dogleg: in at its mouth, along to the back, then round the corner to the right. Round the corner of the north car
 * downstairs you're in the north car upstairs; round the corner of the south car upstairs you're in the south car
 * downstairs. No doors, no buttons, no ride: a fold, placed where nothing that differs between the floors is in view
 * (BackroomsTest.foldsAreSeamless), and you walk out onto a lobby that looks like the one you left.
 */
public final class LiftLobby implements Piece {
    static final int SPAN = 2, CAR = 3, DEEP = 4;

    @Override public String id() { return "lift_lobby"; }
    @Override public int span() { return SPAN; }
    @Override public int minWidth() { return 10; }
    @Override public int minDepth() { return 9; }
    @Override public int maxWidth() { return 14; }
    @Override public int maxDepth() { return 12; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(1, Tile.W, -1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.MAZE ? 0.3 : 0.6;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 1, c.base(0) + 1, c.iz0 + c.depth / 2};
    }

    /** The first v of a car (its mouth's row): the north one, then the south one. */
    static int car(Ctx c, boolean north) {
        return north ? 1 : c.depth - 1 - CAR;
    }

    /** Which car (0 north, 1 south) column (u, v) is open inside, or -1: the mouth row, then the back column round the corner. */
    static int inCar(Ctx c, int u, int v) {
        if (u < c.width - DEEP) return -1;
        for (int k = 0; k < 2; k++) {
            int v0 = car(c, k == 0);
            if (v == v0 || u == c.width - 1 && v > v0 && v < v0 + CAR) return k;
        }
        return -1;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0;
        int rel = y - c.base(0), ly = Math.floorMod(rel, BackroomsLayout.STOREY);
        boolean wallDepth = u >= c.width - DEEP;
        int k = inCar(c, u, v);
        if (ly == 0) return k >= 0 ? Tile.of(Tile.LINOLEUM, 3) : Tile.CARPET;
        if (ly == BackroomsLayout.STOREY - 1) {
            if (wallDepth) return Tile.of(Tile.WALL, c.pattern);   // above the cars' low ceilings
            boolean lamp = Math.floorMod(u - 1, 4) == 0 && Math.floorMod(v - 2, 4) == 0;
            return lamp ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        int wall = Tile.of(ly == 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern);
        if (wallDepth && k < 0) return wall;
        if (k >= 0 && ly == 4) {
            // The car's low ceiling, a lintel over its mouth, one panel lit where it turns.
            if (u == c.width - DEEP) return Tile.of(Tile.WALL, c.pattern);
            return u == c.width - 1 && v == car(c, k == 0) ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        return Tile.AIR;
    }

    @Override
    public void folds(Ctx c, List<Fold> out) {
        int s = BackroomsLayout.STOREY;
        // Round the corner: the back column past the mouth row, out of sight of the lobby and its doorways.
        double x0 = c.ix0 + c.width - 1, x1 = c.ix0 + c.width;
        // The north car up (its upstairs twin has no fold), the south car down (its downstairs twin has none).
        double nz = c.iz0 + car(c, true) + 1, sz = c.iz0 + car(c, false) + 1;
        out.add(new Fold(x0, c.base(0) + 1, nz, x1, c.base(0) + 3, nz + CAR - 1, 0, s, 0));
        out.add(new Fold(x0, c.base(1) + 1, sz, x1, c.base(1) + 3, sz + CAR - 1, 0, -s, 0));
    }
}
