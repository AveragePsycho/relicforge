package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Backrooms audit F: the Shaft. A square well open through six floors, a landing of carpet round it on each, a door
 * onto every one. The air in it is thick (backrooms.LobbyPieces: you sink slowly), and fall past the bottom floor and a
 * fold puts you back at the top, falling still, without a seam. On the four middle floors a corner of the well has a
 * ledge (a different corner on each) to steer onto; or drift to the rim of any landing and step off.
 */
public final class Shaft implements Piece {
    static final int SPAN = 6, RING = 3;

    @Override public String id() { return "shaft"; }
    @Override public int span() { return SPAN; }
    @Override public int minWidth() { return 2 * RING + 5; }
    @Override public int minDepth() { return 2 * RING + 5; }
    @Override public int maxWidth() { return 2 * RING + 8; }
    @Override public int maxDepth() { return 2 * RING + 8; }

    @Override
    public List<Entrance> entrances() {
        return java.util.stream.IntStream.range(0, SPAN).mapToObj(f -> new Entrance(f, Tile.W, 0)).toList();
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.OPEN || mood == BackroomsLayout.Mood.DARK ? 0.6 : 0.35;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(2) + 1, c.iz0};
    }

    /** Whether (u, v) is in the well. */
    public static boolean well(Ctx c, int u, int v) {
        return u >= RING && u <= c.width - 1 - RING && v >= RING && v <= c.depth - 1 - RING;
    }

    /** The ledge in the well on floor offset {@code f}: a 2 by 2 corner on the four middle floors only. */
    static boolean ledge(Ctx c, int f, int u, int v) {
        if (f <= 0 || f >= SPAN - 1) return false;
        int corner = (f - 1) & 3;
        boolean west = corner == 0 || corner == 3, north = corner < 2;
        int u0 = west ? RING : c.width - 1 - RING - 1, v0 = north ? RING : c.depth - 1 - RING - 1;
        return u >= u0 && u <= u0 + 1 && v >= v0 && v <= v0 + 1;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0;
        if (y == c.top()) return Tile.CEILING;
        int rel = y - c.base(0), f = Math.floorDiv(rel, BackroomsLayout.STOREY), ly = Math.floorMod(rel, BackroomsLayout.STOREY);
        boolean well = well(c, u, v);
        if (ly == 0) return well ? (ledge(c, f, u, v) ? Tile.LEDGE : Tile.AIR) : Tile.CARPET;
        if (ly == BackroomsLayout.STOREY - 1) {
            if (well) return Tile.AIR;
            boolean lamp = (u == 1 || u == c.width - 2) && Math.floorMod(v - 1, 4) == 0;
            return lamp ? Tile.of(c.roll(u, v, f) < 0.3 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        return Tile.AIR;
    }

    @Override
    public void folds(Ctx c, List<Fold> out) {
        // Down past the bottom floor: back to the top one, the same spot in the well, still falling.
        double x0 = c.ix0 + RING, z0 = c.iz0 + RING, x1 = c.ix0 + c.width - RING, z1 = c.iz0 + c.depth - RING;
        double y0 = c.base(0) - 1, y1 = c.base(0) + 2;
        out.add(new Fold(x0, y0, z0, x1, y1, z1, 0, (SPAN - 1) * BackroomsLayout.STOREY, 0));
    }
}
