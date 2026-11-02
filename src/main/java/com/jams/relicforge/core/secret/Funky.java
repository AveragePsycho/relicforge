package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.secret.FloorLayout.Department;
import com.jams.relicforge.core.secret.ResearchPlan.Fold;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * The Research Floor's funky pieces (Jams 2026-11-02, step 5), as room templates a department wing rolls: the store
 * that's bigger inside, the Penrose stair, the observation gallery that looks back at itself, the lab built on its side.
 * They move people the way the Archive's folds do ({@link Fold}), never with a word. Pure.
 */
final class Funky {
    private Funky() {}

    static final int FLOOR = ResearchPlan.FLOOR, PLANT = ResearchPlan.PLANT, DROP = FLOOR - PLANT;

    /**
     * A room's way in: the step inward (ix, iz) from the cell it opens off, the row of the room's own wall the door
     * goes through (along that axis), and the door's middle across it. Positions are named (along, across).
     */
    record Way(int ix, int iz, int wall, int mid) {
        int x(int along, int across) {
            return ix != 0 ? along : across;
        }

        int z(int along, int across) {
            return ix != 0 ? across : along;
        }

        int in() {
            return ix + iz;
        }

        /** The room's rows along: its first and last inside the walls. */
        int first() {
            return wall + in();
        }
    }

    static Way way(FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        int dc = room.intoC() - room.doorC(), dr = room.intoR() - room.doorR();
        int x0 = wx + room.c0() * c + 1, z0 = wz + room.r0() * c + 1, x1 = wx + (room.c1() + 1) * c - 2, z1 = wz + (room.r1() + 1) * c - 2;
        if (dc != 0) return new Way(-dc, 0, dc > 0 ? x1 + 1 : x0 - 1, wz + room.doorR() * c + c / 2);
        return new Way(0, -dr, dr > 0 ? z1 + 1 : z0 - 1, wx + room.doorC() * c + c / 2);
    }

    /** The room's inside {x0, z0, x1, z1}. */
    static int[] box(FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        return new int[] {wx + room.c0() * c + 1, wz + room.r0() * c + 1, wx + (room.c1() + 1) * c - 2, wz + (room.r1() + 1) * c - 2};
    }

    /** The compass way (0 north .. 3 west) of a step (dx, dz). */
    static int compass(int dx, int dz) {
        return dz < 0 ? 0 : dx > 0 ? 1 : dz > 0 ? 2 : 3;
    }

    private static boolean solid(ResearchPlan p, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
            for (int y = y0; y <= y1; y++) if (p.at(x, y, z) != Kind.WALL) return false;
        return true;
    }

    // --- bigger inside --------------------------------------------------------------------------------

    /**
     * A one-cell store that's three cells inside: step through its door and you're in a hall of cabinets under the wing,
     * the same doorway behind you; step back out of it and you're in the corridor again. Nothing above gives it away.
     */
    static boolean bigger(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        Way w = way(room, wx, wz);
        int in = w.in();
        for (int half : new int[] {15, 12, 9, 7}) for (int shift : new int[] {0, 4, -4, 8, -8}) {
            if (Math.abs(shift) > half - 3) continue;
            int lo = w.mid + shift - half - 1, hi = w.mid + shift + half + 1;   // its walls across
            int depth = 2 * half + 1;
            int farWall = w.wall + in * (depth + 1);
            // Its walls and all, and the doorway's way out, must be bare rock under the floor.
            if (!solid(p, w.x(w.wall, lo), PLANT - 1, w.z(w.wall, lo), w.x(farWall, hi), FLOOR - DROP + 7, w.z(farWall, hi)))
                continue;
            if (!solid(p, w.x(w.wall - in * 4, w.mid - 2), PLANT, w.z(w.wall - in * 4, w.mid - 2), w.x(w.wall - in, w.mid + 2), PLANT + 5, w.z(w.wall - in, w.mid + 2)))
                continue;
            Kind f = ResearchRooms.floor(d), wl = ResearchRooms.wall(d);
            int floor = FLOOR - DROP, ceil = ResearchRooms.LOW - DROP;
            for (int k = 0; k <= depth + 1; k++) for (int b = lo; b <= hi; b++) {
                int a = w.wall + in * k, x = w.x(a, b), z = w.z(a, b);
                boolean edge = k == 0 || k == depth + 1 || b == lo || b == hi;
                if (edge) { for (int y = floor; y <= ceil; y++) p.set(x, y, z, wl); continue; }
                p.set(x, floor, z, f);
                for (int y = floor + 1; y < ceil; y++) p.set(x, y, z, Kind.AIR);
                p.set(x, ceil, z, (k % 4 == 2 && Math.floorMod(b - w.mid, 4) == 2) ? Kind.LIGHT : Kind.CEILING);
                // Cabinets in rows across, an aisle up the middle, the first rows as bare as the store above.
                if (k >= 10 && k <= depth - 1 && k % 4 == 2 && Math.abs(b - w.mid) > 1 && b > lo + 1 && b < hi - 1) {
                    p.set(x, floor + 1, z, Kind.CABINET);
                    p.set(x, floor + 2, z, Kind.CABINET);
                }
            }
            // The doorway as it is above, and a step of the corridor beyond it.
            for (int k = 0; k <= 3; k++) for (int b = w.mid - 1; b <= w.mid + 1; b++) {
                int a = w.wall - in * k, x = w.x(a, b), z = w.z(a, b);
                p.set(x, floor, z, k >= 2 ? Kind.FLOOR : f);
                for (int y = floor + 1; y <= floor + 3; y++) p.set(x, y, z, Kind.AIR);
            }
            // The store above: bare, lit, the same floor.
            int[] bx = box(room, wx, wz);
            for (int x = bx[0]; x <= bx[2]; x++) for (int z = bx[1]; z <= bx[3]; z++)
                if (Math.floorMod(x - bx[0], 4) == 2 && Math.floorMod(z - bx[1], 4) == 2) p.set(x, ResearchRooms.LOW, z, Kind.LIGHT);
            p.foldAt(fold(w, w.first(), w.mid - 1, w.mid + 1, FLOOR + 1, FLOOR + 3, in, -DROP));
            p.foldAt(fold(w, w.wall, w.mid - 1, w.mid + 1, floor + 1, floor + 3, -in, DROP));
            return true;
        }
        return false;
    }

    /** A straight fold across one row {@code along} (across lo..hi), taken going {@code way} along, {@code dy} up. */
    static Fold fold(Way w, int along, int lo, int hi, int y0, int y1, int way, int dy) {
        int x0 = w.x(along, lo), z0 = w.z(along, lo), x1 = w.x(along, hi), z1 = w.z(along, hi);
        int dx = w.ix != 0 ? way : 0, dz = w.ix != 0 ? 0 : way;
        return new Fold(Math.min(x0, x1), y0, Math.min(z0, z1), Math.max(x0, x1), y1, Math.max(z0, z1), dx, dz, 0, 0, 0, 0, dy, 0);
    }

    // --- the Penrose stair ------------------------------------------------------------------------------

    /** A Penrose stair's rise each way round (the plant storey is one round down). */
    static final int RISE = DROP;

    /**
     * A stair in a tunnel round the room's walls: up it, all the way round, and you're back where you started, still
     * climbing; down it, the other way, one round takes you to the plant storey, and a hall out to the nearest gallery.
     * The room itself is solid.
     */
    static boolean penrose(ResearchPlan p, FloorLayout.Socket s, Department d, FloorLayout.Room room, int wx, int wz) {
        int[] b = box(room, wx, wz);
        Way w = way(room, wx, wz);
        // The loop: round the room's inside edge, clockwise from its north-west corner.
        List<int[]> ring = new ArrayList<>();
        for (int x = b[0]; x < b[2]; x++) ring.add(new int[] {x, b[1]});
        for (int z = b[1]; z < b[3]; z++) ring.add(new int[] {b[2], z});
        for (int x = b[2]; x > b[0]; x--) ring.add(new int[] {x, b[3]});
        for (int z = b[3]; z > b[1]; z--) ring.add(new int[] {b[0], z});
        int n = ring.size(), start = -1;
        int dx0 = w.x(w.first(), w.mid), dz0 = w.z(w.first(), w.mid);
        for (int i = 0; i < n; i++) if (ring.get(i)[0] == dx0 && ring.get(i)[1] == dz0) start = i;
        if (start < 0) return false;
        List<int[]> loop = new ArrayList<>();
        for (int i = 0; i < n; i++) loop.add(ring.get((start + i) % n));
        // Under it, bare rock to the plant floor (no gallery or boiler hall in the way).
        if (!solid(p, b[0] - 1, PLANT - 1, b[1] - 1, b[2] + 1, FLOOR - 1, b[3] + 1)) return false;
        // The rises: evenly round, clear of the turns and of the door's stretch.
        boolean[] rise = new boolean[n];
        int placed = 0;
        for (int k = 0; k < RISE; k++) {
            int i = 5 + (int) Math.round(k * (n - 10) / (double) (RISE - 1));
            while (i < n - 4 && (turn(loop, i) || turn(loop, i - 1) || rise[i])) i++;
            if (i >= n - 4) return false;
            rise[i] = true;
            placed++;
        }
        if (placed != RISE) return false;
        int base = FLOOR + 1;
        int[] stand = new int[n];
        for (int i = 0, h = base; i < n; i++) { if (rise[i]) h++; stand[i] = h; }
        Kind f = ResearchRooms.floor(d);
        // The room solid, up to the top round's head room.
        for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++)
            for (int y = FLOOR; y <= base + RISE + 3; y++) p.set(x, y, z, Kind.WALL);
        for (int i = 0; i < n; i++) {
            int[] c = loop.get(i), prev = loop.get((i + n - 1) % n);
            int way = compass(c[0] - prev[0], c[1] - prev[1]);
            for (int round : new int[] {0, -RISE}) {
                int h = stand[i] + round;
                if (rise[i]) p.stepAt(c[0], h - 1, c[1], way);
                else p.set(c[0], h - 1, c[1], h - 1 == PLANT ? Kind.GRATE : f);
                for (int y = h; y <= h + 2; y++) p.set(c[0], y, c[1], Kind.AIR);
                if (i % 5 == 0) p.set(c[0], h + 3, c[1], Kind.LIGHT);
            }
        }
        // The top round runs on past the start (as the bottom one does), and stepping on there is stepping on here.
        for (int i = 0; i <= 4; i++) {
            int[] c = loop.get(i);
            p.set(c[0], base + RISE - 1, c[1], f);
            for (int y = base + RISE; y <= base + RISE + 2; y++) p.set(c[0], y, c[1], Kind.AIR);
            if (i % 5 == 0) p.set(c[0], base + RISE + 3, c[1], Kind.LIGHT);
        }
        int[] c0 = loop.get(0), cl = loop.get(n - 1);
        int sx = Integer.signum(c0[0] - cl[0]), sz = Integer.signum(c0[1] - cl[1]);
        p.foldAt(new Fold(c0[0], base + RISE - 1, c0[1], c0[0], base + RISE + 2, c0[1], sx, sz, 0, 0, 0, 0, -RISE, 0));
        // The foot of the stair, out to the nearest gallery or boiler hall.
        out(p, loop, rise, b);
        return true;
    }

    private static boolean turn(List<int[]> loop, int i) {
        int n = loop.size();
        int[] a = loop.get((i + n - 1) % n), c = loop.get(i), e = loop.get((i + 1) % n);
        return c[0] - a[0] != e[0] - c[0] || c[1] - a[1] != e[1] - c[1];
    }

    /** A hall from the bottom round's foot (before its first rise) straight out to the nearest open plant floor. */
    private static void out(ResearchPlan p, List<int[]> loop, boolean[] rise, int[] box) {
        int y = PLANT;
        int[] best = null;
        int bestLen = Integer.MAX_VALUE;
        for (int i = 0; i < loop.size() && !rise[i]; i++) {
            int[] c = loop.get(i);
            for (int[] d : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= box[0] && nx <= box[2] && nz >= box[1] && nz <= box[3]) continue;   // (not back through the stair)
                for (int k = 1; k < 140 && k < bestLen; k++) {
                    int x = c[0] + d[0] * k, z = c[1] + d[1] * k;
                    Kind at = p.at(x, y + 1, z);
                    if (at == Kind.WALL) continue;
                    Kind under = p.at(x, y, z);
                    if (at == Kind.AIR && (under == Kind.GRATE || under == Kind.SEC_FLOOR || under == Kind.HAZARD) && k > 2) {
                        best = new int[] {c[0], c[1], d[0], d[1], k};
                        bestLen = k;
                    }
                    break;
                }
            }
        }
        if (best == null) return;
        for (int k = 1; k < best[4]; k++) {
            int x = best[0] + best[2] * k, z = best[1] + best[3] * k;
            p.set(x, y, z, Kind.GRATE);
            for (int h = y + 1; h <= y + 3; h++) p.set(x, h, z, Kind.AIR);
        }
    }

    // --- the observation gallery ---------------------------------------------------------------------

    /**
     * A lab with a window in its floor and one in its ceiling. Up a stair is the gallery over it, looking down through
     * the lab and its floor window into the same gallery again, under it.
     */
    static boolean observation(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        int[] b = box(room, wx, wz);
        int low = ResearchRooms.LOW, gh = low - FLOOR;   // the lab's ceiling is the gallery's floor; each is gh tall
        int top = low + gh, under = FLOOR - gh;          // the gallery's ceiling; the copy's floor
        if (!solid(p, b[0] - 1, under - 1, b[1] - 1, b[2] + 1, FLOOR - 1, b[3] + 1)) return false;
        if (!solid(p, b[0] - 1, low + 1, b[1] - 1, b[2] + 1, top + 1, b[3] + 1)) return false;
        Way w = way(room, wx, wz);
        Kind f = ResearchRooms.floor(d);
        int mx = (b[0] + b[2]) / 2, mz = (b[1] + b[3]) / 2;
        // The gallery and its copy below.
        for (int g : new int[] {low, under}) {
            for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
                boolean window = Math.abs(x - mx - 0.5) < 3 && Math.abs(z - mz - 0.5) < 3;
                boolean rail = !window && Math.abs(x - mx - 0.5) < 4 && Math.abs(z - mz - 0.5) < 4;
                // (its floor's lamps are the lab's ceiling lights)
                boolean lamp = !window && !rail && Math.floorMod(x - b[0], 5) == 2 && Math.floorMod(z - b[1], 5) == 2;
                p.set(x, g, z, window ? Kind.GLASS : lamp ? Kind.LIGHT : f);
                for (int y = g + 1; y < g + gh; y++) p.set(x, y, z, Kind.AIR);
                if (rail) p.set(x, g + 1, z, Kind.RAIL);
                if (g == under) p.set(x, g + gh, z, window ? Kind.GLASS : f == Kind.FLOOR ? Kind.FLOOR : f);
                else p.set(x, g + gh, z, Math.floorMod(x - b[0], 5) == 2 && Math.floorMod(z - b[1], 5) == 2 ? Kind.LIGHT : Kind.CEILING);
                // Seats round the rail, facing in.
                if (!rail && !window && Math.abs(x - mx - 0.5) < 5 && Math.abs(z - mz - 0.5) < 5 && (x + z) % 3 == 0)
                    p.set(x, g + 1, z, z < mz ? Kind.SEAT_S : Kind.SEAT_N);
            }
        }
        // (the copy's ceiling is the lab's floor, window and all: set as the lab's below)
        for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
            boolean window = Math.abs(x - mx - 0.5) < 3 && Math.abs(z - mz - 0.5) < 3;
            p.set(x, FLOOR, z, window ? Kind.GLASS : f);
        }
        // Up from the lab: a straight flight along its far wall, through the ceiling into the gallery.
        int in = w.in(), far = w.wall + in * (Math.abs(w.ix != 0 ? b[2] - b[0] : b[3] - b[1]) + 1);
        int lo = w.ix != 0 ? b[1] : b[0], hi = w.ix != 0 ? b[3] : b[2];
        int b0 = lo + 2, dir = 1;
        if (Math.abs(w.mid - b0) < 4) { b0 = hi - 2; dir = -1; }
        int way = compass(w.ix != 0 ? 0 : dir, w.ix != 0 ? dir : 0);
        for (int i = 1; i <= gh; i++) {
            int across = b0 + dir * i, x = w.x(far, across), z = w.z(far, across), h = FLOOR + i;
            p.stepAt(x, h, z, way);
            for (int y = h + 1; y <= Math.min(h + 3, low + gh - 1); y++) p.set(x, y, z, Kind.AIR);
        }
        // The landing at the top.
        int lx = w.x(far, b0 + dir * (gh + 1)), lz = w.z(far, b0 + dir * (gh + 1));
        p.set(lx, low, lz, f);
        return true;
    }

    // --- the turned lab -------------------------------------------------------------------------------

    /**
     * A test chamber built on its side: its floor is the far wall (desks, lamps, cabinets and chairs stand out of it),
     * its ceiling lights are the door's wall, and you walk on what was its wall.
     */
    static boolean turned(ResearchPlan p, FloorLayout.Room room, int wx, int wz) {
        int[] b = box(room, wx, wz);
        Way w = way(room, wx, wz);
        int in = w.in(), depth = Math.abs(w.ix != 0 ? b[2] - b[0] : b[3] - b[1]) + 1;
        int far = w.wall + in * depth;   // the lab's floor: the last row inside
        int lo = w.ix != 0 ? b[1] : b[0], hi = w.ix != 0 ? b[3] : b[2];
        int top = ResearchRooms.TALL;
        // What was its floor and ceiling are its walls now: plain wall underfoot, its side lamps above.
        for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
            p.set(x, FLOOR, z, Kind.WALL);
            p.set(x, top, z, Math.floorMod(x - b[0], 4) == 2 && Math.floorMod(z - b[1], 4) == 2 ? Kind.LIGHT : Kind.WALL);
        }
        // Its floor: rows of desks with lamps on them and a chair before each, cabinets between, a rug.
        for (int y = FLOOR + 2; y <= top - 2; y += 3)
            for (int across = lo + 2; across <= hi - 2; across += 4) {
                int x = w.x(far, across), z = w.z(far, across);
                p.set(x, y, z, Kind.DESK);
                p.set(w.x(far - in, across), y, w.z(far - in, across), Kind.DESK_LAMP);
                p.set(w.x(far, across + 1), y, w.z(far, across + 1), Kind.CHAIR);
                if (across + 2 <= hi - 2) {
                    p.set(w.x(far, across + 2), y, w.z(far, across + 2), Kind.CABINET);
                    p.set(w.x(far - in, across + 2), y, w.z(far - in, across + 2), Kind.CABINET);
                }
            }
        for (int y = FLOOR + 1; y < top; y++) for (int across = lo; across <= hi; across++)
            if (p.at(w.x(far, across), y, w.z(far, across)) == Kind.AIR && (y == FLOOR + 1 || y == top - 1 || across == lo || across == hi))
                p.set(w.x(far + in, across), y, w.z(far + in, across), Kind.RUG_EDGE);
        // Its ceiling's lamps, on the door's wall, clear of the door.
        for (int y = FLOOR + 3; y <= top - 2; y += 3)
            for (int across = lo + 1; across <= hi - 1; across += 3)
                if (Math.abs(across - w.mid) > 2 || y > FLOOR + 4) p.set(w.x(w.wall, across), y, w.z(w.wall, across), Kind.LIGHT);
        return true;
    }
}
