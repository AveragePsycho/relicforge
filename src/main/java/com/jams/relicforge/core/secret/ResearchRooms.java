package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.secret.FloorLayout.Department;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;

/**
 * The unstable Research Floor's department wings (Jams 2026-11-02, step 2): a wing's cross of corridors out to the
 * streets round its tile, then each of its rooms (FloorLayout.Room) carved and fitted from its template in the
 * department's look. Furnishing keeps two blocks clear inside every wall, so each door opens onto a walkway round the
 * room. Pure.
 */
final class ResearchRooms {
    private ResearchRooms() {}

    static final int FLOOR = ResearchPlan.FLOOR, LOW = FLOOR + 6, TALL = FLOOR + 10;
    private static final String[] BOARD_WORDS = {"DOOR", "BELL", "WALL", "SKY", "FLOOR", "RING", "KNOCK", "OPEN", "WAIT"};

    /** A department's floor and wall kinds. */
    static Kind floor(Department d) {
        return switch (d) {
            case RUNICS -> Kind.SEC_FLOOR;
            case BIOLOGY -> Kind.CELL_FLOOR;
            default -> Kind.FLOOR;
        };
    }

    static Kind wall(Department d) {
        return switch (d) {
            case RUNICS -> Kind.SEC_WALL;
            case LINGUISTICS -> Kind.PANEL;
            default -> Kind.WALL;
        };
    }

    /** Builds the wing's rooms; returns the far ends of the doorways that open onto the maze (Maze joins them). */
    static java.util.List<int[]> wing(ResearchPlan p, FloorLayout.Socket s) {
        Department d = s.department();
        SeededRandom r = new SeededRandom(s.index() * 0x51ED27L + s.rooms().size());
        int m = FloorLayout.MARGIN;
        int wx = s.x0() + m, wz = s.z0() + m;
        java.util.List<int[]> ports = new java.util.ArrayList<>();
        // Every room carved and its door cut before any is furnished, so nothing stands in a doorway.
        for (FloorLayout.Room room : s.rooms()) carve(p, d, room, wx, wz);
        // (The alien lab, step 2: no cross of corridors any more; the maze grows round the rooms and joins their doors.)
        for (FloorLayout.Room room : s.rooms()) {
            int[] port = door(p, s, room, wx, wz);
            if (port != null) ports.add(port);
        }
        for (FloorLayout.Room room : s.rooms()) if (!FloorLayout.specials(d).contains(room.template())) room(p, d, room, wx, wz, r);
        // The funky pieces last (Jams 2026-11-02, step 5), the stair last of all (its way out under the floor goes round
        // the others): each finds its own room under or over the wing, and one that can't is a store after all.
        for (String piece : new String[] {"line", "beam", "press", "small", "observation", "turned_lab", "bigger", "penrose"})
            for (FloorLayout.Room room : s.rooms()) {
                if (!room.template().equals(piece)) continue;
                boolean built = switch (piece) {
                    case "line" -> ProductionHalls.build(p, d, room, wx, wz);
                    case "beam" -> LabWorks.beam(p, d, room, wx, wz);
                    case "press" -> LabWorks.press(p, d, room, wx, wz);
                    case "small" -> LabWorks.small(p, d, room, wx, wz);
                    case "penrose" -> Funky.penrose(p, s, d, room, wx, wz);
                    case "observation" -> Funky.observation(p, d, room, wx, wz);
                    case "turned_lab" -> Funky.turned(p, room, wx, wz);
                    default -> Funky.bigger(p, d, room, wx, wz);
                };
                if (!built) room(p, d, new FloorLayout.Room(room.c0(), room.r0(), room.c1(), room.r1(), "store",
                        room.doorC(), room.doorR(), room.intoC(), room.intoR()), wx, wz, r);
            }
        return ports;
    }

    /** The department's floor and walls over a carved box (walls only where they're bare wall). */
    private static void paint(ResearchPlan p, int x0, int z0, int x1, int z1, int ceil, Department d) {
        Kind f = floor(d), w = wall(d);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (p.at(x, FLOOR, z) == Kind.FLOOR) p.set(x, FLOOR, z, f);
        if (w == Kind.WALL) return;
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = FLOOR + 1; y < ceil; y++)
            if (p.at(x, y, z) == Kind.WALL) p.set(x, y, z, w);
    }

    private static boolean tall(FloorLayout.Room room) {
        return switch (room.template()) {
            case "greenhouse", "column_lab", "boilers", "dead_array", "turned_lab", "line", "beam", "press" -> true;
            default -> false;
        };
    }

    private static void carve(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        int x0 = wx + room.c0() * c + 1, z0 = wz + room.r0() * c + 1, x1 = wx + (room.c1() + 1) * c - 2, z1 = wz + (room.r1() + 1) * c - 2;
        int ceil = tall(room) ? TALL : LOW;
        p.roomAt(x0, z0, x1, z1, FLOOR, ceil);
        paint(p, x0, z0, x1, z1, ceil, d);
    }

    private static void room(ResearchPlan p, Department d, FloorLayout.Room room, int wx, int wz, SeededRandom r) {
        int c = FloorLayout.CELL;
        int x0 = wx + room.c0() * c + 1, z0 = wz + room.r0() * c + 1, x1 = wx + (room.c1() + 1) * c - 2, z1 = wz + (room.r1() + 1) * c - 2;
        // The furnishing's own box: two in from every wall.
        int ix0 = x0 + 2, iz0 = z0 + 2, ix1 = x1 - 2, iz1 = z1 - 2;
        // (Jams 2026-11-05: the rooms that stood single pieces of equipment about now each hold one rig.)
        if (room.template().equals("glyph_board"))   // (the walls hung with the House's words)
            for (int x = x0 + 1; x <= x1 - 1; x += 2) {
                p.signAt(x, FLOOR + 2, z0, 2, "WORD", new String[] {BOARD_WORDS[r.nextInt(BOARD_WORDS.length)]}, "", 0, false);
                p.signAt(x, FLOOR + 2, z1, 0, "WORD", new String[] {BOARD_WORDS[r.nextInt(BOARD_WORDS.length)]}, "", 0, false);
            }
        if (RoomRigs.build(p, room.template(), ix0, iz0, ix1, iz1, tall(room) ? TALL : LOW)) return;
        switch (room.template()) {
            case "dead_array" -> {
                // A ring of posts, each topped with a cut rune, nothing lit in the middle.
                int mx = (ix0 + ix1) / 2, mz = (iz0 + iz1) / 2, rad = Math.max(2, Math.min(ix1 - ix0, iz1 - iz0) / 2);
                for (int a = 0; a < 8; a++) {
                    int x = mx + (int) Math.round(rad * Math.cos(a * Math.PI / 4)), z = mz + (int) Math.round(rad * Math.sin(a * Math.PI / 4));
                    for (int y = FLOOR + 1; y <= FLOOR + 2; y++) p.set(x, y, z, Kind.PILLAR);
                    p.set(x, FLOOR + 3, z, Kind.RUNE);
                }
                p.set(mx, FLOOR, mz, Kind.INLAY);
            }
            case "greenhouse" -> {
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                    p.set(x, TALL, z, (x - x0) % 4 == 3 || (z - z0) % 4 == 3 ? Kind.BEAM : Kind.SKY_GLASS);
                    p.set(x, TALL + 1, z, Kind.ROOF_LIGHT);
                }
                for (int z = iz0; z <= iz1; z += 2) for (int x = ix0; x <= ix1; x += 2) p.set(x, FLOOR + 1, z, Kind.PLANT);
            }
            case "ring_lab" -> {
                int mx = (ix0 + ix1) / 2, mz = (iz0 + iz1) / 2;
                for (int x = ix0; x <= ix1; x++) for (int z = iz0; z <= iz1; z++) {
                    double dd = Math.hypot(x - mx, z - mz);
                    if (dd >= 2.5 && dd < 3.5) { p.set(x, FLOOR, z, Kind.INLAY); p.set(x, LOW - 1, z, Kind.RING_LIGHT); }
                }
            }
            case "column_lab" -> {
                int mx = (ix0 + ix1) / 2, mz = (iz0 + iz1) / 2;
                for (int x = mx - 1; x <= mx + 1; x++) for (int z = mz - 1; z <= mz + 1; z++) {
                    boolean mid = x == mx && z == mz;
                    p.set(x, FLOOR, z, mid ? Kind.BUBBLER : Kind.PLINTH);
                    for (int y = FLOOR + 1; y < TALL - 1; y++) p.set(x, y, z, mid ? Kind.WATER : Kind.COLUMN_GLASS);
                    p.set(x, TALL - 1, z, Kind.CAP);
                }
            }
            case "quiet_room" -> {
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) p.set(x, FLOOR, z, x == x0 || x == x1 || z == z0 || z == z1 ? Kind.RUG_EDGE : Kind.RUG);
                p.set((ix0 + ix1) / 2, FLOOR + 1, (iz0 + iz1) / 2, Kind.SEAT_N);
            }
            case "pipe_gallery" -> {
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) p.set(x, FLOOR, z, Kind.GRATE);
                for (int z = iz0; z <= iz1; z += 2) for (int x = x0; x <= x1; x++) p.set(x, LOW - 1, z, (x - x0) % 5 == 2 ? Kind.JUNCTION : Kind.FRAME);
            }
            default -> {
                // A store: cabinets two high against the north wall, none in front of a door.
                for (int x = x0; x <= x1; x++) {
                    boolean door = false;
                    for (int k = -1; k <= 1; k++) door |= p.at(x + k, FLOOR + 1, z0 - 1) == Kind.AIR;
                    if (door) continue;
                    p.set(x, FLOOR + 1, z0, Kind.CABINET);
                    p.set(x, FLOOR + 2, z0, Kind.CABINET);
                }
            }
        }
    }

    /**
     * The room's door: three wide through the wall between its door cell and the cell it opens from. Returns the middle
     * of its far end when that's a corridor cell (open to the maze now) and the doorway's box (x0, z0, x1, z1), else
     * null (it opens into another room).
     */
    private static int[] door(ResearchPlan p, FloorLayout.Socket s, FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        int dc = room.intoC() - room.doorC(), dr = room.intoR() - room.doorR();
        boolean corridor = true;   // (opens onto the maze, unless into another room)
        for (FloorLayout.Room o : s.rooms()) corridor &= !o.has(room.intoC(), room.intoR());
        int reach = corridor ? 2 : 0;   // a corridor's open strip starts three in from its cell's edge
        if (dc != 0) {
            int edge = wx + (dc > 0 ? room.intoC() : room.doorC()) * c;   // first block of the eastern cell
            int zc = wz + room.doorR() * c + c / 2;
            int a = dc > 0 ? edge - 1 : edge - 1 - reach, b = dc > 0 ? edge + reach : edge;
            p.openingAt(a, b, zc - 1, zc + 1, FLOOR, FLOOR + 3);
            return corridor ? new int[] {dc > 0 ? b : a, zc, a, zc - 1, b, zc + 1} : null;
        }
        int edge = wz + (dr > 0 ? room.intoR() : room.doorR()) * c;
        int xc = wx + room.doorC() * c + c / 2;
        int a = dr > 0 ? edge - 1 : edge - 1 - reach, b = dr > 0 ? edge + reach : edge;
        p.openingAt(xc - 1, xc + 1, a, b, FLOOR, FLOOR + 3);
        return corridor ? new int[] {xc, dr > 0 ? b : a, xc - 1, a, xc + 1, b} : null;
    }
}
