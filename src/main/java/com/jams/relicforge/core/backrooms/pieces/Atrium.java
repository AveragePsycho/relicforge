package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * Relativity: a hall three storeys tall, open from carpet to ceiling. A ledge runs round the walls at
 * each upper floor, a flight climbs from the ground to the first, another crosses the void above it
 * to the second, and a third hangs upside down from the ceiling for whoever walks up there. Doors
 * sit in the walls at heights no ledge reaches. Each floor's halls come in at its own level.
 */
public final class Atrium implements Piece {
    @Override public String id() { return "atrium"; }
    @Override public int span() { return 3; }
    @Override public int minWidth() { return 14; }
    @Override public int minDepth() { return 14; }
    @Override public int maxWidth() { return 24; }
    @Override public int maxDepth() { return 24; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.S, -1),
                new Entrance(1, Tile.E, -1), new Entrance(2, Tile.N, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return mood == BackroomsLayout.Mood.CRAMPED ? 0.3 : 1.2;
    }

    @Override
    public int[] showcase(Ctx c) {
        return new int[] {c.ix0 + 1, c.base(0) + 1, c.iz0 + c.depth / 2};
    }

    @Override
    public int tile(Ctx c, int x, int y, int z) {
        int b = c.base(0), rel = y - b, top = c.top() - b;
        int u = x - c.ix0, v = z - c.iz0, w = c.width, d = c.depth;
        if (c.perimeter(x, z)) {
            int t = c.shell(x, y, z);
            // Doors to nowhere, high in the walls.
            int ax = c.ix0 + w / 3, az = c.iz0 + d / 2;
            if (z == c.bz0 && x == ax && (rel == 3 || rel == 4)) return Tile.door(rel == 4, Tile.S, false, c.pattern, false);
            if (x == c.bx1 && z == az && (rel == 14 || rel == 15)) return Tile.door(rel == 15, Tile.W, false, c.pattern, false);
            if (x == c.bx0 && z == c.iz1 - 2 && (rel == 9 || rel == 10)) return Tile.door(rel == 10, Tile.E, false, c.pattern, false);
            // Lamps in the walls just under each ledge and the ceiling.
            int in = c.inward(x, z);
            if (in >= 0 && (rel == 4 || rel == 10 || rel == 16) && Math.floorMod(x + z, 4) == 0 && !Tile.open(t)) {
                return Tile.wallLight(c.roll(x, z, rel) < 0.12 ? Tile.LIGHT_FLICKER : Tile.LIGHT, in, c.pattern);
            }
            // Inside the hall, the bands between storeys read as wall, not as carpet and ceiling.
            if (Tile.kind(t) == Tile.CARPET && rel > 0 || Tile.kind(t) == Tile.CEILING && rel < top) return c.wall(y);
            return t;
        }
        if (rel == 0) return Tile.CARPET;
        if (rel == top) {
            boolean lamp = Math.floorMod(u - 2, 5) == 0 && Math.floorMod(v - 2, 5) == 0;
            return lamp ? Tile.of(c.roll(u, v, 1) < 0.15 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN) : Tile.CEILING;
        }
        boolean ring = u < 2 || u >= w - 2 || v < 2 || v >= d - 2;
        if (ring && (rel == 6 || rel == 12)) return Tile.LEDGE;

        // Flight A: from the ground, south up to the first ledge's height, then a bridge to the south ledge.
        int ax = w / 2 - 1;
        if (u == ax || u == ax + 1) {
            int k = v - 2;
            if (k >= 1 && k <= 6 && rel == k) return k == 6 ? Tile.LEDGE : Tile.of(Tile.STAIR, Tile.S);
            if (v > 8 && rel == 6) return Tile.LEDGE;
        }
        // Flight B: from the west ledge, east across the void to the second ledge's height, then a bridge.
        if (v == 4 || v == 5) {
            int k = u - 1;
            if (k >= 1 && k <= 6 && rel == 6 + k) return k == 6 ? Tile.LEDGE : Tile.of(Tile.STAIR, Tile.E);
            if (u > 7 && rel == 12) return Tile.LEDGE;
        }
        // Flight C: hung from the ceiling, upside down, for whoever walks up there.
        if (v == d - 5 || v == d - 6) {
            int k = (w - 4) - u;
            if (k >= 0 && k <= 5 && rel == top - 1 - k) return Tile.of(Tile.STAIR_TOP, Tile.W);
        }
        return Tile.AIR;
    }
}
