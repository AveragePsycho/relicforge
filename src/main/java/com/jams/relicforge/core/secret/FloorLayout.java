package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The unstable Research Floor's layout (Jams 2026-11-02, "The Research Floor, unstable", all A; step 2): a three by
 * three grid of {@link #TILE}-block tiles with {@link #STREET}-wide streets between them. The middle tile is the
 * <b>Core</b> (lift lobby, atrium and specimen column, concourse to the testing wing), the one part that never moves.
 * The eight round it are <b>sockets</b> (four on the sides, four on the corners); the streets round the Core are the ring.
 * <p>Each socket takes a wing for the shift: the four always-docked wings (Containment, Security, Archive, Office), two
 * to four <b>department</b> wings rolled from the world's secret and the shift count, and the rest sealed. A department
 * wing is a grid of {@link #CELLS} x {@link #CELLS} cells of {@link #CELL} blocks: a cross of open cells through the
 * middle and about a third more grown out from it, left to the maze (core.secret.Maze), with rooms of 1x1 to 3x2 cells
 * packed round it ({@link Room}). Pure.
 */
public final class FloorLayout {
    public static final int TILE = 96, STREET = 5, SIZE = 3 * TILE + 2 * STREET;
    /** A department wing's grid: cells to a side, blocks to a cell, and the margin round it inside its tile. */
    public static final int CELLS = 8, CELL = 11, MARGIN = (TILE - CELLS * CELL) / 2;
    /** The corridor row and column of a department wing's grid. */
    public static final int SPINE = 4;

    /** What stands in a socket. */
    public enum Wing {
        CONTAINMENT, SECURITY, ARCHIVE, OFFICE, DEPARTMENT, SEALED;

        public boolean fixed() {
            return ordinal() <= OFFICE.ordinal();
        }
    }

    /** A rolled wing's department: it picks its rooms and its look. */
    public enum Department { RUNICS, LINGUISTICS, ROBOTICS, BIOLOGY, PHYSICS, PLANT }

    /** A room of a department wing: its cells (c0..c1, r0..r1, inclusive), what it is, and the cell its door opens from. */
    public record Room(int c0, int r0, int c1, int r1, String template, int doorC, int doorR, int intoC, int intoR) {
        public boolean has(int c, int r) {
            return c >= c0 && c <= c1 && r >= r0 && r <= r1;
        }
    }

    /**
     * A socket: its number (0 north, clockwise to 7 north-west), its tile (column, row; the Core is 1, 1), what's in it,
     * its department (null unless a department wing), its rooms, and which sides face a street (0 north .. 3 west).
     */
    public record Socket(int index, int col, int row, Wing wing, Department department, List<Room> rooms, boolean[] streets, long roomSeed) {
        /** Its tile's north-west corner, in floor coordinates. */
        public int x0() {
            return col * (TILE + STREET);
        }

        public int z0() {
            return row * (TILE + STREET);
        }
    }

    /** The eight sockets' tiles in socket order: N, NE, E, SE, S, SW, W, NW. */
    static final int[][] TILES = {{1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}, {0, 0}};

    public final long seed;
    public final int shift;
    public final List<Socket> sockets;

    private FloorLayout(long seed, int shift, List<Socket> sockets) {
        this.seed = seed;
        this.shift = shift;
        this.sockets = List.copyOf(sockets);
    }

    /** The Core tile's north-west corner (both axes). */
    public static int core() {
        return TILE + STREET;
    }

    /** The layout for the world's secret {@code seed} on shift {@code shift}. */
    public static FloorLayout roll(long seed, int shift) {
        return refile(null, seed, shift, new boolean[8]);
    }

    /**
     * The building's shift (Jams 2026-11-02, step 4): {@code prev}'s wings re-filed for shift {@code shift}, the sockets
     * in {@code keep} (someone's in them) left exactly as they were. The fixed wings that aren't kept go to other free
     * sockets; the department wings are rolled again (two to four in all, none twice, any kept one counting).
     */
    public static FloorLayout refile(FloorLayout prev, long seed, int shift, boolean[] keep) {
        SeededRandom r = new SeededRandom(seed * 31 + shift * 0x9E3779B97F4A7C15L);
        Wing[] at = new Wing[8];
        Department[] dept = new Department[8];
        long[] rooms = new long[8];
        List<Integer> free = new ArrayList<>();
        List<Department> pool = new ArrayList<>(List.of(Department.values()));
        List<Wing> fixed = new ArrayList<>(List.of(Wing.CONTAINMENT, Wing.SECURITY, Wing.ARCHIVE, Wing.OFFICE));
        int keptDepts = 0;
        for (int s = 0; s < 8; s++) {
            Socket was = prev == null ? null : prev.sockets.get(s);
            if (was != null && keep[s]) {
                at[s] = was.wing();
                dept[s] = was.department();
                rooms[s] = was.roomSeed();
                fixed.remove(was.wing());
                if (was.department() != null) { pool.remove(was.department()); keptDepts++; }
            } else free.add(s);
        }
        shuffle(free, r);
        // A fixed wing doesn't come back to the socket it just left, if there's anywhere else for it.
        for (Wing w : fixed) {
            int pick = 0;
            for (int i = 0; i < free.size(); i++) if (prev == null || prev.sockets.get(free.get(i)).wing() != w) { pick = i; break; }
            at[free.remove(pick)] = w;
        }
        int rolled = Math.max(0, Math.min(free.size(), 2 + r.nextInt(3) - keptDepts));
        shuffle(pool, r);
        for (int i = 0; i < free.size(); i++) {
            int s = free.get(i);
            if (i < rolled && i < pool.size()) {
                at[s] = Wing.DEPARTMENT;
                dept[s] = pool.get(i);
                rooms[s] = r.nextLong();
            } else at[s] = Wing.SEALED;
        }
        // The alien lab, step 5 (Jams 2026-11-02): every wing that moves re-grows its district of the maze and stands its
        // set piece somewhere new in it, so the fixed and sealed tiles get fresh seeds too (from their own stream, so
        // the departments roll as they always did).
        SeededRandom grow = new SeededRandom(seed * 131 + shift * 0x632BE59BD9B4E019L);
        for (int s = 0; s < 8; s++) {
            long g = grow.nextLong();
            if (rooms[s] == 0 && !(prev != null && keep[s])) rooms[s] = g == 0 ? 1 : g;
        }
        return of(seed, shift, at, dept, rooms);
    }

    /** A layout as saved: each socket's wing, department (or null) and the seed its rooms were packed from. */
    public static FloorLayout of(long seed, int shift, Wing[] at, Department[] dept, long[] roomSeeds) {
        List<Socket> out = new ArrayList<>();
        for (int s = 0; s < 8; s++) {
            int col = TILES[s][0], row = TILES[s][1];
            boolean[] streets = {row > 0, col < 2, row < 2, col > 0};
            List<Room> rooms = at[s] == Wing.DEPARTMENT && dept[s] != null ? rooms(dept[s], new SeededRandom(roomSeeds[s])) : List.of();
            out.add(new Socket(s, col, row, at[s], at[s] == Wing.DEPARTMENT ? dept[s] : null, rooms, streets, roomSeeds[s]));
        }
        return new FloorLayout(seed, shift, out);
    }

    /** Saved as numbers: per socket wing ordinal, department ordinal (-1 for none). */
    public int[] wings() {
        int[] out = new int[16];
        for (Socket s : sockets) {
            out[s.index() * 2] = s.wing().ordinal();
            out[s.index() * 2 + 1] = s.department() == null ? -1 : s.department().ordinal();
        }
        return out;
    }

    public long[] roomSeeds() {
        long[] out = new long[8];
        for (Socket s : sockets) out[s.index()] = s.roomSeed();
        return out;
    }

    /** Back from {@link #wings} and {@link #roomSeeds}, or null if they don't make a layout. */
    public static FloorLayout load(long seed, int shift, int[] wings, long[] roomSeeds) {
        if (wings.length != 16 || roomSeeds.length != 8) return null;
        Wing[] at = new Wing[8];
        Department[] dept = new Department[8];
        for (int s = 0; s < 8; s++) {
            if (wings[s * 2] < 0 || wings[s * 2] >= Wing.values().length) return null;
            at[s] = Wing.values()[wings[s * 2]];
            int d = wings[s * 2 + 1];
            dept[s] = d >= 0 && d < Department.values().length ? Department.values()[d] : null;
        }
        return of(seed, shift, at, dept, roomSeeds);
    }

    /** Whether socket {@code s} differs between this layout and {@code other} (what's in it, or its rooms). */
    public boolean changed(FloorLayout other, int s) {
        Socket a = sockets.get(s), b = other.sockets.get(s);
        // (every wing's seed grows its maze and places its set piece, not only a department's rooms)
        return a.wing() != b.wing() || a.department() != b.department() || a.roomSeed() != b.roomSeed();
    }

    /** The floor number the lift shows on this shift (10-98, a new one each shift). */
    public int floorNumber() {
        return 10 + (int) Math.floorMod(seed * 0x2545F4914F6CDD1DL + shift * 0x9E3779B97F4A7C15L >>> 17, 89L);
    }

    private static <T> void shuffle(List<T> list, SeededRandom r) {
        for (int i = list.size() - 1; i > 0; i--) Collections.swap(list, i, r.nextInt(i + 1));
    }

    /** Whether cell (c, r) of a department wing is corridor. */
    public static boolean corridor(int c, int r) {
        return c == SPINE || r == SPINE;
    }

    /** The room templates each department draws from (core.secret.ResearchRooms builds them). */
    public static List<String> templates(Department d) {
        return switch (d) {
            case RUNICS -> List.of("etching_lab", "test_bench", "dead_array", "store");
            case LINGUISTICS -> List.of("drafting", "glyph_board", "typing_pool", "store");
            case ROBOTICS -> List.of("assembly", "parts_racks", "charging", "store");
            case BIOLOGY -> List.of("cold_store", "jars", "greenhouse", "store");
            case PHYSICS -> List.of("ring_lab", "column_lab", "quiet_room", "store");
            case PLANT -> List.of("boilers", "pipe_gallery", "pumps", "store");
        };
    }

    /**
     * The funky pieces (Jams 2026-11-02, step 5) a department's wing always has, if a room fits: each goes in the first
     * room big enough, in this order. Physics has them all; Biology keeps a store that's bigger inside.
     */
    public static List<String> specials(Department d) {
        return switch (d) {
            // "A working lab" step 4 (Jams 2026-11-04): the lens array and the loom press take first pick of the big
            // rooms, and every department but the Plant runs a smaller machine in another.
            case PHYSICS -> List.of("beam", "penrose", "observation", "turned_lab", "small", "bigger");
            case LINGUISTICS -> List.of("press", "small");
            // Step 4 of the alien lab: the production halls, first pick of the big rooms.
            case BIOLOGY -> List.of("line", "small", "bigger");
            case ROBOTICS, RUNICS -> List.of("line", "small");
            default -> List.of();
        };
    }

    /** Whether a funky piece fits a room {@code w} by {@code h} cells. */
    public static boolean fits(String template, int w, int h) {
        return switch (template) {
            case "bigger" -> w == 1 && h == 1;
            case "penrose", "observation", "turned_lab" -> w >= 2 && h >= 2;
            case "line", "beam", "press" -> Math.min(w, h) >= 2 && Math.max(w, h) >= 3;
            case "small" -> w * h == 2 || w * h == 4;
            default -> true;
        };
    }

    /**
     * Packs a department wing's quadrants with rooms: largest first (3x2, 2x2, 2x1, 1x1, either way round), each where
     * it touches the corridor or a room already reachable, its door on that side. Every cell off the corridor ends in a
     * room.
     */
    static List<Room> rooms(Department d, SeededRandom r) {
        boolean[][] used = new boolean[CELLS][CELLS];
        // (reachable: the corridor, then each room as it's placed)
        boolean[][] reach = new boolean[CELLS][CELLS];
        for (int c = 0; c < CELLS; c++) for (int w = 0; w < CELLS; w++) if (corridor(c, w)) { used[c][w] = true; reach[c][w] = true; }
        // The alien lab, step 2: about a third of the wing is left to the maze (core.secret.Maze), grown out from the
        // spine so every bit of it joins up; the rooms are packed round that.
        boolean[][] open = new boolean[CELLS][CELLS];
        for (int c = 0; c < CELLS; c++) for (int w = 0; w < CELLS; w++) open[c][w] = corridor(c, w);
        for (int left = (CELLS * CELLS - 2 * CELLS + 1) * 3 / 10; left > 0; left--) {
            List<int[]> edge = new ArrayList<>();
            for (int c = 0; c < CELLS; c++) for (int w = 0; w < CELLS; w++) {
                if (used[c][w]) continue;
                boolean by = false;
                for (int[] e : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                    int nc = c + e[0], nw = w + e[1];
                    by |= nc >= 0 && nw >= 0 && nc < CELLS && nw < CELLS && open[nc][nw];
                }
                if (by) edge.add(new int[] {c, w});
            }
            if (edge.isEmpty()) break;
            int[] e = edge.get(r.nextInt(edge.size()));
            used[e[0]][e[1]] = reach[e[0]][e[1]] = open[e[0]][e[1]] = true;
        }
        List<Room> out = new ArrayList<>();
        List<String> pool = templates(d);
        int[][] sizes = {{3, 2}, {2, 3}, {2, 2}, {2, 1}, {1, 2}, {1, 1}};
        for (int[] size : sizes) {
            List<int[]> spots = new ArrayList<>();
            for (int c = 0; c + size[0] <= CELLS; c++) for (int w = 0; w + size[1] <= CELLS; w++) spots.add(new int[] {c, w});
            shuffle(spots, r);
            for (int[] s : spots) {
                if (size[0] * size[1] > 1 && r.nextInt(3) == 0) continue;   // leave room for the smaller ones, now and then
                int c0 = s[0], r0 = s[1], c1 = c0 + size[0] - 1, r1 = r0 + size[1] - 1;
                if (!free(used, c0, r0, c1, r1)) continue;
                int[] door = door(reach, open, c0, r0, c1, r1, r);
                if (door == null) continue;
                for (int c = c0; c <= c1; c++) for (int w = r0; w <= r1; w++) { used[c][w] = true; reach[c][w] = true; }
                String t = pool.get(size[0] * size[1] == 1 && r.nextInt(2) == 0 ? pool.size() - 1 : r.nextInt(pool.size() - 1));
                out.add(new Room(c0, r0, c1, r1, t, door[0], door[1], door[2], door[3]));
            }
        }
        // Whatever's left (cut off till its neighbours were placed): one-cell stores, as many passes as it takes.
        return specials(d, rest(out, used, reach, open, r));
    }

    private static List<Room> rest(List<Room> out, boolean[][] used, boolean[][] reach, boolean[][] open, SeededRandom r) {
        for (boolean placed = true; placed; ) {
            placed = false;
            for (int c = 0; c < CELLS; c++) for (int w = 0; w < CELLS; w++) {
                if (used[c][w]) continue;
                int[] door = door(reach, open, c, w, c, w, r);
                if (door == null) continue;
                used[c][w] = true;
                reach[c][w] = true;
                out.add(new Room(c, w, c, w, "store", door[0], door[1], door[2], door[3]));
                placed = true;
            }
        }
        return out;
    }

    /** The department's funky pieces put in the first rooms they fit (a room keeps its place, cells and door). */
    private static List<Room> specials(Department d, List<Room> rooms) {
        List<Room> out = new ArrayList<>(rooms);
        boolean[] taken = new boolean[out.size()];
        for (String t : specials(d))
            for (int i = 0; i < out.size(); i++) {
                Room m = out.get(i);
                if (taken[i] || !fits(t, m.c1() - m.c0() + 1, m.r1() - m.r0() + 1)) continue;
                // (never a room another opens off: the stair fills its room, the turned lab's floor is a wall)
                boolean through = false;
                for (Room o : out) through |= o != m && m.has(o.intoC(), o.intoR());
                if (through) continue;
                out.set(i, new Room(m.c0(), m.r0(), m.c1(), m.r1(), t, m.doorC(), m.doorR(), m.intoC(), m.intoR()));
                taken[i] = true;
                break;
            }
        return out;
    }

    private static boolean free(boolean[][] used, int c0, int r0, int c1, int r1) {
        for (int c = c0; c <= c1; c++) for (int w = r0; w <= r1; w++) if (used[c][w]) return false;
        return true;
    }

    /** A door for a room (c0..c1, r0..r1): one of its edge cells and the reachable cell beside it, maze first. */
    private static int[] door(boolean[][] reach, boolean[][] open, int c0, int r0, int c1, int r1, SeededRandom r) {
        List<int[]> corridor = new ArrayList<>(), rooms = new ArrayList<>();
        for (int c = c0; c <= c1; c++) for (int w = r0; w <= r1; w++)
            for (int[] d : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                int nc = c + d[0], nw = w + d[1];
                if (nc >= c0 && nc <= c1 && nw >= r0 && nw <= r1) continue;
                if (nc < 0 || nw < 0 || nc >= CELLS || nw >= CELLS || !reach[nc][nw]) continue;
                (open[nc][nw] ? corridor : rooms).add(new int[] {c, w, nc, nw});
            }
        List<int[]> from = corridor.isEmpty() ? rooms : corridor;
        return from.isEmpty() ? null : from.get(r.nextInt(from.size()));
    }

    public Socket socket(Wing w) {
        for (Socket s : sockets) if (s.wing() == w) return s;
        return null;
    }
}
