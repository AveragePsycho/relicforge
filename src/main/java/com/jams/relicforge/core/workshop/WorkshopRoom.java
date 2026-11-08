package com.jams.relicforge.core.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Workshop rooms (Jams 2026-11-07, "footings ... spread out into aesthetically attractive workshop rooms"; K1-K3 A): the
 * room a station stands in. The air round the station is flooded; if it closes within {@link #MAX_AIR} blocks the
 * station is in a closed room, whose whole floor is its footing (three in four of the floor's blocks set the grade) and
 * whose every surface may hold its room parts. A flood that runs on is the open air: the grade falls back to the floor
 * under the body and one block round it ({@link #openGrade}).
 *
 * <p>The floor of a column is found by looking down from the room's lowest air in it, through rugs, slabs-as-trim,
 * furniture and stations ({@link World#floor} answers -1 for those), at most {@link #FLOOR_DEPTH} blocks. Pure: the
 * Minecraft side answers {@link World}.
 */
public final class WorkshopRoom {
    private WorkshopRoom() {}

    /** The most air a closed room holds: about 16 x 16 x 8. */
    public static final int MAX_AIR = 2048;
    /** How far down a column's floor is looked for, through rugs and furniture. */
    public static final int FLOOR_DEPTH = 3;

    /** A block position. */
    public record P(int x, int y, int z) {
        public P offset(int dx, int dy, int dz) {
            return new P(x + dx, y + dy, z + dz);
        }

        public double distSqr(P o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    /** What the room reader needs from the world. */
    public interface World {
        /** Whether the room's air runs through here. */
        boolean air(int x, int y, int z);

        /**
         * This block's grade as a floor (0 for a block that grades nothing, 1, 3 or 5), or -1 when the floor is looked
         * for under it (air, a rug, furniture, a station).
         */
        int floor(int x, int y, int z);
    }

    /**
     * A room as read: whether it closed, its air, every block touching that air (walls, floor, ceiling, furniture: where
     * room parts stand), each floor block's grade, and the grade they set.
     */
    public record Room(boolean closed, Set<P> air, List<P> surfaces, Map<P, Integer> floor, int grade) {
        public static final Room NONE = new Room(false, Set.of(), List.of(), Map.of(), 0);
    }

    private static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /**
     * Floods the room from {@code starts} (the air touching a station), never into {@code blocked} (a kiln's own hollow).
     * Returns {@link Room#NONE} with no air to start from; an open room (the flood ran past {@link #MAX_AIR}) has
     * {@code closed} false and nothing else.
     */
    public static Room read(World w, Collection<P> starts, Set<P> blocked) {
        Set<P> air = new HashSet<>();
        ArrayDeque<P> queue = new ArrayDeque<>();
        for (P s : starts) {
            if (blocked.contains(s) || !w.air(s.x, s.y, s.z) || !air.add(s)) continue;
            queue.add(s);
        }
        if (air.isEmpty()) return Room.NONE;
        Set<P> surfaces = new HashSet<>();
        while (!queue.isEmpty()) {
            P p = queue.poll();
            for (int[] d : DIRS) {
                P n = p.offset(d[0], d[1], d[2]);
                if (air.contains(n) || surfaces.contains(n)) continue;
                if (!blocked.contains(n) && w.air(n.x, n.y, n.z)) {
                    if (air.size() >= MAX_AIR) return new Room(false, Set.of(), List.of(), Map.of(), 0);
                    air.add(n);
                    queue.add(n);
                } else {
                    surfaces.add(n);
                }
            }
        }
        // Each column's floor: under the room's lowest air in it.
        Map<Long, Integer> lowest = new HashMap<>();
        for (P p : air) lowest.merge(col(p.x, p.z), p.y, Math::min);
        Map<P, Integer> floor = new LinkedHashMap<>();
        List<P> cols = new ArrayList<>();
        for (P p : air) if (lowest.get(col(p.x, p.z)) == p.y) cols.add(p);
        cols.sort(Comparator.comparingInt(P::x).thenComparingInt(P::z));
        for (P p : cols) {
            P f = floorUnder(w, p.x, p.y - 1, p.z);
            if (f != null) floor.put(f, w.floor(f.x, f.y, f.z));
        }
        List<P> surfaceList = new ArrayList<>(surfaces);
        surfaceList.sort(Comparator.comparingInt(P::y).thenComparingInt(P::x).thenComparingInt(P::z));
        return new Room(true, air, surfaceList, floor, StationBody.grade(new ArrayList<>(floor.values())));
    }

    private static long col(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /** The floor block at or under {@code (x, y, z)}, looking down through rugs and furniture; null if none is near. */
    public static P floorUnder(World w, int x, int y, int z) {
        for (int d = 0; d <= FLOOR_DEPTH; d++) {
            int g = w.floor(x, y - d, z);
            if (g >= 0) return new P(x, y - d, z);
        }
        return null;
    }

    /**
     * K1 A, in the open: three in four of the floor under the body and one block round it (furniture standing on it is
     * looked through).
     */
    public static int openGrade(World w, Collection<P> body) {
        Set<P> seen = new HashSet<>();
        List<Integer> grades = new ArrayList<>();
        for (P b : body) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    P c = b.offset(dx, 0, dz);
                    // The footing under the body block or beside it, looked through for a rug-thin trim or a crate.
                    P f = floorUnder(w, c.x, c.y - 1, c.z);
                    if (f != null && seen.add(f)) grades.add(w.floor(f.x, f.y, f.z));
                }
            }
        }
        return StationBody.grade(grades);
    }
}
