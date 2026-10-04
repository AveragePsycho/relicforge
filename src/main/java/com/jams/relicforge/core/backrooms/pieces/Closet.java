package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Bigger on the inside. A plain room with a closet standing in the middle of it, small enough to walk
 * round. Step in and follow the passage round its core: at the first bend a fold moves you, unseen,
 * into a twin of the closet standing in a hall two storeys tall, hidden behind the room's back wall.
 * Walk back round the passage and you're in the room again.
 *
 * <p>The closet is 5 by 5 outside, a U-shaped passage inside (c1 to c7, round a two-block core).
 * The room's closet has its door under c1; the twin has its opening beside c7 instead. In the room, c4
 * onward is a trigger; in the twin, c1 to c3 are. From the bends either side nothing that differs is
 * in view, so the swap can't be seen.
 */
public final class Closet implements Piece {
    /** The room's width; the hall starts past the wall at this u. */
    static final int ROOM = 14;
    /** How far east the twin stands from the closet. */
    static final int TWIN = ROOM + 2;

    @Override public String id() { return "closet"; }
    @Override public int span() { return 2; }
    @Override public int minWidth() { return TWIN + 14; }
    @Override public int minDepth() { return 12; }
    @Override public int maxWidth() { return TWIN + 30; }
    @Override public int maxDepth() { return 22; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.N, 1));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.CRAMPED || mood == BackroomsLayout.Mood.MAZE ? 0.5 : 1.0;
    }

    /** The closet's north-west corner (outer wall), in interior coordinates. */
    static int cu(Ctx c) { return 5; }

    static int cv(Ctx c) { return c.depth / 2 - 2; }

    /**
     * The closet itself, in its own 5 by 5 coordinates (a, b), at height ly above the room's carpet.
     * Returns a tile, or -1 outside it. {@code twin}: the hall's copy, which opens west from c7.
     */
    static int closet(Ctx c, int a, int b, int ly, boolean twin) {
        if (a < 0 || a > 4 || b < 0 || b > 4) return -1;
        int wall = Tile.of(ly == 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern);
        if (ly == 0) return Tile.CARPET;
        if (ly >= 5) return -1;
        boolean passage = (b == 3 && a >= 1 && a <= 3) || (a == 3 && b >= 1 && b <= 3) || (b == 1 && a >= 1 && a <= 3);
        if (passage) {
            if (ly == 4) return a == 2 && b == 1 ? Tile.of(Tile.LIGHT_FLICKER, Tile.DOWN) : Tile.CEILING;
            return Tile.AIR;
        }
        // The door (one wide, two high) on the south face, under c1; the twin's opening instead west of c7.
        if (!twin && a == 1 && b == 4 && ly <= 2) return Tile.AIR;
        if (twin && a == 0 && b == 1 && ly <= 2) return Tile.AIR;
        return wall;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int u = x - c.ix0, v = z - c.iz0, rel = y - c.base(0);
        int top = c.top() - c.base(0);
        boolean hall = u > ROOM;
        if (c.perimeter(x, z)) {
            int t = c.shell(x, y, z);
            // The hall is one space two storeys tall: no bands across its walls, lamps low and high.
            int in = c.inward(x, z);
            if (hall && in >= 0 && (rel == 4 || rel == 9) && Math.floorMod(x + z, 5) == 0) return Tile.wallLight(Tile.LIGHT, in, c.pattern);
            if (hall && rel > 0 && rel < top && (Tile.kind(t) == Tile.CARPET || Tile.kind(t) == Tile.CEILING)) return c.wall(y);
            return t;
        }
        if (u == ROOM) {
            if (rel == 0) return Tile.CARPET;
            return rel >= top ? Tile.CEILING : c.wall(y);
        }
        if (!hall) {
            // The room: a storey high, solid above.
            if (rel > 5) return Tile.FILLER;
            int t = closet(c, u - cu(c), v - cv(c), rel, false);
            if (t >= 0) return t;
            if (rel == 0) return Tile.CARPET;
            if (rel == 5) {
                boolean lamp = Math.floorMod(u - 1, 4) == 0 && Math.floorMod(v - 1, 4) == 0;
                return lamp ? Tile.of(Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
            }
            return Tile.AIR;
        }
        // The hall: two storeys of air, pillars, lamps far overhead.
        int t = closet(c, u - cu(c) - TWIN, v - cv(c), rel, true);
        if (t >= 0) return t;
        if (rel == 0) return Tile.CARPET;
        if (rel == top) {
            boolean lamp = Math.floorMod(u - ROOM - 3, 6) == 0 && Math.floorMod(v - 2, 6) == 0;
            return lamp ? Tile.of(c.roll(u, v, 3) < 0.2 ? Tile.LIGHT_DEAD : Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        boolean pillar = Math.floorMod(u - ROOM - 6, 8) <= 1 && Math.floorMod(v - 4, 8) <= 1 && u < c.width - 2 && v < c.depth - 2
                && Math.abs(u - (cu(c) + TWIN + 2)) > 4;
        if (pillar) {
            // A lamp on each pillar's outer faces, at head height.
            int pu = Math.floorMod(u - ROOM - 6, 8), pv = Math.floorMod(v - 4, 8);
            if (rel == 4 && pu == 0 && pv == 0) return Tile.wallLight(Tile.LIGHT, Tile.W, c.pattern);
            if (rel == 4 && pu == 1 && pv == 1) return Tile.wallLight(Tile.LIGHT, Tile.E, c.pattern);
            return Tile.of(rel == 1 ? Tile.BASEBOARD : Tile.WALL, c.pattern);
        }
        return Tile.AIR;
    }

    @Override
    public void folds(Ctx c, List<Fold> out) {
        double x0 = c.ix0 + cu(c), z0 = c.iz0 + cv(c), y0 = c.base(0) + 1;
        // In the room's closet, past the first bend (c4 to c7: a = 3 column north of c3, and row b = 1).
        out.add(new Fold(x0 + 3, y0, z0 + 1, x0 + 4, y0 + 3, z0 + 3, TWIN, 0, 0));
        out.add(new Fold(x0 + 1, y0, z0 + 1, x0 + 3, y0 + 3, z0 + 2, TWIN, 0, 0));
        // In the twin, before the bend (c1 to c3: row b = 3).
        out.add(new Fold(x0 + TWIN + 1, y0, z0 + 3, x0 + TWIN + 4, y0 + 3, z0 + 4, -TWIN, 0, 0));
    }
}
