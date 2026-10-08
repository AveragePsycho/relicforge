package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Mimic;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Somewhere you know (rf151). A plain room, tall enough to hold it, and standing in the middle of it a copy of
 * one of your haunts in wallpaper, carpet and ceiling tile: your bedroom, your storeroom, the mine you keep
 * going back to, a little wrong. One instance per copy (it isn't in {@code Pieces.ALL}: the layout makes one
 * when its region holds a {@link Mimic}).
 */
public final class MimicRoom implements Piece {
    /** Clear floor round the copy, each side. */
    static final int MARGIN = 2;

    private final Mimic m;
    private final int span;

    public MimicRoom(Mimic m) {
        this.m = m;
        this.span = Math.max(1, (m.sy + BackroomsLayout.STOREY - 1) / BackroomsLayout.STOREY);
    }

    public Mimic mimic() {
        return m;
    }

    @Override public String id() { return "mimic"; }
    @Override public int span() { return span; }
    @Override public int minWidth() { return m.sx + 2 * MARGIN; }
    @Override public int minDepth() { return m.sz + 2 * MARGIN; }
    @Override public int maxWidth() { return m.sx + 2 * MARGIN + 26; }
    @Override public int maxDepth() { return m.sz + 2 * MARGIN + 26; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1), new Entrance(0, Tile.N, -1), new Entrance(0, Tile.S, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return 0;
    }

    /** Where the copy's own (0, 0, 0) stands in the world. */
    public int[] origin(Ctx c) {
        return new int[] {ox(c), c.base(0), oz(c)};
    }

    int ox(Ctx c) {
        return c.ix0 + (c.width - m.sx) / 2;
    }

    int oz(Ctx c) {
        return c.iz0 + (c.depth - m.sz) / 2;
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int rel = y - c.base(0), top = c.top() - c.base(0);
        if (c.perimeter(x, z)) {
            int t = c.shell(x, y, z);
            // One space up through its whole span: no floors or ceilings across the walls in between.
            if (rel > 0 && rel < top && (Tile.kind(t) == Tile.CARPET || Tile.kind(t) == Tile.CEILING)) return c.wall(y);
            return t;
        }
        int u = x - ox(c), v = z - oz(c);
        if (u >= 0 && v >= 0 && u < m.sx && v < m.sz && rel >= 0 && rel < m.sy) {
            int t = m.tile(u, rel, v);
            int k = Tile.kind(t);
            if (k == Tile.WALL || k == Tile.BASEBOARD) return Tile.of(k, (Tile.variant(t) & ~3) | c.pattern);
            if (k == Tile.DOOR_LOWER || k == Tile.DOOR_UPPER) return Tile.of(k, (Tile.variant(t) & ~(3 << 3)) | (c.pattern << 3));
            return t;
        }
        if (rel == 0) return Tile.CARPET;
        if (rel == top) {
            // The room's own lights, every few tiles, a lot of them dead.
            if (Math.floorMod(x - c.ix0, 4) == 1 && Math.floorMod(z - c.iz0, 4) == 1) {
                double roll = c.roll(x, z, 7);
                return Tile.of(roll < 0.3 ? Tile.LIGHT_DEAD : roll < 0.4 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
            }
            return Tile.CEILING;
        }
        return Tile.AIR;
    }

    @Override
    public int[] showcase(Ctx c) {
        // Just inside the copy, if there's somewhere to stand; else on the floor in front of it.
        for (int v = 0; v < m.sz; v++) for (int u = 0; u < m.sx; u++) for (int y = 1; y + 1 < m.sy; y++) {
            if (Tile.open(m.tile(u, y, v)) && Tile.open(m.tile(u, y + 1, v)) && !Tile.open(m.tile(u, y - 1, v))
                    && Tile.kind(m.tile(u, y, v)) == Tile.AIR) return new int[] {ox(c) + u, c.base(0) + y, oz(c) + v};
        }
        return new int[] {ox(c) - 1, c.base(0) + 1, oz(c)};
    }
}
