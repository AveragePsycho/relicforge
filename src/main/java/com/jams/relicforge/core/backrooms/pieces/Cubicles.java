package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * An office floor nobody works on: double rows of cubicles back to back behind chest-high partitions,
 * a desk, a chair and a dead monitor in each. Now and then a monitor is still on. Aisles two blocks
 * wide run round the farm and between its row pairs.
 *
 * <p>Cubicles are 3 by 3 inside on a 4-block pitch. A row pair is 9 deep (outer partition, cubicle,
 * spine, cubicle, outer partition), on an 11-block pitch with its aisle; where only one row fits, it
 * stands alone against its spine. Each cubicle opens onto the aisle through a gap in the middle of its
 * outer partition, its desk along the spine.
 */
public final class Cubicles implements Piece {
    static final int EDGE = 2, PITCH_U = 4, PAIR = 9, PITCH_V = 11;

    @Override public String id() { return "cubicles"; }
    @Override public int span() { return 1; }
    @Override public int minWidth() { return 2 * EDGE + 5; }
    @Override public int minDepth() { return 2 * EDGE + 5; }
    @Override public int maxWidth() { return 30; }
    @Override public int maxDepth() { return 30; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1), new Entrance(0, Tile.S, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return switch (mood) {
            case OPEN -> 1.5;
            case HALLS -> 1.0;
            default -> 0.4;
        };
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0, c.base(0) + 1, c.iz0};
    }

    /** Cubicles across: the last partition line stays an aisle short of the far wall. */
    static int across(int width) {
        return Math.max(0, (width - 2 * EDGE - 1) / PITCH_U);
    }

    /** Row pairs down the room, and whether one more lone row fits after them. */
    static int pairs(int depth) {
        return Math.max(0, (depth - 2 * EDGE - PAIR + PITCH_V) / PITCH_V);
    }

    static boolean loneRow(int depth) {
        int used = EDGE + pairs(depth) * PITCH_V;
        return used + 5 <= depth - EDGE;
    }

    /**
     * What's at interior (u, v) one block over the carpet: AIR, a furniture tile, or -1 for a partition.
     * The layer over that (ly 2) only ever holds a monitor, see {@link #tile}.
     */
    static int furniture(Ctx c, int u, int v) {
        int cols = across(c.width);
        if (u < EDGE || u > EDGE + cols * PITCH_U || v < EDGE) return Tile.AIR;
        int pu = (u - EDGE) % PITCH_U, ci = (u - EDGE) / PITCH_U;
        int g = (v - EDGE) / PITCH_V, pv = (v - EDGE) % PITCH_V;
        int groups = pairs(c.depth);
        boolean lone = g == groups && loneRow(c.depth);
        if (g > groups || (g == groups && !lone)) return Tile.AIR;
        int depth = lone ? 4 : PAIR - 1; // the last partition line's pv
        if (pv > depth) return Tile.AIR;
        boolean line = pv % 4 == 0;
        // The outer lines have a gap in the middle of each cubicle: its way in.
        boolean outer = pv == 0 || pv == depth && !lone;
        if (line) return outer && pu == 2 ? Tile.AIR : -1;
        if (pu == 0) return -1;
        int row = pv < 4 ? 0 : 1, k = g * 2 + row;
        // Row 0 opens north, its desk along the spine to the south, facing north; row 1 the other way.
        int deskAt = row == 0 ? 3 : 5, chairAt = row == 0 ? 2 : 6;
        int facing = row == 0 ? Tile.N : Tile.S, back = row == 0 ? Tile.S : Tile.N;
        if (pv == deskAt) {
            // One long desk across the cubicle: its leg end to the west facing north, so to the east facing south.
            int end = pu == 2 ? Tile.DESK_MIDDLE : (pu == 1) == (row == 0) ? Tile.DESK_LEG : Tile.DESK_PEDESTAL;
            return Tile.of(Tile.DESK, facing | end * Tile.DESK_SECTION);
        }
        if (pv == chairAt && pu == 2 && c.roll(ci, k, 2) < 0.85) {
            // The chair faces the desk; now and then it's been pushed back or turned away.
            double r = c.roll(ci, k, 3);
            return Tile.of(Tile.CHAIR, r < 0.15 ? Tile.E : r < 0.25 ? Tile.W : back);
        }
        return Tile.AIR;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        if (c.perimeter(x, z)) return c.shell(x, y, z);
        int u = x - c.ix0, v = z - c.iz0, ly = y - c.base(0);
        if (ly == 0) return Tile.of(Tile.CARPET, c.roll(u >> 2, v >> 2, 9) < 0.2 ? Tile.DAMP : 0);
        if (ly == 5) {
            // A lamp over every other cubicle, and down the middle of the aisles between row pairs.
            int pu = Math.floorMod(u - EDGE, PITCH_U), pv = Math.floorMod(v - EDGE, PITCH_V);
            boolean lamp = pu == 2 && ((pv == 2 || pv == 6) ? Math.floorMod((u - EDGE) / PITCH_U + v, 2) == 0 : pv == 9 && u % 2 == 0);
            if (!lamp) return Tile.of(Tile.CEILING, c.roll(u, v, 11) < 0.04 ? Tile.STAINED : c.roll(u, v, 12) < 0.01 ? Tile.MISSING : 0);
            double r = c.roll(u, v, 13), dead = c.mood == BackroomsLayout.Mood.DARK ? 0.6 : 0.15;
            return Tile.of(r < dead ? Tile.LIGHT_DEAD : r < dead + 0.08 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
        }
        int f = furniture(c, u, v);
        if (ly == 1) {
            if (f >= 0) return f;
            return Tile.of(Tile.PARTITION, joins(c, u, v));
        }
        if (ly == 2 && f >= 0 && Tile.kind(f) == Tile.DESK && middleOfDesk(c, u, v)) {
            boolean on = c.roll(u, v, 4) < 0.12;
            return Tile.of(Tile.MONITOR, (Tile.variant(f) & 3) | (on ? 4 : 0));
        }
        return Tile.AIR;
    }

    private static boolean middleOfDesk(Ctx c, int u, int v) {
        return (u - EDGE) % PITCH_U == 2;
    }

    /** Which neighbours a partition joins: N, E, S, W as bits 0 to 3. */
    private static int joins(Ctx c, int u, int v) {
        int mask = 0;
        if (partition(c, u, v - 1)) mask |= 1;
        if (partition(c, u + 1, v)) mask |= 2;
        if (partition(c, u, v + 1)) mask |= 4;
        if (partition(c, u - 1, v)) mask |= 8;
        return mask;
    }

    private static boolean partition(Ctx c, int u, int v) {
        return u >= 0 && v >= 0 && u < c.width && v < c.depth && furniture(c, u, v) < 0;
    }
}
