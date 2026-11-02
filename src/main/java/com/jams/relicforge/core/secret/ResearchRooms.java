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

    static void wing(ResearchPlan p, FloorLayout.Socket s) {
        Department d = s.department();
        SeededRandom r = new SeededRandom(s.index() * 0x51ED27L + s.rooms().size());
        int t = FloorLayout.TILE, c = FloorLayout.CELL, m = FloorLayout.MARGIN, sp = FloorLayout.SPINE;
        int wx = s.x0() + m, wz = s.z0() + m;
        // The cross: five wide down the middle of the spine cells, out to each street the tile has.
        int cx = wx + sp * c + c / 2, cz = wz + sp * c + c / 2;
        int xa = s.streets()[3] ? s.x0() : wx, xb = s.streets()[1] ? s.x0() + t - 1 : wx + FloorLayout.CELLS * c - 1;
        int za = s.streets()[0] ? s.z0() : wz, zb = s.streets()[2] ? s.z0() + t - 1 : wz + FloorLayout.CELLS * c - 1;
        p.roomAt(xa, cz - 2, xb, cz + 2, FLOOR, LOW);
        p.roomAt(cx - 2, za, cx + 2, zb, FLOOR, LOW);
        paint(p, xa, cz - 2, xb, cz + 2, LOW, d);
        paint(p, cx - 2, za, cx + 2, zb, LOW, d);
        for (int x = xa; x <= xb; x++) p.glowAt(x, cz, Kind.GLOW_INLAY);
        for (int z = za; z <= zb; z++) p.glowAt(cx, z, Kind.GLOW_INLAY);
        p.friezeAt(xa, cz - 2, xb, cz + 2, LOW - 1);
        p.friezeAt(cx - 2, za, cx + 2, zb, LOW - 1);
        // Defender docks off the corridors, either side of the cross (Robotics keeps the most).
        int docks = d == Department.ROBOTICS ? 3 : 1;
        for (int i = 1; i <= docks; i++) {
            p.dockAt(cx - 4 - 6 * i, cz + 3, 0, "dept_" + d.name().toLowerCase());
            p.dockAt(cx + 4 + 6 * i, cz - 3, 2, "dept_" + d.name().toLowerCase());
        }
        // Its number by each way in.
        int off = m + sp * c + c / 2;
        for (int side = 0; side < 4; side++) if (s.streets()[side]) p.plaqueAt(s, side, off);
        // Every room carved and its door cut before any is furnished, so nothing stands in a doorway.
        for (FloorLayout.Room room : s.rooms()) carve(p, d, room, wx, wz);
        for (FloorLayout.Room room : s.rooms()) door(p, room, wx, wz);
        for (FloorLayout.Room room : s.rooms()) if (!FloorLayout.specials(d).contains(room.template())) room(p, d, room, wx, wz, r);
        // The funky pieces last (Jams 2026-11-02, step 5), the stair last of all (its way out under the floor goes round
        // the others): each finds its own room under or over the wing, and one that can't is a store after all.
        for (String piece : new String[] {"observation", "turned_lab", "bigger", "penrose"})
            for (FloorLayout.Room room : s.rooms()) {
                if (!room.template().equals(piece)) continue;
                boolean built = switch (piece) {
                    case "penrose" -> Funky.penrose(p, s, d, room, wx, wz);
                    case "observation" -> Funky.observation(p, d, room, wx, wz);
                    case "turned_lab" -> Funky.turned(p, room, wx, wz);
                    default -> Funky.bigger(p, d, room, wx, wz);
                };
                if (!built) room(p, d, new FloorLayout.Room(room.c0(), room.r0(), room.c1(), room.r1(), "store",
                        room.doorC(), room.doorR(), room.intoC(), room.intoR()), wx, wz, r);
            }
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
            case "greenhouse", "column_lab", "boilers", "dead_array", "turned_lab" -> true;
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
        switch (room.template()) {
            case "etching_lab" -> {
                // Benches, each a row of half-cut rune blocks.
                for (int z = iz0; z <= iz1; z += 3) for (int x = ix0; x <= ix1; x++) p.set(x, FLOOR + 1, z, (x + z) % 3 == 0 ? Kind.LATHE : (x + z) % 3 == 1 ? Kind.RUNE : Kind.DESK);
            }
            case "test_bench" -> {
                for (int x = ix0; x <= ix1; x++) { p.glowAt(x, iz0, Kind.GLOW_INLAY); p.glowAt(x, iz1, Kind.GLOW_INLAY); }
                for (int z = iz0; z <= iz1; z++) { p.glowAt(ix0, z, Kind.GLOW_INLAY); p.glowAt(ix1, z, Kind.GLOW_INLAY); }
                // Lens arrays in a grid inside the lit square, each read from a console beside it.
                for (int z = iz0 + 2; z <= iz1 - 2; z += 4) for (int x = ix0 + 2; x <= ix1 - 2; x += 4) {
                    p.set(x, FLOOR + 1, z, Kind.LENS);
                    if (x + 1 < ix1) p.set(x + 1, FLOOR + 1, z, Kind.CONSOLE);
                }
            }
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
            case "drafting" -> {
                for (int z = iz0; z <= iz1; z += 3) for (int x = ix0; x <= ix1; x += 3) {
                    p.set(x, FLOOR + 1, z, Kind.CONSOLE);
                    if (z + 1 <= iz1) p.set(x, FLOOR + 1, z + 1, Kind.SEAT_S);
                }
            }
            case "glyph_board" -> {
                // The walls hung with the House's words, lecterns down the middle.
                for (int x = x0 + 1; x <= x1 - 1; x += 2) {
                    p.signAt(x, FLOOR + 2, z0, 2, "WORD", new String[] {BOARD_WORDS[r.nextInt(BOARD_WORDS.length)]}, "", 0, false);
                    p.signAt(x, FLOOR + 2, z1, 0, "WORD", new String[] {BOARD_WORDS[r.nextInt(BOARD_WORDS.length)]}, "", 0, false);
                }
                for (int z = iz0 + 1; z <= iz1 - 1; z += 4) for (int x = ix0; x <= ix1; x += 2) p.set(x, FLOOR + 1, z, Kind.LOOM);
            }
            case "typing_pool" -> {
                for (int z = iz0; z <= iz1; z += 2) for (int x = ix0; x <= ix1; x += 2) p.set(x, FLOOR + 1, z, Kind.CONSOLE);
            }
            case "assembly" -> {
                // Lines five apart: a belt fed by chutes from the ceiling, cradles along one side, a grinder at its end.
                int lines = Math.max(1, (iz1 - iz0 + 1) / 5), first = (iz0 + iz1) / 2 - (lines - 1) * 5 / 2;
                for (int line = 0; line < lines; line++) {
                    int mz = first + line * 5;
                    for (int x = ix0; x <= ix1; x++) {
                        p.set(x, FLOOR + 1, mz, x == ix1 ? Kind.GRINDER : Kind.BELT);
                        if (x % 4 == 1 && x < ix1) p.set(x, LOW - 1, mz, Kind.CHUTE);
                        if (x % 3 == 0 && x < ix1) {
                            if (mz - 1 >= iz0) p.set(x, FLOOR + 1, mz - 1, Kind.ASSEMBLER);
                            else if (mz + 1 <= iz1) p.set(x, FLOOR + 1, mz + 1, Kind.ASSEMBLER);
                        }
                        if (mz - 1 >= iz0) p.set(x, FLOOR, mz - 1, x % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
                        if (mz + 1 <= iz1) p.set(x, FLOOR, mz + 1, x % 2 == 1 ? Kind.HAZARD : Kind.HAZARD_DARK);
                    }
                }
            }
            case "parts_racks" -> {
                for (int x = ix0; x <= ix1; x += 3) for (int z = iz0; z <= iz1; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++)
                    p.set(x, y, z, y == FLOOR + 2 && z % 2 == 0 ? Kind.SAMPLES : Kind.CABINET);
            }
            case "charging" -> {
                // Bays: a pad each between steel posts, a lamp over it.
                for (int z = iz0; z <= iz1; z += 4) for (int x = ix0; x <= ix1; x += 4) {
                    p.set(x, FLOOR, z, Kind.DOCK);
                    p.set(x, FLOOR + 4, z, Kind.DOCK_LIGHT);
                    if (x + 1 <= ix1) {
                        for (int y = FLOOR + 1; y <= FLOOR + 2; y++) p.set(x + 1, y, z, Kind.FRAME);
                        p.set(x + 1, FLOOR + 3, z, Kind.JUNCTION);
                    }
                }
            }
            case "cold_store" -> {
                // Cryo pods: a plinth, glass two high, a cap.
                for (int z = iz0; z <= iz1; z += 3) for (int x = ix0; x <= ix1; x += 3) {
                    p.set(x, FLOOR + 1, z, Kind.VAT);
                    p.set(x, FLOOR + 2, z, Kind.VAT_TOP);
                    p.set(x, FLOOR + 3, z, Kind.JUNCTION);
                }
            }
            case "jars" -> {
                for (int z = iz0; z <= iz1; z += 3) for (int x = ix0; x <= ix1; x++) {
                    p.set(x, FLOOR + 1, z, Kind.DESK);
                    if (x % 2 == 0) p.set(x, FLOOR + 2, z, Kind.SAMPLES);
                }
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
            case "boilers" -> {
                for (int z = iz0; z + 2 <= iz1; z += 5) for (int x = ix0; x + 2 <= ix1; x += 5) {
                    for (int a = x; a <= x + 2; a++) for (int b = z; b <= z + 2; b++) for (int y = FLOOR + 1; y <= FLOOR + 5; y++) p.set(a, y, b, Kind.FRAME);
                    for (int y = FLOOR + 6; y < TALL; y++) p.set(x + 1, y, z + 1, Kind.FRAME);
                    if (x + 3 <= ix1) p.set(x + 3, FLOOR + 1, z + 1, Kind.TANK);
                }
            }
            case "pipe_gallery" -> {
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) p.set(x, FLOOR, z, Kind.GRATE);
                for (int z = iz0; z <= iz1; z += 2) for (int x = x0; x <= x1; x++) p.set(x, LOW - 1, z, (x - x0) % 5 == 2 ? Kind.JUNCTION : Kind.FRAME);
            }
            case "pumps" -> {
                for (int z = iz0; z <= iz1; z += 4) for (int x = ix0; x <= ix1; x += 4) {
                    p.set(x, FLOOR, z, Kind.WATER);
                    p.set(x + 1 <= ix1 ? x + 1 : x, FLOOR + 1, z, Kind.TANK);
                }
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

    /** The room's door: three wide through the wall between its door cell and the cell it opens from. */
    private static void door(ResearchPlan p, FloorLayout.Room room, int wx, int wz) {
        int c = FloorLayout.CELL;
        int dc = room.intoC() - room.doorC(), dr = room.intoR() - room.doorR();
        boolean corridor = FloorLayout.corridor(room.intoC(), room.intoR());
        int reach = corridor ? 2 : 0;   // a corridor's open strip starts three in from its cell's edge
        if (dc != 0) {
            int edge = wx + (dc > 0 ? room.intoC() : room.doorC()) * c;   // first block of the eastern cell
            int zc = wz + room.doorR() * c + c / 2;
            int a = dc > 0 ? edge - 1 : edge - 1 - reach, b = dc > 0 ? edge + reach : edge;
            p.openingAt(a, b, zc - 1, zc + 1, FLOOR, FLOOR + 3);
        } else {
            int edge = wz + (dr > 0 ? room.intoR() : room.doorR()) * c;
            int xc = wx + room.doorC() * c + c / 2;
            int a = dr > 0 ? edge - 1 : edge - 1 - reach, b = dr > 0 ? edge + reach : edge;
            p.openingAt(xc - 1, xc + 1, a, b, FLOOR, FLOOR + 3);
        }
    }
}
