package com.jams.relicforge.core.backrooms.pieces;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import java.util.List;

/**
 * The Unfinished Room (Backrooms bosses, step 1): a Department Head's lair on Level 0. A hall two storeys tall with
 * nothing finished in it: runs of cubicle partition that stop halfway, a few lone desks facing nowhere, the carpet
 * soaked through in the middle, ceiling tiles missing and a grid of lamps of which too many are dead. The Custodian
 * waits here (backrooms.boss.BossLairs wakes it when someone crosses the threshold).
 *
 * <p>It never rolls on its own ({@link #weight} is 0): {@link BackroomsLayout} places it in a region that
 * {@link BackroomsLayout#lair} names, in place of the tall piece.
 */
public final class UnfinishedRoom implements Piece {
    @Override public String id() { return "unfinished_room"; }
    @Override public int span() { return 2; }
    @Override public int minWidth() { return 18; }
    @Override public int minDepth() { return 18; }
    @Override public int maxWidth() { return 26; }
    @Override public int maxDepth() { return 26; }

    @Override
    public List<Entrance> entrances() {
        return List.of(new Entrance(0, Tile.W, 0), new Entrance(0, Tile.E, -1), new Entrance(0, Tile.S, 0));
    }

    @Override
    public double weight(BackroomsLayout.Mood mood) {
        return 0;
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
            // Lamps in the walls under the ceiling, a few of them gone.
            int in = c.inward(x, z);
            if (in >= 0 && rel == top - 2 && Math.floorMod(x + z, 5) == 0 && !Tile.open(t)) {
                double r = c.roll(x, z, 7);
                return Tile.wallLight(r < 0.3 ? Tile.LIGHT_DEAD : r < 0.45 ? Tile.LIGHT_FLICKER : Tile.LIGHT, in, c.pattern);
            }
            // The band between the two storeys reads as wall: the floor between them was never put in.
            if (Tile.kind(t) == Tile.CARPET && rel > 0 || Tile.kind(t) == Tile.CEILING && rel < top) return c.wall(y);
            return t;
        }
        if (rel == 0) {
            // Soaked through in the middle, damp in patches out to the walls.
            double cu = (u - w / 2.0) / (w / 2.0), cv = (v - d / 2.0) / (d / 2.0);
            double mid = 1 - Math.sqrt(cu * cu + cv * cv);
            if (mid > 0.55 + 0.15 * c.roll(u >> 1, v >> 1, 3)) return Tile.of(Tile.CARPET, Tile.MOLD);
            return Tile.of(Tile.CARPET, c.roll(u >> 2, v >> 2, 9) < 0.35 ? Tile.DAMP : 0);
        }
        if (rel == top) {
            boolean lamp = Math.floorMod(u - 2, 5) == 0 && Math.floorMod(v - 2, 5) == 0;
            if (lamp) {
                double r = c.roll(u, v, 13);
                return Tile.of(r < 0.35 ? Tile.LIGHT_DEAD : r < 0.5 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
            }
            double r = c.roll(u, v, 11);
            return Tile.of(Tile.CEILING, r < 0.12 ? Tile.MISSING : r < 0.2 ? Tile.STAINED : 0);
        }
        if (rel == 1) {
            int desk = desk(c, u, v);
            if (desk >= 0) return desk;
            if (partition(c, u, v)) return Tile.of(Tile.PARTITION, joins(c, u, v));
        }
        if (rel == 2 && deskAt(c, u, v) >= 0) {
            boolean on = c.roll(u, v, 4) < 0.25;
            return Tile.of(Tile.MONITOR, deskAt(c, u, v) | (on ? 4 : 0));
        }
        return Tile.AIR;
    }

    /**
     * Runs of partition across the hall at a third and two thirds of its depth, each stopping short (a gap in the
     * middle, ends left raw), plus a stub along each run's open end. Kept two blocks off the walls so every door
     * stays clear.
     */
    private static boolean partition(Ctx c, int u, int v) {
        return run(c, u, v) && deskAt(c, u, v) < 0;
    }

    private static boolean run(Ctx c, int u, int v) {
        int w = c.width, d = c.depth;
        if (u < 3 || v < 3 || u >= w - 3 || v >= d - 3) return false;
        for (int k = 1; k <= 2; k++) {
            int line = d * k / 3;
            int gap0 = (int) (w * (0.35 + 0.1 * c.roll(k, 0, 21))), gap1 = gap0 + 3 + (int) (3 * c.roll(k, 1, 21));
            if (v == line && (u < gap0 || u >= gap1)) return true;
            // A short stub off the run, towards the hall's middle, where the builders stopped.
            int stubU = k == 1 ? 3 + (int) (4 * c.roll(k, 2, 21)) : w - 4 - (int) (4 * c.roll(k, 2, 21));
            int toward = k == 1 ? 1 : -1;
            if (u == stubU && (v - line) * toward > 0 && (v - line) * toward <= 3) return true;
        }
        return false;
    }

    private static int joins(Ctx c, int u, int v) {
        int mask = 0;
        if (partition(c, u, v - 1)) mask |= 1;
        if (partition(c, u + 1, v)) mask |= 2;
        if (partition(c, u, v + 1)) mask |= 4;
        if (partition(c, u - 1, v)) mask |= 8;
        return mask;
    }

    /** The facing (N, E, S, W) of a lone desk at (u, v), or -1. Three of them, facing the walls, nobody's. */
    private static int deskAt(Ctx c, int u, int v) {
        int w = c.width, d = c.depth;
        for (int k = 0; k < 3; k++) {
            int du = 4 + (int) ((w - 9) * c.roll(k, 0, 31)), dv = (int) (d * (k + 0.5) / 3);
            if (run(c, du, dv) || run(c, du + 1, dv)) dv += 2;
            if ((u == du || u == du + 1) && v == dv) return (int) (4 * c.roll(k, 1, 31));
        }
        return -1;
    }

    private static int desk(Ctx c, int u, int v) {
        int facing = deskAt(c, u, v);
        if (facing < 0) return -1;
        return Tile.of(Tile.DESK, facing | Tile.DESK_SINGLE * Tile.DESK_SECTION);
    }
}
