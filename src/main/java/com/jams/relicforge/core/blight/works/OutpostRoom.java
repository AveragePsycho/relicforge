package com.jams.relicforge.core.blight.works;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * An outpost (rf234): the Blight in one of the Backrooms' levels, which it can neither cut nor fill. It takes one room
 * (open floor at least {@link #ROOM}x{@link #ROOM}, {@link #HEADROOM} tall) and lines it: ribbed plating up the walls,
 * comb in the corners, plating with lit seams along the ceiling. Every block goes into air against one of the level's
 * own blocks (one layer, never a wall of its own), within the room (the open air reached from the Heart, stopping at
 * doorways and corridors), and never on the open floor or beside a doorway, so the room still walks and every way
 * through it stays open.
 */
public final class OutpostRoom {
    private OutpostRoom() {}

    /** The open floor a room needs (blocks a side), its headroom, how far it reaches, how high it climbs. */
    public static final int ROOM = 7, HEADROOM = 4, REACH = 16, UP = 10;
    /** An opening this narrow (or narrower) is a doorway or a corridor: the room ends there. */
    public static final int NARROW = 3;
    /** How far from a doorway or corridor nothing is placed. */
    static final int CLEAR = 2;

    /** The level as the outpost sees it: open air, and the level's own solid blocks (not the Blight's). */
    public interface Grid {
        boolean air(int x, int y, int z);

        boolean solid(int x, int y, int z);
    }

    /** A block of lining. */
    public record Spot(int x, int y, int z, Part part) {}

    /** Whether there is a room for an outpost with its floor at {@code y} (standing level) round (x, z). */
    public static boolean room(Grid g, int x, int y, int z) {
        int h = ROOM / 2;
        for (int dx = -h; dx <= h; dx++) {
            for (int dz = -h; dz <= h; dz++) {
                if (!g.solid(x + dx, y - 1, z + dz)) return false;
                for (int dy = 0; dy < HEADROOM; dy++) if (!g.air(x + dx, y + dy, z + dz)) return false;
            }
        }
        return true;
    }

    /** Whether an air cell is in a doorway or a corridor: the open run through it is short along x or along z. */
    public static boolean narrow(Grid g, int x, int y, int z) {
        return run(g, x, y, z, 1, 0) <= NARROW || run(g, x, y, z, 0, 1) <= NARROW;
    }

    private static int run(Grid g, int x, int y, int z, int sx, int sz) {
        int n = 1;
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 1; i <= NARROW; i++) {
                if (!g.air(x + sx * s * i, y, z + sz * s * i)) break;
                n++;
            }
        }
        return n;
    }

    /** The room round a Heart at (hx, hy, hz): its open air, flooded out from beside the Heart. */
    public static Set<Long> air(Grid g, int hx, int hy, int hz) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int[] d : SIDES) {
            int x = hx + d[0], y = hy + d[1], z = hz + d[2];
            if (g.air(x, y, z) && seen.add(key(x, y, z))) q.add(new int[]{x, y, z});
        }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : SIDES) {
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                if (Math.abs(x - hx) > REACH || Math.abs(z - hz) > REACH || y < hy || y > hy + UP) continue;
                if (!g.air(x, y, z) || seen.contains(key(x, y, z)) || narrow(g, x, y, z)) continue;
                seen.add(key(x, y, z));
                q.add(new int[]{x, y, z});
            }
        }
        return seen;
    }

    /** The room's lining, nearest the Heart first (the order it grows in). */
    public static List<Spot> lining(Grid g, int hx, int hy, int hz) {
        List<Spot> out = new ArrayList<>();
        for (long k : air(g, hx, hy, hz)) {
            int x = kx(k), y = ky(k), z = kz(k);
            if (x == hx && z == hz) continue; // the Heart's own pillar
            Part p = part(g, x, y, z);
            if (p != null) out.add(new Spot(x, y, z, p));
        }
        out.sort(Comparator.comparingDouble((Spot s) -> Math.hypot(s.x() - hx, s.z() - hz) + 0.3 * Math.abs(s.y() - hy))
                .thenComparingInt(Spot::y).thenComparingInt(Spot::x).thenComparingInt(Spot::z));
        return out;
    }

    /** What lines an air cell, or null to leave it open. */
    static Part part(Grid g, int x, int y, int z) {
        boolean ceiling = g.solid(x, y + 1, z), floor = g.solid(x, y - 1, z);
        int walls = 0;
        for (int[] d : FLAT) if (g.solid(x + d[0], y, z + d[1])) walls++;
        if (!ceiling && walls == 0) return null; // the open floor, and the open air of the room
        // Never beside a doorway: the way through stays clear for two blocks round it.
        for (int dx = -CLEAR; dx <= CLEAR; dx++)
            for (int dz = -CLEAR; dz <= CLEAR; dz++)
                if ((dx != 0 || dz != 0) && g.air(x + dx, y, z + dz) && narrow(g, x + dx, y, z + dz)) return null;
        if (ceiling) return Math.floorMod(x + z, 4) == 0 ? Part.GLYPH : Part.PLATE;
        int up = 0;
        while (up < UP && !g.solid(x, y - up - 1, z)) up++;
        if (walls >= 2) return Part.COMB;
        if (floor || up < 1) return Part.PLATE; // a skirting of plating along the foot of the walls
        // Ribs every third block up the walls, plating between them up to head height.
        if (Math.floorMod(x + z, 3) == 0) return Part.PILLAR;
        return up <= 2 ? Part.PLATE : null;
    }

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] FLAT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int kx(long k) {
        return (int) (k >> 38);
    }

    public static int ky(long k) {
        return (int) (k << 52 >> 52);
    }

    public static int kz(long k) {
        return (int) (k << 26 >> 38);
    }
}
