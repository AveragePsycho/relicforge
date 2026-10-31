package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.List;

/**
 * The Research Floor's layout (secrets design, "The Research Floor and Containment", S13 A clean lab): one fixed hub,
 * the one place in the building that never shuffles. A lift lobby in the south; a corridor north to the sealed door of
 * the testing wing (the Off-Plan floors, step 5); west, the Records room (specimen tags on the wall, filing cabinets)
 * and the empty office of the one the Ledger answers to; east, the Containment gallery, a row of cells behind glass,
 * each with its release valve on the gallery side. Coordinates are local (0..{@link #X}-1, 0..{@link #Y}-1,
 * 0..{@link #Z}-1); the floor is y {@link #FLOOR}, the ceiling y {@link #CEILING}. Pure.
 */
public final class ResearchPlan {
    public static final int X = 80, Y = 8, Z = 58, FLOOR = 1, CEILING = 6;

    /** What a block of the floor is. */
    public enum Kind {
        /** Outside the building: nothing. */
        VOID, AIR, FLOOR, TRIM, WALL, BASE, CEILING, LIGHT,
        /** A glass partition; a cell's front; frosted glass over a cell nobody can read yet. */
        GLASS, CELL_GLASS, FROSTED,
        /** A cell's steel frame and its own floor. */
        FRAME, CELL_FLOOR,
        /** The Hive culture's walls and floor (Blight blocks), a specimen case in it, ichor on the glass. */
        HIVE, HIVE_SPECIMEN,
        /** The Reservoir sample: Abyss water, a dark floor under it. */
        WATER, TANK_FLOOR,
        /** Records: a filing cabinet; where a specimen tag hangs (a sign on the wall face). */
        CABINET, TAG,
        /** The office: desk, chair, lectern. */
        DESK, CHAIR, LECTERN,
        /** A lab cart left in a corridor. */
        CART,
        /** The testing wing's sealed door; a Staff Lift door (lower and upper half); a cell's release valve. */
        TESTING_DOOR, LIFT, LIFT_TOP, VALVE,
        /** Step 5: the service lift in the testing wing door, down to the Off-Plan floors (lower and upper half). */
        SERVICE_LIFT, SERVICE_LIFT_TOP
    }

    /** What a cell holds. */
    public enum Specimen { HIVE, RESERVOIR, FROSTED }

    /** A cell: its index, its box (x0..x1, z0..z1, inside), what's in it, its valve. */
    public record Cell(int index, int x0, int z0, int x1, int z1, Specimen specimen, int[] valve) {}

    /** Where a specimen tag hangs: the block in front of the wall, and the way it faces (0 east, 1 west). */
    public record Tag(int x, int y, int z, int facing) {}

    private final Kind[] grid = new Kind[X * Y * Z];
    public final List<Cell> cells = new ArrayList<>();
    public final List<Tag> tags = new ArrayList<>();
    public final List<int[]> cabinets = new ArrayList<>();
    /** Where people arrive (feet), the lift back (lower half), the testing wing door (lower middle). */
    public final int[] arrival = {40, FLOOR + 1, 50}, lift = {40, FLOOR + 1, Z - 1}, testing = {40, FLOOR + 1, 3};
    /** The Ledger boss's chair, behind the desk. */
    public final int[] chair = {22, FLOOR + 1, 15};

    public static final ResearchPlan PLAN = new ResearchPlan();

    private ResearchPlan() {
        java.util.Arrays.fill(grid, Kind.VOID);
        // The shell: one big slab of building, walled and ceilinged.
        box(0, 0, 0, X - 1, Y - 1, Z - 1, Kind.WALL);
        room(1, 1, X - 2, Z - 2, Kind.WALL);   // solid inside; rooms carve out of it
        // The lift lobby (south), the corridor (north), the testing wing door at its end.
        room(32, 44, 48, Z - 2, null);
        room(36, 4, 44, 44, null);
        set(testing[0], FLOOR + 1, 2, Kind.TESTING_DOOR);
        set(testing[0] - 1, FLOOR + 1, 2, Kind.TESTING_DOOR);
        set(testing[0], FLOOR + 2, 2, Kind.TESTING_DOOR);
        set(testing[0] - 1, FLOOR + 2, 2, Kind.TESTING_DOOR);
        set(testing[0], FLOOR + 3, 2, Kind.TESTING_DOOR);
        set(testing[0] - 1, FLOOR + 3, 2, Kind.TESTING_DOOR);
        for (int y = FLOOR + 1; y <= FLOOR + 3; y++) for (int x = testing[0] - 1; x <= testing[0]; x++) set(x, y, 3, Kind.AIR);
        set(testing[0], FLOOR + 1, 2, Kind.SERVICE_LIFT);
        set(testing[0], FLOOR + 2, 2, Kind.SERVICE_LIFT_TOP);
        set(lift[0], lift[1], lift[2], Kind.LIFT);
        set(lift[0], lift[1] + 1, lift[2], Kind.LIFT_TOP);
        // West: the Records room, then the office.
        room(3, 30, 30, 42, null);
        door(31, 35, 34, 37);
        for (int z = 31; z <= 41; z += 2) tags.add(new Tag(3, FLOOR + 2, z, 0));
        for (int x = 8; x <= 28; x += 4) {
            for (int dx = 0; dx < 2; dx++) {
                set(x + dx, FLOOR + 1, 30, Kind.CABINET);
                set(x + dx, FLOOR + 2, 30, Kind.CABINET);
                cabinets.add(new int[] {x + dx, FLOOR + 1, 30});
            }
        }
        for (int x = 10; x <= 26; x += 8) for (int z = 35; z <= 37; z++) set(x, FLOOR + 1, z, Kind.DESK);
        room(12, 12, 30, 26, null);
        door(31, 35, 18, 21);
        for (int x = 19; x <= 25; x++) set(x, FLOOR + 1, 16, Kind.DESK);
        set(chair[0], chair[1], chair[2], Kind.CHAIR);
        set(27, FLOOR + 1, 24, Kind.LECTERN);
        for (int z = 13; z <= 25; z += 3) { set(13, FLOOR + 1, z, Kind.CABINET); set(13, FLOOR + 2, z, Kind.CABINET); cabinets.add(new int[] {13, FLOOR + 1, z}); }
        // East: the Containment gallery and its cells.
        room(48, 6, 54, 43, null);
        door(45, 47, 22, 27);
        door(45, 47, 38, 41);
        Specimen[] what = {Specimen.HIVE, Specimen.RESERVOIR, Specimen.FROSTED, Specimen.FROSTED, Specimen.FROSTED, Specimen.FROSTED};
        for (int i = 0; i < what.length; i++) {
            int z0 = 7 + i * 6, z1 = z0 + 4, x0 = 56, x1 = 74;
            room(x0, z0, x1, z1, null);
            for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = FLOOR + 1; y < CEILING; y++) set(55, y, z, Kind.FRAME);
            for (int z = z0; z <= z1; z++) for (int y = FLOOR + 1; y < CEILING - 1; y++)
                set(55, y, z, what[i] == Specimen.FROSTED ? Kind.FROSTED : Kind.CELL_GLASS);
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                Kind fl = what[i] == Specimen.HIVE ? Kind.HIVE : what[i] == Specimen.RESERVOIR ? Kind.TANK_FLOOR : Kind.CELL_FLOOR;
                set(x, FLOOR, z, fl);
                if (what[i] == Specimen.RESERVOIR) for (int y = FLOOR + 1; y < CEILING - 1; y++) set(x, y, z, Kind.WATER);
            }
            if (what[i] == Specimen.HIVE) {
                // Chitin grown up the walls inside, one specimen case at the back.
                for (int z = z0; z <= z1; z++) for (int y = FLOOR + 1; y < CEILING; y++) if ((z * 7 + y * 3) % 5 < 2) set(x1, y, z, Kind.HIVE);
                for (int x = x0 + 4; x <= x1; x++) for (int y = FLOOR + 1; y < CEILING; y++) if ((x * 5 + y) % 4 == 0) { set(x, y, z0, Kind.HIVE); set(x, y, z1, Kind.HIVE); }
                set(x1 - 3, FLOOR + 1, (z0 + z1) / 2, Kind.HIVE_SPECIMEN);
            }
            int[] valve = what[i] == Specimen.FROSTED ? null : new int[] {54, FLOOR + 1, z1};
            if (valve != null) set(valve[0], valve[1], valve[2], Kind.VALVE);
            cells.add(new Cell(i, x0, z0, x1, z1, what[i], valve));
        }
        // A cart or two left about.
        set(38, FLOOR + 1, 30, Kind.CART);
        set(50, FLOOR + 1, 12, Kind.CART);
        // Floors with a trim round the rooms, a baseboard along the walls, lights in the ceiling every four blocks.
        List<int[]> trim = new ArrayList<>(), base = new ArrayList<>();
        for (int x = 0; x < X; x++) for (int z = 0; z < Z; z++) {
            if (at(x, FLOOR, z) != Kind.FLOOR || at(x, FLOOR + 1, z) != Kind.AIR) continue;
            boolean edge = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (at(x + d[0], FLOOR + 1, z + d[1]) != Kind.WALL) continue;
                edge = true;
                base.add(new int[] {x + d[0], z + d[1]});
            }
            if (edge) trim.add(new int[] {x, z});
            if (x % 4 == 2 && z % 4 == 2 && at(x, CEILING, z) == Kind.CEILING) set(x, CEILING, z, Kind.LIGHT);
        }
        for (int[] t : trim) set(t[0], FLOOR, t[1], Kind.TRIM);
        for (int[] b : base) set(b[0], FLOOR + 1, b[1], Kind.BASE);
        for (Tag t : tags) set(t.x(), t.y(), t.z(), Kind.TAG);
    }

    /** Carves a room's inside (x0..x1, z0..z1) to air over floor under ceiling; {@code wall} null keeps the shell. */
    private void room(int x0, int z0, int x1, int z1, Kind wall) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, 0, z, Kind.WALL);
            set(x, FLOOR, z, wall == null ? Kind.FLOOR : wall);
            for (int y = FLOOR + 1; y < CEILING; y++) set(x, y, z, wall == null ? Kind.AIR : wall);
            set(x, CEILING, z, wall == null ? Kind.CEILING : wall);
        }
    }

    /** A passage three tall from x0 to x1 along z0..z1, through whatever wall is there, under ceiling. */
    private void door(int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, FLOOR, z, Kind.FLOOR);
            for (int y = FLOOR + 1; y <= FLOOR + 3; y++) set(x, y, z, Kind.AIR);
            set(x, CEILING, z, Kind.CEILING);
        }
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, Kind k) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, k);
    }

    private void set(int x, int y, int z, Kind k) {
        if (x >= 0 && x < X && y >= 0 && y < Y && z >= 0 && z < Z) grid[(y * Z + z) * X + x] = k;
    }

    /** What's at a local position (VOID outside). */
    public Kind at(int x, int y, int z) {
        return x >= 0 && x < X && y >= 0 && y < Y && z >= 0 && z < Z ? grid[(y * Z + z) * X + x] : Kind.VOID;
    }

    /** Whether someone can stand at (x, y, z): their feet and head clear over something solid. */
    public boolean standable(int x, int y, int z) {
        return clear(at(x, y, z)) && clear(at(x, y + 1, z)) && !clear(at(x, y - 1, z)) && at(x, y - 1, z) != Kind.VOID;
    }

    static boolean clear(Kind k) {
        return k == Kind.AIR || k == Kind.TAG;
    }
}
