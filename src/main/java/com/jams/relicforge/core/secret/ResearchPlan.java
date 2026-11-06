package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Research Floor's layout (secrets design, "The Research Floor and Containment", S13 A clean lab): one fixed hub,
 * the one place in the building that never shuffles. Plan 3 (the grand floor, 2026-10-31, Jams: "not quite as
 * exciting/grand as it ought to be"):
 * <ul>
 *   <li>South, a double-height <b>lift lobby</b> with a reception desk, columns and two defender docks;</li>
 *   <li>the middle, the <b>atrium</b>: 22 blocks tall under a lit glass roof, a gallery ringing it at the first floor
 *       (two grand stairs up), four hanging light rings, and in the centre the <b>specimen column</b>: a glass jar three
 *       storeys tall, full of water bubbling up from its base, and nothing in it;</li>
 *   <li>north, the <b>concourse</b>: a colonnade 14 tall to the testing wing's blast door (the service lift set into it),
 *       defender docks down both walls;</li>
 *   <li>west, the <b>Records</b> room (specimen tags, aisles of filing cabinets) with the <b>office</b> above it,
 *       panelled, its glass wall looking down over the atrium;</li>
 *   <li>east, the <b>Containment gallery</b>, a tall row of cells behind glass with a catwalk along their fronts;</li>
 *   <li>north-east, through a checkpoint, the <b>Security hall</b>: monitor wall, cover pillars, defender docks, and the
 *       cradle its Head of Security hangs in.</li>
 * </ul>
 * Coordinates are local (0..{@link #X}-1, 0..{@link #Y}-1, 0..{@link #Z}-1); every ground floor is y {@link #FLOOR}, the
 * gallery and office floors y {@link #UPPER}. Pure.
 */
public final class ResearchPlan {
    public static final int X = 112, Y = 27, Z = 96, FLOOR = 1, CEILING = Y - 1;
    /** The gallery's, the catwalk's and the office's floor (people stand at UPPER + 1). */
    public static final int UPPER = 8;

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
        SERVICE_LIFT, SERVICE_LIFT_TOP,
        // --- plan 3, the grand floor --------------------------------------------------------------------------
        /** A quartz column; a lit strip set in a wall; a chiselled frieze band; a coloured inlay in the floor; a lit one. */
        PILLAR, STRIP, FRIEZE, INLAY, GLOW_INLAY, GLOW_RED,
        /** The gallery's and the office's floor; a glass rail along an edge; a step of the grand stairs; under a step. */
        BALCONY, RAIL, STAIRS, SUPPORT,
        /** The glass roof, the beams between its panes, the lights over it. */
        SKY_GLASS, BEAM, ROOF_LIGHT,
        /** The specimen column: its glass, its bubbling base, its plinth, its cap; hanging chains and light rings. */
        COLUMN_GLASS, BUBBLER, PLINTH, CAP, CHAIN, RING_LIGHT,
        /** The blast door's leaves, its seams, hazard stripes (yellow and black). */
        BLAST, SEAM, HAZARD, HAZARD_DARK,
        /** A defender's dock: its pad, the lit back of the alcove. */
        DOCK, DOCK_LIGHT,
        /** The office's panelling. */
        PANEL,
        /** Jams 2026-10-31: the office's furnishing: its rug and the rug's border, bookcases, meeting chairs (backs north,
         *  backs south), a potted plant, a lamp on the desk. */
        RUG, RUG_EDGE, BOOKSHELF, SEAT_N, SEAT_S, PLANT, DESK_LAMP,
        /** The Archive (Jams 2026-10-31): the Lobby's carpet, wallpaper and ceiling tiles, its fluorescent panels (one
         *  flickering). */
        ARCHIVE_FLOOR, ARCHIVE_WALL, ARCHIVE_CEIL, ARCHIVE_LIGHT, ARCHIVE_FLICKER,
        /** The catwalk's grating and its rail. */
        GRATE, BARS,
        /** A shape behind frosted glass; the Hive cell's warm light. */
        SILHOUETTE, HIVE_LIGHT,
        /** Security: its dark floor and walls, a monitor (glass over a lamp), a red monitor, the alarm lamps, the cradle. */
        SEC_FLOOR, SEC_WALL, SCREEN, SCREEN_RED, SCREEN_BACK, ALARM, CRADLE,
        /** Jams 2026-11-02, the building's runes: real awl carvings ({@link #carvings}, core.secret.HouseArrays) in a
         *  wall block (bands, lintels); in a floor (circuits, red while security is roused); in the Security hall's floor
         *  (always red); in a cell's steel frame (its ring, dark once the cell is broken); a hidden plate in a floor. */
        RUNE, RUNE_FLOOR, RUNE_RED, RUNE_RING, RUNE_PLATE,
        /** A House Script sign (secret.HouseSignBlock), its words in {@link #signs}. */
        HOUSE_SIGN,
        /** Jams 2026-11-02, the alien lab (secret.lab.LabRegistry): the House's equipment, each facing the open floor
         *  beside it (a belt runs along its line): a specimen vat (lower, upper), rune lathe, glyph loom, assembly cradle,
         *  conduit junction, lens array, sample rack, console, pressure tank, grinder, hopper chute, conveyor belt. */
        VAT, VAT_TOP, LATHE, LOOM, ASSEMBLER, JUNCTION, LENS, SAMPLES, CONSOLE, TANK, GRINDER, CHUTE, BELT,
        /** Step 2, the maze (core.secret.Maze): raw rock where the House never lined a passage. */
        ROCK,
        /** Step 3 (Jams 2026-11-02): the alloy vault a human room the House kept as an exhibit sits in (never goes raw). */
        VAULT,
        /** Step 4: a production line's power valve (turned, the line winds down for good this shift). */
        LINE_VALVE,
        /** "A working lab" step 1: a branch's mains valve, in the gallery wall under its wing (core.secret.HouseMains). */
        MAIN_VALVE,
        /** "A working lab" step 2: a boiler's fuel hopper, facing into the boiler (secret.FloorMains stocks it). */
        HOPPER,
        /** Step 3: the hopper a production line's finished pieces drop into (facing down, so it keeps them). */
        OUTPUT
    }

    /** What a cell holds. */
    public enum Specimen { HIVE, RESERVOIR, FROSTED }

    /**
     * A cell: its index, its box (x0..x1, z0..z1, inside), what's in it, its valve; its glass front stands at x
     * {@code front}, from the floor up to y {@code top}.
     */
    public record Cell(int index, int x0, int z0, int x1, int z1, Specimen specimen, int[] valve, int front, int top) {}

    /** Where a specimen tag hangs: the block in front of the wall, and the way it faces (0 east, 1 west). */
    public record Tag(int x, int y, int z, int facing) {}

    /**
     * A House Script sign hung in front of a wall: the block it stands in, the way it faces out ({@code face}, 0 north ..
     * 3 west), its kind and words (core.secret.Signage.Kind and Word names), printed text, arrow or verb arg, crossed.
     * A PLACARD names only its verb; its words come from Signage.placardWords.
     */
    public record HouseSign(int x, int y, int z, int face, String kind, String[] words, String text, int arg, boolean crossed) {}

    /**
     * One of the House's carvings: the block, the face it's cut in (Minecraft's 3D data value: 0 down, 1 up, 2 north,
     * 3 south, 4 west, 5 east), what it does, and the cell whose ring it is (-1 for none).
     */
    public record Carving(int x, int y, int z, int face, HouseArrays.Role role, int cell) {}

    /**
     * A cell's writ (Jams 2026-11-02, "hooked into the existing rune awling & writ system"): a writ-language writ the
     * House cut across the floor before the cell's front, x0..x1 by z0..z1 at FLOOR, read on top. It gutters glyph by
     * glyph as the cell's valve is turned and goes dark when the cell breaks.
     */
    public record CellWrit(int cell, int x0, int z0, int x1, int z1) {}

    /**
     * "A working lab" step 3: the writ a production line's machine carries, cut in the catwalk floor beside it (x0..x1,
     * z0..z1 at {@link #FLOOR}); lit while the line runs. {@code kind} is the line's.
     */
    public record MachineWrit(int line, int x0, int z0, int x1, int z1, String kind, int works) {
        /** A production line's writ. */
        public MachineWrit(int line, int x0, int z0, int x1, int z1, String kind) {
            this(line, x0, z0, x1, z1, kind, -1);
        }
    }

    /**
     * "A working lab" step 4 (core.secret.LabWorks): a room machine that isn't a production line. {@code kind} is what it
     * is (the Physics lens array "beam", the Linguistics loom press "press", or a smaller one); {@code box} the room
     * (x0, y0, z0, x1, y1, z1); {@code output} the hopper it drops what it makes into (or null); {@code focus} its heart
     * (the beam's column foot, the press's bed); {@code parts} the blocks its effects play between (lenses, looms,
     * capacitor stacks, vats).
     */
    public record Works(String kind, int[] box, int[] output, int[] focus, List<int[]> parts) {}

    /**
     * A fold (Jams 2026-11-02, step 5, the funky pieces): whoever steps into the box x0..x1, y0..y1, z0..z1 (blocks, feet)
     * going the way (dx, dz) is handed on, as the Archive and the Lobby fold them: their position about (px, pz) turned
     * {@code turns} quarter-turns clockwise and set about (qx, qz), {@code dy} up. With no turn it's seamless.
     */
    public record Fold(int x0, int y0, int z0, int x1, int y1, int z1, int dx, int dz, double px, double pz, double qx, double qz, double dy, int turns) {
        public boolean has(double x, double y, double z) {
            return x >= x0 && x < x1 + 1 && z >= z0 && z < z1 + 1 && y >= y0 && y < y1 + 1;
        }

        /** Whether someone now at (x, y, z), a moment ago at (lx, ly, lz), has just stepped in going its way. */
        public boolean takes(double x, double y, double z, double lx, double ly, double lz) {
            return has(x, y, z) && !has(lx, ly, lz) && (x - lx) * dx + (z - lz) * dz > 0;
        }

        /** Where (x, y, z) is handed on to. */
        public double[] to(double x, double y, double z) {
            double a = x - px, b = z - pz;
            for (int i = 0; i < Math.floorMod(turns, 4); i++) { double t = a; a = -b; b = t; }
            return new double[] {qx + a, y + dy, qz + b};
        }
    }

    /** A way into a wing from the street: its socket, the side of the tile (0 north .. 3 west), its middle along that side. */
    public record Door(int socket, int side, int off) {}

    /** A defender's dock (its feet), the way it faces out ({@code yaw}, degrees as Minecraft's), and which part of the floor. */
    public record Dock(int x, int y, int z, float yaw, String zone) {}

    /**
     * A production line (Jams 2026-11-02, the alien lab step 4): {@code kind} "defender", "rune" or "specimen"; the
     * path its parts ride (local block centres, in order, straight runs); after {@code change} blocks along it a part is
     * finished (it shows its finished look); its power {@code valve}; where a finished defender walks off ({@code end},
     * facing {@code yaw}); and the hall it runs in ({@code box}: x0, y0, z0, x1, y1, z1), where its parts are looked for.
     */
    public record Line(String kind, List<double[]> path, double change, int[] valve, int[] end, float yaw, int[] box) {
        /** How far it is from the path's start to its end, in blocks. */
        public double length() {
            double l = 0;
            for (int i = 1; i < path.size(); i++) l += dist(path.get(i - 1), path.get(i));
            return l;
        }

        /** The point {@code d} blocks along the path (clamped to its ends). */
        public double[] along(double d) {
            double left = Math.max(0, d);
            for (int i = 1; i < path.size(); i++) {
                double[] a = path.get(i - 1), b = path.get(i);
                double l = dist(a, b);
                if (left <= l || i == path.size() - 1) {
                    double t = l == 0 ? 0 : Math.min(1, left / l);
                    return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
                }
                left -= l;
            }
            return path.get(0).clone();
        }

        private static double dist(double[] a, double[] b) {
            return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
        }
    }

    /** The Archive's folds: anyone in a middle aisle north of this z is moved {@link #ARCHIVE_FOLD} south (and one aisle over). */
    /** The Archive's room, local {x0, y0, z0, x1, y1, z1} (its haze, client.secret.ArchiveFog). */
    public static final double[] ARCHIVE_BOX = {4, FLOOR, 46, 28, 8, 77};
    public static final int ARCHIVE_TURN = 62, ARCHIVE_FOLD = 8, ARCHIVE_STACK_END = 70;
    /** Each folding aisle of the Archive: its two x columns and the x shift to the aisle it hands you to. */
    public final List<int[]> archiveFolds = new ArrayList<>();

    private static final Kind[] KINDS = Kind.values();
    private final byte[] grid;
    /** The way a step of the stairs climbs (0 north, 1 east, 2 south, 3 west). */
    private final byte[] dir;
    public final List<Cell> cells = new ArrayList<>();
    public final List<Tag> tags = new ArrayList<>();
    public final List<int[]> cabinets = new ArrayList<>();
    public final List<Dock> docks = new ArrayList<>();
    /** The production lines (step 4 of the alien lab), in the department wings that run one. */
    public final List<Line> lines = new ArrayList<>();
    public final List<HouseSign> signs = new ArrayList<>();
    public final List<Carving> carvings = new ArrayList<>();
    public final List<CellWrit> cellWrits = new ArrayList<>();
    /** Step 3 of "a working lab": each line's machine writ, and the hopper its finished pieces drop into (by line). */
    public final List<MachineWrit> machineWrits = new ArrayList<>();
    public final List<int[]> outputs = new ArrayList<>();
    /** Step 4 of "a working lab": the room machines that aren't production lines. */
    public final List<Works> works = new ArrayList<>();
    /** "A working lab" step 1 (core.secret.HouseMains): each wing's mains valve; the boiler halls' middles (x, y, z). */
    public final List<HouseMains.Valve> mainValves = new ArrayList<>();
    public final List<int[]> boilers = new ArrayList<>();
    /** The lintels' blocks (idx), carved as LINTEL rather than BAND. */
    private final java.util.Set<Integer> lintelAt = new java.util.HashSet<>();
    /** Every doorway cut (x0, z0, x1, z1, floor, top): a carved lintel goes over each. */
    private final List<int[]> openings = new ArrayList<>();
    /** The alarm lamps, lit while security is roused. */
    public final List<int[]> alarms = new ArrayList<>();
    /** The floor's folds (the ring, the bigger-inside stores, the Penrose stairs), and every wing's ways in. */
    public final List<Fold> folds = new ArrayList<>();
    public final List<Door> doors = new ArrayList<>();
    /** Where people arrive (feet), the lift back (lower half), the testing wing door (in front of it, lower middle). */
    public int[] arrival, lift, testing;
    /** The service lift in the blast door (lower half). */
    public int[] serviceLift;
    /** The Ledger boss's chair, behind the office desk, looking out over the atrium. */
    public int[] chair;
    /** The Security hall, inclusive: x0, y0 (its floor), z0, x1, y1 (its ceiling), z1. */
    public int[] hall;
    /** Under the Head of Security's cradle (its feet when it drops). */
    public int[] cradle;
    /** The checkpoint into the Security hall (x0, z0, x1, z1 of its floor): past it, you are where you shouldn't be. */
    public int[] checkpoint;
    /** The specimen column's centre (x, z) and the atrium's box (x0, z0, x1, z1). */
    public int[] column, atrium;
    /** A spot on Containment's catwalk (feet). */
    public int[] catwalk;

    // The rooms' builders work in the first floor's own coordinates (plan 3); a frame moves them into a bigger floor.
    private static final int[] ARRIVAL = {56, FLOOR + 1, 90}, LIFT = {56, FLOOR + 1, Z - 1}, TESTING = {56, FLOOR + 1, 4},
            SERVICE_LIFT = {56, FLOOR + 1, 3}, CHAIR = {23, UPPER + 1, 57}, HALL = {70, FLOOR, 4, 105, 19, 27}, CRADLE = {88, FLOOR + 1, 16},
            CHECKPOINT = {66, 14, 69, 18}, COLUMN = {56, 57}, ATRIUM = {30, 36, 81, 77};

    /** This plan's size (x, z): {@link #X} by {@link #Z} for the first floor, FloorLayout.SIZE square for a laid-out one. */
    public final int xs, zs;
    /** The lowest y it has: 0 for the first floor; the unstable floor's plant storey goes below ({@link #PLANT}). */
    public final int bottom;
    /** The plant storey (the unstable floor's lower storey): its floor's y and its ceiling's. */
    public static final int PLANT = -8, PLANT_CEIL = -1;
    /** The layout it was built from (null for the first floor). */
    public final FloorLayout layout;
    /** Where the builder in hand draws: its own coordinates plus these. */
    private int fx, fy, fz;
    /** The Archive's frame (its fold maths are in the builder's coordinates). */
    private int ax, ay, az;

    // (Before PLAN: building it reads them.)
    private static final String[] COMPASS = {"NORTH", "EAST", "SOUTH", "WEST"};
    private static final String[] DIGITS = {"ZERO", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE"};

    /** The first floor (plan 3, one fixed building), kept for its tests and for worlds that never roll a layout. */
    public static final ResearchPlan FIRST = new ResearchPlan();
    /**
     * The floor this server stands on: the unstable floor rolled from the world's secret (secret.ResearchFloor.plan sets
     * it when the server starts and again at a season turn), the first floor until then.
     */
    public static volatile ResearchPlan PLAN = FIRST;

    private ResearchPlan() {
        xs = X;
        zs = Z;
        bottom = 0;
        layout = null;
        grid = new byte[xs * Y * zs];
        dir = new byte[xs * Y * zs];
        // The shell: one big slab of building, solid; rooms carve out of it (state() leaves the buried walls unset).
        box(0, 0, 0, X - 1, Y - 1, Z - 1, Kind.WALL);
        lobby();
        atrium(true);
        concourse(true);
        records();
        office();
        containment();
        security(true);
        lintels();
        signage();
        arrival = ARRIVAL.clone();
        lift = LIFT.clone();
        testing = TESTING.clone();
        serviceLift = SERVICE_LIFT.clone();
        chair = CHAIR.clone();
        hall = HALL.clone();
        cradle = CRADLE.clone();
        checkpoint = CHECKPOINT.clone();
        column = COLUMN.clone();
        atrium = ATRIUM.clone();
        catwalk = new int[] {89, UPPER + 1, 40};
        finish();
    }

    /** The unstable floor laid out by {@code layout} (step 2: built whole, no re-filing yet). */
    public static ResearchPlan of(FloorLayout layout) {
        return new ResearchPlan(layout);
    }

    private ResearchPlan(FloorLayout l) {
        xs = zs = FloorLayout.SIZE;
        bottom = PLANT - 1;
        layout = l;
        grid = new byte[xs * (Y - bottom) * zs];
        dir = new byte[xs * (Y - bottom) * zs];
        box(0, bottom, 0, xs - 1, Y - 1, zs - 1, Kind.WALL);
        streets();
        ring();
        plant();
        // The Core: the first floor's middle (lobby, atrium, concourse), its column in the middle of the tile.
        int core = FloorLayout.core();
        frame(core + FloorLayout.TILE / 2 - COLUMN[0], 0, core);
        lobby();
        atrium(false);
        concourse(false);
        coreExits();
        coreAlarms();
        coreSigns();
        departures(l);
        model(l);
        arrival = at(ARRIVAL);
        lift = at(LIFT);
        testing = at(TESTING);
        serviceLift = at(SERVICE_LIFT);
        column = new int[] {COLUMN[0] + fx, COLUMN[1] + fz};
        atrium = new int[] {ATRIUM[0] + fx, ATRIUM[1] + fz, ATRIUM[2] + fx, ATRIUM[3] + fz};
        for (FloorLayout.Socket s : l.sockets) {
            List<int[]> ports = List.of();
            switch (s.wing()) {
                case CONTAINMENT -> {
                    centre(s, 83, 29, 110, 79, 0);
                    containment();
                    // The catwalk's bridge used to come off the atrium's gallery: a flight up to it from the hall instead.
                    stairs(84, 86, 59, 65);
                    catwalk = at(new int[] {89, UPPER + 1, 40});
                    cellSigns();
                }
                case SECURITY -> {
                    centre(s, 69, 3, 106, 28, 0);
                    security(false);
                    hall = new int[] {HALL[0] + fx, HALL[1] + fy, HALL[2] + fz, HALL[3] + fx, HALL[4] + fy, HALL[5] + fz};
                    cradle = at(CRADLE);
                    securitySigns();
                }
                case ARCHIVE -> {
                    centre(s, 3, 45, 28, 77, 0);
                    ax = fx;
                    ay = fy;
                    az = fz;
                    records();
                    archiveSigns();
                }
                case OFFICE -> {
                    // Brought down to the ground: its floor was the gallery's.
                    centre(s, 9, 47, 29, 67, FLOOR - UPPER);
                    office();
                    chair = at(CHAIR);
                }
                case DEPARTMENT -> {
                    frame(0, 0, 0);
                    ports = ResearchRooms.wing(this, s);
                }
                case SEALED -> {}
            }
            frame(0, 0, 0);
            // Step 2 of the alien lab: every wing's tile is a maze round what's in it (a sealed one is all maze).
            Maze.build(this, s, ports);
        }
        frame(0, 0, 0);
        lintels();
        finish();
    }

    /** Draws from now on with the builder's (x, y, z) at (x + dx, y + dy, z + dz). */
    private void frame(int dx, int dy, int dz) {
        fx = dx;
        fy = dy;
        fz = dz;
    }

    /** Frames a first-floor box (x0..x1, z0..z1) into the middle of socket {@code s}'s tile, {@code dy} up. */
    private void centre(FloorLayout.Socket s, int x0, int z0, int x1, int z1, int dy) {
        // Step 5 of the alien lab: a re-filed wing's set piece stands somewhere new in its district (by its seed), never
        // closer than a dozen blocks to the tile's edge, so the maze always has room to come at it.
        int sx = FloorLayout.TILE - (x1 - x0 + 1), sz = FloorLayout.TILE - (z1 - z0 + 1);
        int[] o = offset(s.roomSeed(), sx, sz);
        frame(s.x0() + sx / 2 + o[0] - x0, dy, s.z0() + sz / 2 + o[1] - z0);
    }

    /** How far off the middle of its tile a set piece {@code sx} by {@code sz} short of the tile stands, by its seed. */
    static int[] offset(long seed, int sx, int sz) {
        int kx = Math.max(0, Math.min(16, sx / 2 - 12)), kz = Math.max(0, Math.min(16, sz / 2 - 12));
        if (seed == 0) return new int[2];   // (a layout from before the shift moved them)
        return new int[] {(int) Math.floorMod(seed >>> 8, 2L * kx + 1) - kx, (int) Math.floorMod(seed >>> 24, 2L * kz + 1) - kz};
    }

    /** A builder's point in floor coordinates. */
    private int[] at(int[] p) {
        return new int[] {p[0] + fx, p[1] + fy, p[2] + fz};
    }

    // --- the rooms ---------------------------------------------------------------------------------

    private void lobby() {
        room(46, 80, 65, 94, FLOOR, 11);
        set(LIFT[0], LIFT[1], LIFT[2], Kind.LIFT);
        set(LIFT[0], LIFT[1] + 1, LIFT[2], Kind.LIFT_TOP);
        // A frame of strips round the lift, a frieze round the room.
        for (int y = FLOOR + 1; y <= FLOOR + 3; y++) { set(LIFT[0] - 2, y, Z - 1, Kind.STRIP); set(LIFT[0] + 2, y, Z - 1, Kind.STRIP); }
        for (int x = LIFT[0] - 2; x <= LIFT[0] + 2; x++) set(x, FLOOR + 4, Z - 1, Kind.STRIP);
        frieze(46, 80, 65, 94, 9);
        for (int[] c : new int[][] {{49, 84}, {62, 84}, {49, 90}, {62, 90}}) for (int y = FLOOR + 1; y < 11; y++) set(c[0], y, c[1], Kind.PILLAR);
        // The reception desk: a crescent facing whoever steps out of the lift.
        for (int x = 52; x <= 59; x++) set(x, FLOOR + 1, 85, Kind.DESK);
        for (int z = 86; z <= 87; z++) { set(52, FLOOR + 1, z, Kind.DESK); set(59, FLOOR + 1, z, Kind.DESK); }
        for (int z = 80; z <= 94; z++) glow(LIFT[0], z, Kind.GLOW_INLAY);
        for (int[] c : new int[][] {{49, 84}, {62, 84}, {49, 90}, {62, 90}}) set(c[0], 6, c[1], Kind.STRIP);
        // Into the atrium, under the gallery: a wide opening.
        opening(50, 61, 78, 79, FLOOR, FLOOR + 6);
        dock(45, 86, 1, "lobby");
        dock(66, 86, 3, "lobby");
    }

    private void atrium(boolean first) {
        int x0 = ATRIUM[0], z0 = ATRIUM[1], x1 = ATRIUM[2], z1 = ATRIUM[3];
        room(x0, z0, x1, z1, FLOOR, 24);
        // The glass roof over the lights: panes in quartz beams every six.
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, 24, z, (x - x0) % 6 == 5 || (z - z0) % 6 == 5 ? Kind.BEAM : Kind.SKY_GLASS);
            set(x, 25, z, Kind.ROOF_LIGHT);
        }
        // The gallery ringing it, four wide, at the first floor, with a glass rail; columns under its inner edge.
        int g = 4;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            // (Jams 2026-10-31: out to the column line, so the rail stands on it and the columns meet it)
            boolean ring = x <= x0 + g || x >= x1 - g || z <= z0 + g || z >= z1 - g;
            if (ring) set(x, UPPER, z, Kind.BALCONY);
        }
        for (int x = x0 + g; x <= x1 - g; x++) { set(x, UPPER + 1, z0 + g, Kind.RAIL); set(x, UPPER + 1, z1 - g, Kind.RAIL); }
        for (int z = z0 + g; z <= z1 - g; z++) { set(x0 + g, UPPER + 1, z, Kind.RAIL); set(x1 - g, UPPER + 1, z, Kind.RAIL); }
        for (int x = x0 + g; x <= x1 - g; x += 6) for (int y = FLOOR + 1; y < UPPER; y++) { set(x, y, z0 + g, Kind.PILLAR); set(x, y, z1 - g, Kind.PILLAR); }
        for (int z = z0 + g + 6; z <= z1 - g - 6; z += 6) for (int y = FLOOR + 1; y < UPPER; y++) { set(x0 + g, y, z, Kind.PILLAR); set(x1 - g, y, z, Kind.PILLAR); }
        // Two grand stairs up to the north gallery, five wide, either side of the column.
        stairs(40, 44, z0 + g, z0 + g + 6);
        stairs(67, 71, z0 + g, z0 + g + 6);
        // Light strips up the walls over the gallery, quartz pilasters between them.
        for (int x = x0 + 3; x <= x1 - 3; x += 8) for (int y = UPPER + 2; y < 23; y++) { if (x < 49 || x > 62) set(x, y, z0 - 1, Kind.STRIP); set(x, y, z1 + 1, Kind.STRIP); }
        for (int z = z0 + 3; z <= z1 - 3; z += 8) for (int y = UPPER + 2; y < 23; y++) { set(x0 - 1, y, z, Kind.STRIP); set(x1 + 1, y, z, Kind.STRIP); }
        for (int z = z0 + 3; z <= z1 - 3; z += 8) for (int y = FLOOR + 2; y < UPPER - 1; y++) { set(x0 - 1, y, z, Kind.STRIP); set(x1 + 1, y, z, Kind.STRIP); }
        for (int x = x0 + 3; x <= x1 - 3; x += 8) for (int y = FLOOR + 2; y < UPPER - 1; y++) { if (x < 49 || x > 62) set(x, y, z0 - 1, Kind.STRIP); if (x < 49 || x > 62) set(x, y, z1 + 1, Kind.STRIP); }
        for (int x = x0 + 7; x <= x1 - 3; x += 8) for (int y = UPPER + 1; y < 24; y++) { if (x < 49 || x > 62) set(x, y, z0 - 1, Kind.PILLAR); set(x, y, z1 + 1, Kind.PILLAR); }
        for (int z = z0 + 7; z <= z1 - 3; z += 8) for (int y = UPPER + 1; y < 24; y++) { set(x0 - 1, y, z, Kind.PILLAR); set(x1 + 1, y, z, Kind.PILLAR); }
        frieze(x0, z0, x1, z1, 23);
        // The floor: inlaid lines from the column to the four doors, a ring round it.
        int cx = COLUMN[0], cz = COLUMN[1];
        for (int x = x0; x <= x1; x++) glow(x, cz, Kind.GLOW_INLAY);
        for (int z = z0; z <= z1; z++) glow(cx, z, Kind.GLOW_INLAY);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
            if (d >= 8.5 && d < 9.5) glow(x, z, Kind.GLOW_INLAY);
            if (d >= 17.5 && d < 18.3) set(x, FLOOR, z, Kind.INLAY);
            // Under the gallery, lamps in its underside every six, over a lit line round the floor's edge.
            boolean under = x < x0 + g || x > x1 - g || z < z0 + g || z > z1 - g;
            if (under && (x == x0 + g - 1 || x == x1 - g + 1 || z == z0 + g - 1 || z == z1 - g + 1) && (x + z) % 6 == 0) set(x, UPPER, z, Kind.LIGHT);
            if (x == x0 + 1 || x == x1 - 1 || z == z0 + 1 || z == z1 - 1) glow(x, z, Kind.GLOW_INLAY);
        }
        specimenColumn(cx, cz);
        // Four light rings hung on chains.
        for (int[] r : new int[][] {{43, 50}, {69, 50}, {43, 65}, {69, 65}}) ring(r[0], r[1]);
        // The ways out: north to the concourse (and a window over it), west to Records and the office, east to Containment.
        opening(50, 61, z0 - 1, z0 - 1, FLOOR, UPPER - 1);
        for (int x = 50; x <= 61; x++) for (int y = UPPER + 2; y <= 14; y++) set(x, y, z0 - 1, Kind.GLASS);
        opening(28, 29, 58, 61, FLOOR, FLOOR + 3);
        opening(82, 83, 50, 53, FLOOR, FLOOR + 4);
        opening(82, 83, 66, 69, FLOOR, FLOOR + 4);
        if (!first) return;   // (on the unstable floor the catwalk and the office are wings of their own)
        opening(82, 83, 56, 58, UPPER, UPPER + 3);   // onto the catwalk
        opening(29, 29, 56, 58, UPPER, UPPER + 3);   // into the office
    }

    /** The jar in the middle: an octagon of glass three storeys tall, water bubbling up through it, nothing inside. */
    private void specimenColumn(int cx, int cz) {
        for (int x = cx - 5; x <= cx + 5; x++) for (int z = cz - 5; z <= cz + 5; z++) {
            int dx = Math.abs(x - cx), dz = Math.abs(z - cz);
            if (dx + dz > 7) continue;
            boolean inside = dx <= 3 && dz <= 3 && dx + dz <= 5;
            boolean shell = !inside && dx <= 4 && dz <= 4 && dx + dz <= 6;
            boolean plinth = !inside && !shell;
            if (plinth) { set(x, FLOOR + 1, z, (x + z) % 2 == 0 ? Kind.RING_LIGHT : Kind.PLINTH); continue; }
            set(x, FLOOR, z, inside ? Kind.BUBBLER : Kind.PLINTH);
            for (int y = FLOOR + 1; y <= 21; y++) set(x, y, z, inside ? Kind.WATER : y <= FLOOR + 1 ? Kind.PLINTH : Kind.COLUMN_GLASS);
            set(x, 22, z, inside && (dx + dz) % 2 == 0 ? Kind.RING_LIGHT : Kind.CAP);
            if (shell && (dx == 0 || dz == 0 || dx == dz)) for (int y = 23; y < 24; y++) set(x, y, z, Kind.CHAIN);
        }
    }

    private void ring(int cx, int cz) {
        for (int y = 14; y < 24; y++) set(cx, y, cz, Kind.CHAIN);
        for (int x = cx - 2; x <= cx + 2; x++) for (int z = cz - 2; z <= cz + 2; z++) {
            int dx = Math.abs(x - cx), dz = Math.abs(z - cz);
            if (Math.max(dx, dz) == 2 && dx + dz < 4) set(x, 13, z, Kind.RING_LIGHT);
            if (dx == 1 && dz == 1) set(x, 14, z, Kind.CHAIN);
        }
    }

    /** A flight five wide from z {@code zTop} (the gallery's edge) south to {@code zBottom}, climbing north. */
    private void stairs(int xa, int xb, int zTop, int zBottom) {
        for (int i = 0; i <= UPPER - FLOOR - 1; i++) {
            int z = zBottom - i, y = FLOOR + 1 + i;
            for (int x = xa; x <= xb; x++) {
                set(x, y, z, Kind.STAIRS);
                dir[idx(x + fx, y + fy, z + fz)] = 0;
                for (int s = FLOOR + 1; s < y; s++) set(x, s, z, Kind.SUPPORT);
                set(x, UPPER + 1, zTop, Kind.AIR);   // no rail where the stairs come up
                if (y == UPPER) for (int s = UPPER + 1; s <= UPPER + 2; s++) set(x, s, z, Kind.AIR);
            }
        }
        // Glass rails up both sides.
        for (int i = 0; i <= UPPER - FLOOR - 1; i++) {
            int z = zBottom - i, y = FLOOR + 2 + i;
            set(xa - 1, y, z, Kind.RAIL);
            set(xb + 1, y, z, Kind.RAIL);
        }
    }

    private void concourse(boolean first) {
        room(46, 4, 65, 34, FLOOR, 15);
        for (int z = 8; z <= 33; z += 5) for (int y = FLOOR + 1; y < 15; y++) { set(48, y, z, Kind.PILLAR); set(63, y, z, Kind.PILLAR); }
        for (int z = 4; z <= 34; z++) { glow(55, z, Kind.GLOW_INLAY); glow(56, z, Kind.GLOW_INLAY); }
        for (int z = 8; z <= 33; z += 5) for (int x = 47; x <= 64; x++) glow(x, z, Kind.GLOW_INLAY);
        for (int z = 8; z <= 33; z += 5) { set(48, 14, z, Kind.STRIP); set(63, 14, z, Kind.STRIP); set(48, 6, z, Kind.STRIP); set(63, 6, z, Kind.STRIP); }
        for (int z = 10; z <= 30; z += 10) for (int y = FLOOR + 2; y < 14; y++) { set(45, y, z + 3, Kind.STRIP); set(66, y, z + 3, Kind.STRIP); }
        frieze(46, 4, 65, 34, 13);
        // The blast door: ten wide and ten tall in a hazard-striped frame, its seams iron, the service lift a wicket in it.
        for (int x = 50; x <= 61; x++) for (int y = FLOOR + 1; y <= 12; y++) {
            boolean frame = x == 50 || x == 61 || y == 12;
            set(x, y, 3, frame ? ((x + y) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK)
                    : x == 55 || x == 56 || y == 7 ? Kind.SEAM : Kind.TESTING_DOOR);
        }
        set(SERVICE_LIFT[0], SERVICE_LIFT[1], SERVICE_LIFT[2], Kind.SERVICE_LIFT);
        set(SERVICE_LIFT[0], SERVICE_LIFT[1] + 1, SERVICE_LIFT[2], Kind.SERVICE_LIFT_TOP);
        for (int x = 50; x <= 61; x++) for (int z = 4; z <= 5; z++) set(x, FLOOR, z, (x + z) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
        for (int z : new int[] {11, 21, 31}) dock(45, z, 1, "concourse");
        for (int z : new int[] {24, 31}) dock(66, z, 3, "concourse");
        if (!first) return;   // (Security's checkpoint is at its own wing's door on the unstable floor)
        // The checkpoint east into Security: a short hall, a hazard threshold.
        room(66, 14, 69, 18, FLOOR, 7);
        for (int z = 14; z <= 18; z++) { set(68, FLOOR, z, z % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK); set(69, FLOOR, z, z % 2 == 1 ? Kind.HAZARD : Kind.HAZARD_DARK); }
        for (int y = FLOOR + 1; y <= 5; y++) for (int z = 14; z <= 18; z++) if (y == 5 || z == 14 || z == 18) set(66, y, z, Kind.SEAM);
        // Jams 2026-11-02: hidden pressure plates carved across the way in (an awl shows them).
        for (int z = 15; z <= 17; z += 2) set(67, FLOOR, z, Kind.RUNE_PLATE);
    }

    /**
     * The Archive (Jams 2026-10-31: "a non-Euclidean, endless filing room"), where the Records room was: low, carpeted
     * and papered like the Lobby, filing stacks floor to ceiling in long aisles, fluorescent panels over them and dark at
     * the far end. Walk up one of the four middle aisles past {@link #ARCHIVE_TURN} and you're folded back a stretch and
     * one aisle over ({@link #archiveFolds}): the stacks go on, and the way back is always shorter than the way in. The
     * west aisle (the specimen tags) and the east one (the door) are plain.
     */
    private void records() {
        int x0 = 4, z0 = 46, x1 = 27, z1 = 76;
        room(x0, z0, x1, z1, FLOOR, 7);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, FLOOR, z, Kind.ARCHIVE_FLOOR);
            set(x, 7, z, Kind.ARCHIVE_CEIL);
        }
        // Wallpaper on every wall face the room sees (the specimen tags hang on the west wall's).
        for (int y = FLOOR + 1; y < 7; y++) {
            for (int x = x0; x <= x1; x++) { paper(x, y, z0 - 1); paper(x, y, z1 + 1); }
            for (int z = z0; z <= z1; z++) { paper(x0 - 1, y, z); paper(x1 + 1, y, z); }
        }
        for (int z = 48; z <= 74; z += 2) tags.add(new Tag(x0 + fx, FLOOR + 2 + fy, z + fz, 0));
        // The stacks: two cabinets thick, floor to ceiling, from the north wall to the cross aisle at the south end.
        for (int sx = 7; sx <= 23; sx += 4)
            for (int x = sx; x <= sx + 1; x++)
                for (int z = z0; z <= ARCHIVE_STACK_END; z++) {
                    for (int y = FLOOR + 1; y <= 6; y++) set(x, y, z, Kind.CABINET);
                    // Only drawers you can stand at: none down a folding aisle's far stretch, which nobody reaches.
                    boolean folded = (x % 4 == 0 && x < 24 || x % 4 == 3 && x > 7) && z < ARCHIVE_TURN;
                    if ((z - z0) % 3 == 1 && !folded) cabinets.add(new int[] {x + fx, FLOOR + 1 + fy, z + fz});
                }
        // Lights: over the folding aisles every eight, the whole way (so a fold is seamless: the panel you just passed
        // is the one ahead of you again, and the fog hides the far wall); over the plain aisles and the cross aisle,
        // every four.
        for (int ax = 9; ax <= 21; ax += 4)
            for (int z = z0; z <= ARCHIVE_STACK_END; z++)
                if (Math.floorMod(z - ARCHIVE_TURN - 1, ARCHIVE_FOLD) == 0) { set(ax, 7, z, Kind.ARCHIVE_LIGHT); set(ax + 1, 7, z, Kind.ARCHIVE_LIGHT); }
        for (int z = z0 + 2; z <= z1; z += 4) { set(5, 7, z, (z / 4) % 3 == 0 ? Kind.ARCHIVE_FLICKER : Kind.ARCHIVE_LIGHT); set(26, 7, z, Kind.ARCHIVE_LIGHT); }
        for (int x = 8; x <= 24; x += 4) set(x, 7, 74, x == 16 ? Kind.ARCHIVE_FLICKER : Kind.ARCHIVE_LIGHT);
        // The folds: each middle aisle hands you on to the next, east, the last to the first.
        for (int a = 9; a <= 21; a += 4) archiveFolds.add(new int[] {a + fx, a + 1 + fx, a == 21 ? -12 : 4});
    }

    /** Wallpaper on a wall block (only where there's wall). */
    private void paper(int x, int y, int z) {
        if (at(x, y, z) == Kind.WALL) set(x, y, z, Kind.ARCHIVE_WALL);
    }

    private void office() {
        // Over Records, its floor the gallery's height; panelled; its east wall a window onto the atrium.
        room(10, 48, 28, 66, UPPER, 15);
        for (int x = 9; x <= 29; x++) for (int z = 47; z <= 67; z++)
            for (int y = UPPER + 1; y < 15; y++) if (at(x, y, z) == Kind.WALL) set(x, y, z, Kind.PANEL);
        for (int z = 48; z <= 66; z++) for (int y = UPPER + 2; y <= 14; y++) if (at(29, y, z) == Kind.PANEL) set(29, y, z, Kind.GLASS);
        for (int y = UPPER + 1; y <= UPPER + 3; y++) for (int z = 56; z <= 58; z++) set(29, y, z, Kind.AIR);
        // Jams 2026-10-31: furnished. A rug with a border, bookcases along the end walls, the filing cabinets backed
        // against the west wall (their drawers to the room), a meeting table with its chairs, plants by the window, a
        // lamp and a terminal on the desk.
        for (int x = 13; x <= 27; x++) for (int z = 50; z <= 64; z++)
            set(x, UPPER, z, x == 13 || x == 27 || z == 50 || z == 64 ? Kind.RUG_EDGE : Kind.RUG);
        for (int x = 12; x <= 27; x++) for (int y = UPPER + 1; y <= UPPER + 3; y++) {
            if (x == 19 || x == 20) continue;   // a lit panel between the cases
            set(x, y, 48, Kind.BOOKSHELF);
            set(x, y, 66, Kind.BOOKSHELF);
        }
        for (int x = 19; x <= 20; x++) for (int y = UPPER + 1; y <= UPPER + 3; y++) { set(x, y, 47, Kind.STRIP); set(x, y, 67, Kind.STRIP); }
        for (int z = 49; z <= 65; z++) {
            set(10, UPPER + 1, z, Kind.CABINET);
            set(10, UPPER + 2, z, Kind.CABINET);
            if (z % 2 == 1) cabinets.add(new int[] {10 + fx, UPPER + 1 + fy, z + fz});
        }
        for (int x = 15; x <= 19; x++) for (int z = 56; z <= 58; z++) set(x, UPPER + 1, z, Kind.DESK);
        for (int x = 15; x <= 19; x += 2) { set(x, UPPER + 1, 55, Kind.SEAT_N); set(x, UPPER + 1, 59, Kind.SEAT_S); }
        for (int z = 54; z <= 60; z++) set(CHAIR[0] + 1, UPPER + 1, z, Kind.DESK);
        set(CHAIR[0] + 1, UPPER + 2, 55, Kind.DESK_LAMP);
        set(CHAIR[0] + 1, UPPER + 2, 59, Kind.SCREEN);
        set(CHAIR[0], CHAIR[1], CHAIR[2], Kind.CHAIR);
        for (int[] pl : new int[][] {{28, 49}, {28, 54}, {28, 60}, {28, 65}, {12, 49}, {12, 65}}) set(pl[0], UPPER + 1, pl[1], Kind.PLANT);
        set(27, UPPER + 1, 62, Kind.LECTERN);
        // Dark beams across the ceiling between the lights, and a cornice of panelling round it.
        for (int x = 12; x <= 28; x += 4) for (int z = 48; z <= 66; z++) set(x, 15, z, Kind.PANEL);
        for (int x = 10; x <= 28; x++) { set(x, 14, 48, Kind.PANEL); set(x, 14, 66, Kind.PANEL); }
        for (int z = 48; z <= 66; z++) set(10, 14, z, Kind.PANEL);
    }

    private void containment() {
        room(84, 30, 91, 77, FLOOR, 15);
        frieze(84, 30, 91, 77, 14);
        // The catwalk along the cells' fronts at the first floor, its bridge to the atrium's gallery.
        for (int z = 30; z <= 77; z++) for (int x = 88; x <= 91; x++) set(x, UPPER, z, Kind.GRATE);
        for (int z = 56; z <= 58; z++) for (int x = 84; x <= 87; x++) set(x, UPPER, z, Kind.GRATE);
        for (int z = 30; z <= 77; z++) if (z < 55 || z > 59) set(87, UPPER + 1, z, Kind.BARS);
        for (int z = 30; z <= 77; z++) glow(86, z, Kind.GLOW_INLAY);
        for (int z = 33; z <= 75; z += 6) for (int y = FLOOR + 2; y < UPPER - 1; y++) set(83, y, z, Kind.STRIP);
        for (int z = 31; z <= 77; z += 4) set(89, UPPER, z, Kind.LIGHT);
        for (int x = 84; x <= 87; x++) { set(x, UPPER + 1, 55, Kind.BARS); set(x, UPPER + 1, 59, Kind.BARS); }
        Specimen[] what = {Specimen.HIVE, Specimen.RESERVOIR, Specimen.FROSTED, Specimen.FROSTED, Specimen.FROSTED, Specimen.FROSTED};
        int front = 92, top = 12, x0 = 93, x1 = 109;
        for (int i = 0; i < what.length; i++) {
            int z0 = 31 + i * 8, z1 = z0 + 5;
            room(x0, z0, x1, z1, FLOOR, top + 1);
            for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = FLOOR + 1; y <= top + 1; y++) set(front, y, z, Kind.FRAME);
            for (int z = z0; z <= z1; z++) for (int y = FLOOR + 1; y <= top; y++)
                set(front, y, z, what[i] == Specimen.FROSTED ? Kind.FROSTED : Kind.CELL_GLASS);
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
                Kind fl = what[i] == Specimen.HIVE ? Kind.HIVE : what[i] == Specimen.RESERVOIR ? Kind.TANK_FLOOR : Kind.CELL_FLOOR;
                set(x, FLOOR, z, fl);
                if (what[i] == Specimen.RESERVOIR) for (int y = FLOOR + 1; y <= top; y++) set(x, y, z, Kind.WATER);
                boolean lamp = (x - x0) % 4 == 2 && (z - z0) % 3 == 1;
                set(x, top + 1, z, !lamp ? Kind.CEILING : what[i] == Specimen.HIVE ? Kind.HIVE_LIGHT : Kind.LIGHT);
            }
            if (what[i] == Specimen.HIVE) {
                // Chitin grown up the walls inside, one specimen case at the back.
                for (int z = z0; z <= z1; z++) for (int y = FLOOR + 1; y <= top; y++) if ((z * 7 + y * 3) % 5 < 2) set(x1, y, z, Kind.HIVE);
                for (int x = x0 + 4; x <= x1; x++) for (int y = FLOOR + 1; y <= top; y++) if ((x * 5 + y) % 4 == 0) { set(x, y, z0, Kind.HIVE); set(x, y, z1, Kind.HIVE); }
                for (int x = x0 + 9; x <= x1; x++) for (int y = FLOOR + 1; y <= FLOOR + 1 + (x - x0 - 9) / 2; y++) set(x, y, (z0 + z1) / 2 + ((x % 3) - 1), Kind.HIVE);
                set(x1 - 3, FLOOR + 1, (z0 + z1) / 2, Kind.HIVE_SPECIMEN);
            }
            if (what[i] == Specimen.FROSTED) silhouette(i, x0, z0, z1);
            for (int z = z0; z <= z1; z++) set(90, FLOOR, z, (z % 2 == 0) ? Kind.HAZARD : Kind.HAZARD_DARK);
            int[] valve = what[i] == Specimen.FROSTED ? null : new int[] {front - 1, FLOOR + 1, z1};
            if (valve != null) set(valve[0], valve[1], valve[2], Kind.VALVE);
            int[] v = valve == null ? null : at(valve);
            // Jams 2026-11-02: the cell's frame is a ring of carved runes holding it shut (dark once it's broken).
            for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = FLOOR + 1; y <= top + 1; y++) if (at(front, y, z) == Kind.FRAME) set(front, y, z, Kind.RUNE_RING);
            cells.add(new Cell(i, x0 + fx, z0 + fz, x1 + fx, z1 + fz, what[i], v, front + fx, top + fy));
            cellWrits.add(new CellWrit(i, 88 + fx, z0 + fz, 89 + fx, z1 + fz));
        }
        dock(88, 78, 0, "containment");
    }

    /** Something standing behind the frosted glass: a shape for each future cell, never the same. */
    private void silhouette(int i, int x0, int z0, int z1) {
        int x = x0 + 5, zc = (z0 + z1) / 2;
        switch (i % 4) {
            case 2 -> { for (int y = FLOOR + 1; y <= FLOOR + 7; y++) set(x, y, zc, Kind.SILHOUETTE); set(x, FLOOR + 6, zc - 1, Kind.SILHOUETTE); set(x, FLOOR + 6, zc + 1, Kind.SILHOUETTE); }
            case 3 -> { for (int dz = -1; dz <= 1; dz++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) set(x + 1, y, zc + dz, Kind.SILHOUETTE); set(x, FLOOR + 3, zc, Kind.SILHOUETTE); }
            case 0 -> { for (int y = FLOOR + 1; y <= FLOOR + 5; y++) { set(x, y, z0 + 1, Kind.SILHOUETTE); set(x + 2, y, z1 - 1, Kind.SILHOUETTE); } }
            default -> { for (int dz = -1; dz <= 1; dz++) for (int y = FLOOR + 1; y <= FLOOR + 9; y++) if (y > FLOOR + 3 || dz == 0) set(x + 2, y, zc + dz, Kind.SILHOUETTE); }
        }
    }

    private void security(boolean first) {
        int x0 = HALL[0], z0 = HALL[2], x1 = HALL[3], z1 = HALL[5], ceil = HALL[4];
        room(x0, z0, x1, z1, FLOOR, ceil);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, FLOOR, z, Kind.SEC_FLOOR);
            if ((x - x0) % 6 == 3 || (z - z0) % 6 == 3) glow(x, z, Kind.GLOW_RED);
        }
        // Dark walls to the third storey.
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) for (int y = FLOOR + 1; y < ceil; y++)
            if (at(x, y, z) == Kind.WALL && y <= 9) set(x, y, z, Kind.SEC_WALL);
        // The monitor wall on the north side: blue screens, a few red, framed dark.
        for (int x = x0 + 4; x <= x1 - 4; x++) for (int y = 5; y <= 15; y++) {
            boolean screen = (x - x0) % 4 != 3 && (y - 5) % 4 != 3;
            set(x, y, z0 - 1, screen ? ((x * 7 + y * 13) % 11 == 0 ? Kind.SCREEN_RED : Kind.SCREEN) : Kind.SEC_WALL);
            if (screen) set(x, y, z0 - 2, Kind.SCREEN_BACK);
        }
        // Cover: four thick columns, lit up their corners.
        for (int[] c : new int[][] {{78, 9}, {96, 9}, {78, 21}, {96, 21}})
            for (int x = c[0]; x <= c[0] + 1; x++) for (int z = c[1]; z <= c[1] + 1; z++) for (int y = FLOOR + 1; y < ceil; y++)
                set(x, y, z, (y % 5 == 0) ? Kind.STRIP : Kind.SEC_WALL);
        // The cradle hung over the middle.
        int cx = CRADLE[0], cz = CRADLE[2];
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
            int m = Math.max(Math.abs(x - cx), Math.abs(z - cz));
            if (m == 3) set(x, 15, z, Kind.CRADLE);
            if (m == 3 && Math.abs(x - cx) == Math.abs(z - cz)) for (int y = 16; y < ceil; y++) set(x, y, z, Kind.CHAIN);
            if (m <= 1) set(x, ceil - 1, z, Kind.CRADLE);
            double d = Math.hypot(x - cx, z - cz);
            if (d >= 2.5 && d < 3.5) set(x, FLOOR, z, (x + z) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
        }
        set(cx, ceil - 2, cz, Kind.ALARM);
        alarms.add(new int[] {cx + fx, ceil - 2 + fy, cz + fz});
        // Alarm lamps round the walls, in the concourse and the gallery.
        for (int x = x0 + 2; x <= x1 - 2; x += 5) { alarm(x, 11, z1 + 1); }
        for (int z = z0 + 2; z <= z1 - 2; z += 5) { alarm(x0 - 1, 11, z); alarm(x1 + 1, 11, z); }
        if (first) coreAlarms();
        dock(x1 + 1, 9, 3, "security");
        dock(x1 + 1, 16, 3, "security");
        dock(x1 + 1, 23, 3, "security");
        dock(74, z1 + 1, 0, "security");
        dock(80, z1 + 1, 0, "security");
    }

    /** Alarm lamps in the concourse and down the atrium's east wall (the Core's). */
    private void coreAlarms() {
        for (int z = 6; z <= 34; z += 7) { alarm(45, 12, z); alarm(66, 12, z); }
        for (int z = 32; z <= 76; z += 8) alarm(83, 12, z);
    }

    // --- the unstable floor (Jams 2026-11-02, step 2) -------------------------------------------------

    /**
     * The streets between the tiles (the ring round the Core and on out to the corners): five wide, six tall, a rune
     * circuit down the middle, a frieze along them.
     */
    private void streets() {
        // The alien lab, step 2: only the ring round the Core is left of the streets; past it they're rock, crossed at
        // the maze's gates (core.secret.Maze).
        int t = FloorLayout.TILE, w = FloorLayout.STREET, lo = t, hi = 2 * t + 2 * w - 1;
        for (int k = 1; k <= 2; k++) {
            int a = k * t + (k - 1) * w, b = a + w - 1;
            room(a, lo, b, hi, FLOOR, FLOOR + 6);
            room(lo, a, hi, b, FLOOR, FLOOR + 6);
            for (int i = lo; i <= hi; i++) { glow(a + w / 2, i, Kind.GLOW_INLAY); glow(i, a + w / 2, Kind.GLOW_INLAY); }
        }
        for (int k = 1; k <= 2; k++) {
            int a = k * t + (k - 1) * w, b = a + w - 1;
            for (int i = lo; i <= hi; i++) { fr(a - 1, FLOOR + 5, i); fr(b + 1, FLOOR + 5, i); fr(i, FLOOR + 5, a - 1); fr(i, FLOOR + 5, b + 1); }
        }
    }

    /**
     * The ring round the Core is shorter one way (Jams 2026-11-02, step 5): going clockwise, east along the north street
     * into its corner with the east street, you come out of the south-east corner heading south. The east street, and
     * the socket on it, are skipped. Anticlockwise it's the long way round, as it looks.
     */
    private void ring() {
        int a = FloorLayout.TILE, b = 2 * FloorLayout.TILE + FloorLayout.STREET, w = FloorLayout.STREET;
        folds.add(new Fold(b, FLOOR + 1, a, b, FLOOR + 3, a + w - 1, 1, 0, b, a, b + w, b, 0, 1));
    }

    /** The fold from a way into socket {@code from}'s wing to a way into socket {@code to}'s (the lagging door), or null. */
    public Fold doorFold(int from, int to) {
        Door a = null, b = null;
        for (Door d : doors) if (d.socket() == from) for (Door e : doors) if (e.socket() == to && (a == null || e.side() == d.side() && a.side() != b.side())) {
            a = d;
            b = e;
        }
        if (a == null) return null;
        FloorLayout.Socket sa = layout.sockets.get(from), sb = layout.sockets.get(to);
        double[] ma = mouth(sa, a), mb = mouth(sb, b);
        int[] in = INWARD[a.side()];
        int x = (int) Math.floor(ma[0]), z = (int) Math.floor(ma[1]);
        // The first row in from the street, three wide.
        int x0, z0, x1, z1;
        if (in[0] == 0) { x0 = x - 1; x1 = x + 1; z0 = z1 = in[1] > 0 ? z : z - 1; }
        else { z0 = z - 1; z1 = z + 1; x0 = x1 = in[0] > 0 ? x : x - 1; }
        return new Fold(x0, FLOOR + 1, z0, x1, FLOOR + 3, z1, in[0], in[1], ma[0], ma[1], mb[0], mb[1], 0, Math.floorMod(b.side() - a.side(), 4));
    }

    /** Which way is in from each side of a tile. */
    private static final int[][] INWARD = {{0, 1}, {-1, 0}, {0, -1}, {1, 0}};

    /** The middle of a door's mouth on its tile's edge (x, z). */
    private static double[] mouth(FloorLayout.Socket s, Door d) {
        int t = FloorLayout.TILE;
        return switch (d.side()) {
            case 0 -> new double[] {s.x0() + d.off() + 0.5, s.z0()};
            case 1 -> new double[] {s.x0() + t, s.z0() + d.off() + 0.5};
            case 2 -> new double[] {s.x0() + d.off() + 0.5, s.z0() + t};
            default -> new double[] {s.x0(), s.z0() + d.off() + 0.5};
        };
    }

    /** The fold a walker from (lx, ly, lz) to (x, y, z) has just stepped into, or null. */
    public Fold fold(double x, double y, double z, double lx, double ly, double lz) {
        for (Fold f : folds) if (f.takes(x, y, z, lx, ly, lz)) return f;
        return null;
    }

    void foldAt(Fold f) {
        folds.add(f);
    }

    /** A stair step (frame: none) at (x, y, z), climbing {@code way} (0 north .. 3 west). */
    void stepAt(int x, int y, int z, int way) {
        set(x, y, z, Kind.STAIRS);
        if (x >= 0 && x < xs && y >= bottom && y < Y && z >= 0 && z < zs) dir[idx(x, y, z)] = (byte) way;
    }

    /**
     * The plant storey (Jams 2026-11-02, step 3): under the whole floor, pipe galleries under every street (grated,
     * piped along both walls, a lamp every six), a boiler hall under each corner tile off the nearest gallery, and two
     * stairwells down from the ring in the Core's spare corners (north-west off the west street, south-east off the east).
     */
    private void plant() {
        int t = FloorLayout.TILE, w = FloorLayout.STREET, n = FloorLayout.SIZE;
        for (int k = 1; k <= 2; k++) {
            int a = k * t + (k - 1) * w, b = a + w - 1;
            gallery(a, END, b, n - 1 - END, true);
            gallery(END, a, n - 1 - END, b, false);
        }
        // Boiler halls under the corner tiles, each joined to the gallery beside it.
        for (int[] c : new int[][] {{0, 0}, {2, 0}, {0, 2}, {2, 2}}) {
            int x0 = c[0] * (t + w) + 28, z0 = c[1] * (t + w) + 28, x1 = x0 + 39, z1 = z0 + 39;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                set(x, PLANT, z, (x + z) % 7 == 0 ? Kind.HAZARD : Kind.SEC_FLOOR);
                for (int y = PLANT + 1; y < PLANT_CEIL; y++) set(x, y, z, Kind.AIR);
                set(x, PLANT_CEIL, z, (x - x0) % 6 == 3 && (z - z0) % 6 == 3 ? Kind.LIGHT : Kind.CEILING);
            }
            for (int bx = x0 + 5; bx + 3 <= x1 - 4; bx += 10) for (int bz = z0 + 5; bz + 3 <= z1 - 4; bz += 10) {
                if (bx == x0 + 15 && bz == z0 + 15) continue;   // (the boiler stands there)
                for (int x = bx; x <= bx + 3; x++) for (int z = bz; z <= bz + 3; z++) for (int y = PLANT + 1; y < PLANT_CEIL; y++)
                    set(x, y, z, y == PLANT + 3 && (x == bx || z == bz) ? Kind.ALARM : Kind.FRAME);
            }
            boiler((x0 + x1) / 2, (z0 + z1) / 2, c[0] == 0 ? 1 : -1);
            // A hall out to the gallery on the tile's inner side.
            int mz = (z0 + z1) / 2, gx = c[0] == 0 ? t : 2 * t + w - 1;
            for (int x = Math.min(gx, x0); x <= Math.max(gx, x1); x++) for (int z = mz - 1; z <= mz + 1; z++) {
                if (at(x, PLANT + 1, z) != Kind.WALL) continue;
                set(x, PLANT, z, Kind.GRATE);
                for (int y = PLANT + 1; y <= PLANT + 4; y++) set(x, y, z, Kind.AIR);
            }
        }
        int core = FloorLayout.core();
        stairwell(core, core + 20, 1);
        stairwell(core + t - 1, core + t - 20, -1);
    }

    /** How far in from the floor's edge the pipe galleries stop at their bulkheads (the rock past them is the floor's shell). */
    static final int END = 4;

    /**
     * "A working lab" step 2: a boiler hall's boiler, a real Runeworks Kiln in House alloy (a flue five tall walled all
     * round, alloy under it, the keystone on the wall of its foot that faces {@code s} along x, out to the gallery),
     * stood to the ceiling, with a fuel hopper either side and tanks at its corners. ({@link #boilers}: x, y, z, s.)
     */
    private void boiler(int cx, int cz, int s) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            for (int y = PLANT; y < PLANT_CEIL; y++) set(cx + dx, y, cz + dz, Kind.FRAME);
        for (int y = PLANT + 1; y <= PLANT + 5; y++) set(cx, y, cz, Kind.AIR);
        for (int dx : new int[] {-2, 2}) for (int dz : new int[] {-2, 2}) for (int y = PLANT + 1; y <= PLANT + 2; y++) set(cx + dx, y, cz + dz, Kind.TANK);
        set(cx, PLANT + 1, cz - 2, Kind.HOPPER);
        set(cx, PLANT + 1, cz + 2, Kind.HOPPER);
        for (int dz = -1; dz <= 1; dz++) set(cx + 2 * s, PLANT, cz + dz, Kind.HAZARD);
        boilers.add(new int[] {cx, PLANT + 1, cz, s});
    }

    /** A pipe gallery x0..x1 by z0..z1 (along x when {@code alongZ} is false, else along z), sealed at both ends. */
    private void gallery(int x0, int z0, int x1, int z1, boolean alongZ) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = alongZ ? x == x0 || x == x1 : z == z0 || z == z1;
            int along = alongZ ? z : x;
            set(x, PLANT, z, Kind.GRATE);
            for (int y = PLANT + 1; y < PLANT_CEIL; y++) set(x, y, z, Kind.AIR);
            if (edge) { set(x, PLANT_CEIL - 1, z, Kind.FRAME); set(x, PLANT_CEIL - 2, z, Kind.FRAME); }
            boolean mid = alongZ ? x == (x0 + x1) / 2 : z == (z0 + z1) / 2;
            set(x, PLANT_CEIL, z, mid && along % 6 == 0 ? Kind.LIGHT : Kind.CEILING);
        }
        // Bulkheads: the mains run into the shell through a framed seal, striped on the grate before it, lit above.
        int lo = alongZ ? z0 : x0, hi = alongZ ? z1 : x1, c0 = alongZ ? x0 : z0, c1 = alongZ ? x1 : z1, cm = (c0 + c1) / 2;
        for (int end : new int[] {lo - 1, hi + 1}) {
            int in = end < lo ? lo : hi;
            for (int c = c0; c <= c1; c++) {
                for (int y = PLANT; y <= PLANT_CEIL; y++) {
                    boolean rim = c == c0 || c == c1 || y == PLANT || y == PLANT_CEIL || y == PLANT_CEIL - 1;
                    gset(alongZ, c, y, end, rim ? Kind.FRAME : Math.abs(c - cm) <= 1 && y <= PLANT + 3 ? Kind.JUNCTION : Kind.VAULT);
                }
                gset(alongZ, c, PLANT, in, (c + in) % 2 == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
            }
            gset(alongZ, cm, PLANT_CEIL, in, Kind.LIGHT);
        }
    }

    /** Sets (c across, along) in a gallery's own frame. */
    private void gset(boolean alongZ, int c, int y, int along, Kind k) {
        if (alongZ) set(c, y, along, k);
        else set(along, y, c, k);
    }

    /**
     * A stairwell from the street at the tile edge {@code ex} (the street on its outer side; {@code s} 1: the street is
     * west, the stair runs east from it) down to the gallery under that street: a hall in at the ground floor along rows
     * z0..z0+2, a landing, the flight back the other way along rows z0+4..z0+6, and a hall at the bottom out under the street.
     */
    private void stairwell(int ex, int z0, int s) {
        int drop = FLOOR - PLANT;   // nine
        // In from the street: x = ex .. ex + 19*s.
        for (int i = 0; i <= 19; i++) for (int z = z0; z <= z0 + 2; z++) {
            int x = ex + i * s;
            set(x, FLOOR, z, Kind.FLOOR);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(x, y, z, Kind.AIR);
            set(x, FLOOR + 5, z, Kind.CEILING);
        }
        // The landing joins the hall to the flight.
        for (int i = 17; i <= 19; i++) for (int z = z0 + 3; z <= z0 + 6; z++) {
            int x = ex + i * s;
            set(x, FLOOR, z, Kind.FLOOR);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(x, y, z, Kind.AIR);
        }
        // Down the flight, back toward the street: step i stands at FLOOR + 1 - i.
        for (int i = 1; i <= drop; i++) for (int z = z0 + 4; z <= z0 + 6; z++) {
            int x = ex + (17 - i) * s, stand = FLOOR + 1 - i;
            if (i < drop) {
                set(x, stand - 1, z, Kind.STAIRS);
                dir[idx(x + fx, stand - 1 + fy, z + fz)] = (byte) (s > 0 ? 1 : 3);   // climbing back the way it came
            } else set(x, stand - 1, z, Kind.GRATE);
            for (int y = stand; y <= stand + 3 + 1; y++) set(x, y, z, Kind.AIR);
        }
        // Along the bottom, out under the street to its gallery.
        int last = ex + (17 - drop) * s;
        for (int x = Math.min(last, ex - 3 * s); x <= Math.max(last, ex - 3 * s); x++) for (int z = z0 + 4; z <= z0 + 6; z++) {
            if (at(x, PLANT + 1, z) == Kind.AIR) continue;
            set(x, PLANT, z, Kind.GRATE);
            for (int y = PLANT + 1; y <= PLANT + 4; y++) set(x, y, z, Kind.AIR);
        }
    }

    /** The Core's ways out to the ring: the atrium's west door and its two east doors run on as halls to the streets. */
    private void coreExits() {
        int core = FloorLayout.core(), t = FloorLayout.TILE;
        // (builder coordinates: the tile's west edge is core - fx, its east edge core + t - 1 - fx)
        int west = core - fx, east = core + t - 1 - fx;
        corridor(west - FloorLayout.STREET, 27, 58, 61);
        corridor(84, east + FloorLayout.STREET, 50, 53);
        corridor(84, east + FloorLayout.STREET, 66, 69);
    }

    /** A hall x0..x1 by z0..z1 at the ground floor, five tall, through whatever wall is there. */
    private void corridor(int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (at(x, FLOOR + 1, z) != Kind.WALL && at(x, FLOOR + 1, z) != Kind.AIR) continue;
            if (at(x, FLOOR, z) == Kind.WALL) set(x, FLOOR, z, Kind.FLOOR);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) if (at(x, y, z) == Kind.WALL) set(x, y, z, Kind.AIR);
            if (at(x, FLOOR + 5, z) == Kind.WALL) set(x, FLOOR + 5, z, Kind.CEILING);
        }
    }

    /** The Core's signs: its ways out numbered, the lifts' DOOR and DOWN, the lobby's clock and WAIT. */
    private void coreSigns() {
        int y = FLOOR + 3;
        door(1, 49, y, 36, 62, y, 36, 2);
        door(2, 81, y, 49, 81, y, 54, 3);
        door(3, 81, y, 65, 81, y, 70, 3);
        door(4, 30, y, 62, 30, y, 57, 1);
        sign(LIFT[0], FLOOR + 3, LIFT[2] - 1, 0, "WORD", new String[] {"DOOR"}, "", 0, false);
        sign(LIFT[0] - 1, FLOOR + 2, LIFT[2] - 1, 0, "ARROW", new String[] {"DOWN"}, "", 3, false);
        sign(SERVICE_LIFT[0], FLOOR + 3, SERVICE_LIFT[2] + 1, 2, "WORD", new String[] {"DOOR"}, "", 0, false);
        sign(SERVICE_LIFT[0] - 1, FLOOR + 2, SERVICE_LIFT[2] + 1, 2, "ARROW", new String[] {"DOWN"}, "", 3, false);
        sign(46, FLOOR + 4, 92, 1, "CLOCK", new String[] {"NOON", "DUSK", "MIDNIGHT", "DAWN"}, "", 0, false);
        sign(65, y, 92, 3, "PLACARD", new String[] {"WAIT"}, "", 0, false);
    }

    /**
     * What a wing is called in the House's words (the same word on its door's plaque and on the departures board, so
     * it's learnt from where it hangs): {@code [words..., crossed]}.
     */
    static String[] wingWords(FloorLayout.Socket s) {
        return switch (s.wing()) {
            case CONTAINMENT -> new String[] {"NOT", "OPEN"};
            case SECURITY -> new String[] {"NOT", "SLEEP"};
            case ARCHIVE -> new String[] {"LIBRARY"};
            case OFFICE -> new String[] {"KNOCK"};
            case SEALED -> new String[] {"WALL"};
            case DEPARTMENT -> switch (s.department()) {
                case RUNICS -> new String[] {"RING"};
                case LINGUISTICS -> new String[] {"SCHOOL"};
                case ROBOTICS -> new String[] {"BELL"};
                case BIOLOGY -> new String[] {"POOL"};
                case PHYSICS -> new String[] {"SKY"};
                case PLANT -> new String[] {"BOILER"};
            };
        };
    }

    /** The way to socket {@code s} from the Core, as an arrow can point it (a corner: the way along the ring first). */
    private static int wayTo(FloorLayout.Socket s) {
        return switch (s.index()) {
            case 0, 1 -> 0;
            case 2, 3 -> 1;
            case 4, 5 -> 2;
            default -> 3;
        };
    }

    /**
     * The departures board (Jams 2026-11-02, step 4): on the lobby's east wall, a row for each socket, top to bottom:
     * its number, its wing's word, an arrow the way to it. It's rebuilt with the layout at every re-filing. Beside the
     * lift, the floor's number this shift.
     */
    private void departures(FloorLayout l) {
        for (FloorLayout.Socket s : l.sockets) {
            int y = FLOOR + 8 - s.index();
            int n = s.index() + 1;
            sign(65, y, 89, 3, "NUMBER", digits(n), Integer.toString(n), 0, false);
            sign(65, y, 90, 3, "WORD", wingWords(s), "", 0, false);
            sign(65, y, 91, 3, "ARROW", new String[] {COMPASS[wayTo(s)]}, "", 0, false);
        }
        int f = l.floorNumber();
        sign(LIFT[0] + 2, FLOOR + 3, LIFT[2] - 1, 0, "NUMBER", digits(f), Integer.toString(f), 0, false);
    }

    /** The scale model's corner in its survey room (builder coordinates) and its size in blocks (one per {@link #MODEL_SCALE}). */
    public static final int MODEL_X = 74, MODEL_Z = 10, MODEL_SCALE = 25, MODEL = (FloorLayout.SIZE + MODEL_SCALE - 1) / MODEL_SCALE;
    /** The model's corner in floor coordinates (secret.ResearchFloor lights a lamp on it where each player stands). */
    public int[] model;

    /**
     * A scale model of the floor this shift (Jams 2026-11-02, step 4), on a plinth under glass: a block for every
     * {@link #MODEL_SCALE} square, each wing shown by a piece of its own equipment, the streets left low. Jams
     * 2026-11-04: it didn't fit in the lobby, so it has a room of its own, the House's survey room: an octagon cut into
     * the rock beside the concourse, lit from over the model's corners.
     */
    private void model(FloorLayout l) {
        int rx0 = 70, rz0 = 6, rx1 = 90, rz1 = 26, top = FLOOR + 7;
        room(rx0, rz0, rx1, rz1, FLOOR, top);
        // The corners cut off (the House never builds square), a trim band round the walls.
        for (int x = rx0; x <= rx1; x++) for (int z = rz0; z <= rz1; z++) {
            int dx = Math.min(x - rx0, rx1 - x), dz = Math.min(z - rz0, rz1 - z);
            if (dx + dz < 4) for (int y = FLOOR; y <= top; y++) set(x, y, z, Kind.WALL);
        }
        for (int x = rx0 - 1; x <= rx1 + 1; x++) for (int z = rz0 - 1; z <= rz1 + 1; z++) {
            if (atLocal(x, FLOOR + 5, z) != Kind.WALL) continue;
            boolean by = false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) by |= atLocal(x + d[0], FLOOR + 5, z + d[1]) == Kind.AIR;
            if (by) set(x, FLOOR + 5, z, Kind.TRIM);
        }
        // In from the concourse, tall and narrow.
        opening(66, rx0 - 1, 15, 17, FLOOR, FLOOR + 4);
        int x0 = MODEL_X, z0 = MODEL_Z, n = MODEL;
        for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) {
            boolean rim = i < 0 || j < 0 || i == n || j == n;
            set(x0 + i, FLOOR + 1, z0 + j, rim ? Kind.PLINTH : Kind.SUPPORT);
            if (rim) { set(x0 + i, FLOOR + 2, z0 + j, Kind.RAIL); set(x0 + i, FLOOR + 3, z0 + j, Kind.RAIL); }
            if (rim) continue;
            int px = i * MODEL_SCALE + MODEL_SCALE / 2, pz = j * MODEL_SCALE + MODEL_SCALE / 2;
            Kind k = modelKind(l, px, pz);
            if (k != null) set(x0 + i, FLOOR + 2, z0 + j, k);
        }
        for (int[] c : new int[][] {{x0 - 1, z0 - 1}, {x0 + n, z0 - 1}, {x0 - 1, z0 + n}, {x0 + n, z0 + n}}) set(c[0], top, c[1], Kind.LIGHT);
        model = new int[] {x0 + fx, FLOOR + 2 + fy, z0 + fz};
    }

    /** What's at a builder position (this frame's). */
    private Kind atLocal(int x, int y, int z) {
        return at(x + fx, y + fy, z + fz);
    }

    private static Kind modelKind(FloorLayout l, int px, int pz) {
        int pitch = FloorLayout.TILE + FloorLayout.STREET;
        int col = px / pitch, row = pz / pitch;
        if (col > 2 || row > 2 || px % pitch >= FloorLayout.TILE || pz % pitch >= FloorLayout.TILE) return null;   // a street
        if (col == 1 && row == 1) return Kind.PILLAR;
        for (FloorLayout.Socket s : l.sockets) {
            if (s.col() != col || s.row() != row) continue;
            // (each wing by a piece of the House's own: Jams 2026-11-04, the wool and carpet squares didn't fit)
            return switch (s.wing()) {
                case CONTAINMENT -> Kind.COLUMN_GLASS;
                case SECURITY -> Kind.HAZARD;
                case ARCHIVE -> Kind.CABINET;
                case OFFICE -> Kind.CONSOLE;
                case SEALED -> Kind.ROCK;
                case DEPARTMENT -> switch (s.department()) {
                    case RUNICS -> Kind.LATHE;
                    case LINGUISTICS -> Kind.LOOM;
                    case ROBOTICS -> Kind.ASSEMBLER;
                    case BIOLOGY -> Kind.SAMPLES;
                    case PHYSICS -> Kind.LENS;
                    case PLANT -> Kind.TANK;
                };
            };
        }
        return null;
    }

    /** Containment's: each cell numbered over its glass, NOT OPEN by it (frame: the Containment wing's). */
    private void cellSigns() {
        for (Cell c : cells) {
            int n = c.index() + 1;
            sign(c.front() - fx - 1, c.top() - fy + 1, (c.z0() + c.z1()) / 2 - fz, 3, "NUMBER", digits(n), Integer.toString(n), 0, false);
            sign(c.front() - fx - 1, FLOOR + 2, c.z1() - fz + 1, 3, "PLACARD", new String[] {"OPEN"}, "", 0, true);
        }
    }

    private void securitySigns() {
        sign(86, FLOOR + 5, HALL[5], 0, "CLOCK", new String[] {"NOON", "DUSK", "MIDNIGHT", "DAWN"}, "", 0, false);
        sign(HALL[0], FLOOR + 3, 8, 1, "PLACARD", new String[] {"SLEEP"}, "", 0, true);
    }

    private void archiveSigns() {
        sign(27, FLOOR + 3, 56, 3, "PLACARD", new String[] {"BURN"}, "", 0, true);
    }

    /**
     * The maze's way into a docked wing (core.secret.Maze): dug from (sx, sz) that way until it opens into the wing, as
     * {@link #dig} does from a street; the hall (x0, z0, x1, z1) or null.
     */
    int[] digFrom(int sx, int sz, int dx, int dz) {
        int px = dz, pz = dx;
        for (int d = 0; d < FloorLayout.TILE / 2; d++) {
            boolean open = true, wall = true;
            for (int w = -1; w <= 1; w++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) {
                Kind k = at(sx + dx * d + px * w, y, sz + dz * d + pz * w);
                if (!clear(k)) open = false;
                if (!diggable(k)) wall = false;
            }
            if (open && d > 0) {
                int ox = sx + dx * d, oz = sz + dz * d;
                for (Cell c : cells) if (ox >= c.x0() - 1 && ox <= c.x1() + 1 && oz >= c.z0() - 1 && oz <= c.z1() + 1) return null;
                for (int e = 0; e < d; e++) for (int w = -1; w <= 1; w++) {
                    int x = sx + dx * e + px * w, z = sz + dz * e + pz * w;
                    set(x, FLOOR, z, Kind.FLOOR);
                    for (int y = FLOOR + 1; y <= FLOOR + 3; y++) set(x, y, z, Kind.AIR);
                }
                int ex = sx + dx * (d - 1), ez = sz + dz * (d - 1);
                int[] hall = {Math.min(sx, ex) - Math.abs(px), Math.min(sz, ez) - Math.abs(pz), Math.max(sx, ex) + Math.abs(px), Math.max(sz, ez) + Math.abs(pz)};
                openings.add(new int[] {hall[0], hall[1], hall[2], hall[3], FLOOR, FLOOR + 3});
                return hall;
            }
            if (!wall) return null;
        }
        return null;
    }

    /** A maze way dug into a docked wing: Security's first is its checkpoint. */
    void wingDoor(int[] hall, int side, FloorLayout.Socket s) {
        if (s.wing() == FloorLayout.Wing.SECURITY && checkpoint == null) checkpoint(hall, side);
    }

    /** What a wing door may be cut through: wall and what's set in or against it (never cabinets, glass or rooms). */
    private static boolean diggable(Kind k) {
        return k == Kind.WALL || k == Kind.PANEL || k == Kind.BOOKSHELF || k == Kind.STRIP || k == Kind.SEC_WALL || k == Kind.ARCHIVE_WALL
                || k == Kind.FRIEZE || k == Kind.RUNE || k == Kind.PILLAR;
    }

    /** Security's checkpoint: hazard stripes across its door hall, two hidden plates in it. */
    private void checkpoint(int[] h, int side) {
        checkpoint = h.clone();
        for (int x = h[0]; x <= h[2]; x++) for (int z = h[1]; z <= h[3]; z++) {
            int along = side % 2 == 0 ? z : x;
            set(x, FLOOR, z, Math.floorMod(along + x + z, 2) == 0 ? Kind.HAZARD : Kind.HAZARD_DARK);
        }
        int mx = (h[0] + h[2]) / 2, mz = (h[1] + h[3]) / 2;
        if (side % 2 == 0) { set(mx - 1, FLOOR, mz, Kind.RUNE_PLATE); set(mx + 1, FLOOR, mz, Kind.RUNE_PLATE); }
        else { set(mx, FLOOR, mz - 1, Kind.RUNE_PLATE); set(mx, FLOOR, mz + 1, Kind.RUNE_PLATE); }
    }

    /** The wing's number by its door, on the street side: its socket's, in House numerals. */
    private void plaque(FloorLayout.Socket s, int side, int off) {
        int t = FloorLayout.TILE, n = s.index() + 1;
        doors.add(new Door(s.index(), side, off));
        // The block in the street just outside the tile's edge, beside the door; it faces out into the street.
        int x, z, face;
        switch (side) {
            case 0 -> { x = s.x0() + off + 2; z = s.z0() - 1; face = 0; }
            case 1 -> { x = s.x0() + t; z = s.z0() + off + 2; face = 1; }
            case 2 -> { x = s.x0() + off - 2; z = s.z0() + t; face = 2; }
            default -> { x = s.x0() - 1; z = s.z0() + off - 2; face = 3; }
        }
        sign(x, FLOOR + 3, z, face, "NUMBER", digits(n), Integer.toString(n), 0, false);
        // Its word over it (the same as on the departures board).
        sign(x, FLOOR + 4, z, face, "WORD", wingWords(s), "", 0, false);
    }

    // (package-private: ResearchRooms builds department wings through these)
    void roomAt(int x0, int z0, int x1, int z1, int floor, int ceil) {
        room(x0, z0, x1, z1, floor, ceil);
    }

    void openingAt(int x0, int x1, int z0, int z1, int floor, int top) {
        opening(x0, x1, z0, z1, floor, top);
    }

    void lineAt(Line l) {
        lines.add(l);
    }

    /** Step 3: the line just laid drops its pieces into the hopper at {@code output}, its writ in the catwalk floor x0..x1, z0..z1. */
    void machineAt(int[] output, int x0, int z0, int x1, int z1) {
        int i = lines.size() - 1;
        set(output[0], output[1], output[2], Kind.OUTPUT);
        while (outputs.size() < i) outputs.add(null);
        outputs.add(output);
        machineWrits.add(new MachineWrit(i, Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1), lines.get(i).kind()));
    }

    /** Step 4: a room machine, its writ in the floor x0..x1, z0..z1; its output hopper (if any) laid here. */
    void worksAt(Works w, int x0, int z0, int x1, int z1) {
        if (w.output() != null) set(w.output()[0], w.output()[1], w.output()[2], Kind.OUTPUT);
        works.add(w);
        machineWrits.add(new MachineWrit(-1, Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1), w.kind(), works.size() - 1));
    }

    void dockAt(int wx, int wz, int face, String zone) {
        dock(wx, wz, face, zone);
    }

    void glowAt(int x, int z, Kind k) {
        glow(x, z, k);
    }

    void signAt(int x, int y, int z, int face, String kind, String[] words, String text, int arg, boolean crossed) {
        sign(x, y, z, face, kind, words, text, arg, crossed);
    }

    void friezeAt(int x0, int z0, int x1, int z1, int y) {
        frieze(x0, z0, x1, z1, y);
    }

    void plaqueAt(FloorLayout.Socket s, int side, int off) {
        plaque(s, side, off);
    }

    /** A lit line in the floor: coloured glass over a lamp set in the slab beneath. */
    private void glow(int x, int z, Kind k) {
        Kind was = at(x, FLOOR, z);
        if (was != Kind.FLOOR && was != Kind.INLAY && was != Kind.SEC_FLOOR && was != Kind.RUNE_FLOOR && was != Kind.RUNE_RED && was != Kind.ROCK) return;
        if (at(x, FLOOR + 1, z) != Kind.AIR) return;
        // Jams 2026-11-02: the lit lines are rune circuits now, carved and lit from inside.
        set(x, FLOOR, z, k == Kind.GLOW_RED ? Kind.RUNE_RED : Kind.RUNE_FLOOR);
    }

    private void alarm(int x, int y, int z) {
        set(x, y, z, Kind.ALARM);
        alarms.add(new int[] {x + fx, y + fy, z + fz});
    }

    /**
     * A dock let into the wall at ({@code wx}, {@code wz}): a lit alcove three wide, two deep and four tall, facing
     * {@code face} (0 north .. 3 west) into the room. The defender stands at the alcove's front.
     */
    private void dock(int wx, int wz, int face, String zone) {
        int ix = face == 1 ? -1 : face == 3 ? 1 : 0, iz = face == 0 ? 1 : face == 2 ? -1 : 0;   // into the wall
        int sx = iz != 0 ? 1 : 0, sz = ix != 0 ? 1 : 0;   // along it
        for (int d = 0; d <= 1; d++) for (int s = -1; s <= 1; s++) {
            int x = wx + ix * d + sx * s, z = wz + iz * d + sz * s;
            set(x, FLOOR, z, Kind.DOCK);
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(x, y, z, Kind.AIR);
            set(x, FLOOR + 5, z, Kind.DOCK_LIGHT);
            int bx = wx + ix * 2 + sx * s, bz = wz + iz * 2 + sz * s;
            for (int y = FLOOR + 1; y <= FLOOR + 4; y++) set(bx, y, bz, s == 0 ? Kind.DOCK_LIGHT : Kind.SEAM);
        }
        float yaw = switch (face) { case 0 -> 180f; case 1 -> 270f; case 2 -> 0f; default -> 90f; };
        docks.add(new Dock(wx + ix + fx, FLOOR + 1 + fy, wz + iz + fz, yaw, zone));
    }

    // --- runes and House Script (Jams 2026-11-02) ---------------------------------------------------

    /** A carved lintel over every doorway: the row of wall over its top, where there's wall. */
    private void lintels() {
        for (int[] o : openings) for (int x = o[0]; x <= o[2]; x++) for (int z = o[1]; z <= o[3]; z++) {
            Kind k = at(x, o[5] + 1, z);
            if (k == Kind.WALL || k == Kind.FRIEZE || k == Kind.SEC_WALL || k == Kind.PANEL || k == Kind.ARCHIVE_WALL) {
                set(x, o[5] + 1, z, Kind.RUNE);
                lintelAt.add(idx(x, o[5] + 1, z));
            }
        }
    }

    /**
     * The floor's signs, in the House's own script beside what anyone can read (the Backrooms' Rosetta signage):
     * each way out of the atrium numbered, an arrow to its door; the lifts' DOOR and DOWN; the cells numbered over their
     * glass, NOT OPEN by each; clocks in the lobby and the Security hall; placards (WAIT in the lobby, no burning in the
     * Archive, no sleeping in Security).
     */
    private void signage() {
        int y = FLOOR + 3;
        door(1, 49, y, 36, 62, y, 36, 2);   // north, the concourse and the testing wing
        door(2, 81, y, 49, 81, y, 54, 3);   // east, Containment
        door(2, 81, y, 65, 81, y, 70, 3);
        door(3, 65, y, 13, 65, y, 19, 3);   // the checkpoint into Security, from the concourse
        door(4, 30, y, 62, 30, y, 57, 1);   // west, the Archive
        sign(LIFT[0], FLOOR + 3, LIFT[2] - 1, 0, "WORD", new String[] {"DOOR"}, "", 0, false);
        sign(LIFT[0] - 1, FLOOR + 2, LIFT[2] - 1, 0, "ARROW", new String[] {"DOWN"}, "", 3, false);
        sign(SERVICE_LIFT[0], FLOOR + 3, SERVICE_LIFT[2] + 1, 2, "WORD", new String[] {"DOOR"}, "", 0, false);
        sign(SERVICE_LIFT[0] - 1, FLOOR + 2, SERVICE_LIFT[2] + 1, 2, "ARROW", new String[] {"DOWN"}, "", 3, false);
        for (Cell c : cells) {
            int n = c.index() + 1;
            sign(c.front() - 1, c.top() + 1, (c.z0() + c.z1()) / 2, 3, "NUMBER", digits(n), Integer.toString(n), 0, false);
            sign(c.front() - 1, FLOOR + 2, c.z1() + 1, 3, "PLACARD", new String[] {"OPEN"}, "", 0, true);
        }
        // Withheld Index V7's tell: by Containment's door, how many cells the House has on file, one more than you can
        // count (Cell Zero, not on the plan).
        int filedCells = cells.size() + 1, had = signs.size();
        for (int[] at : new int[][] {{81, y + 1, 49}, {81, y + 1, 54}, {81, y, 47}, {81, y, 56}, {81, y, 46}, {81, y, 57}}) {
            sign(at[0], at[1], at[2], 3, "NUMBER", digits(filedCells), Integer.toString(filedCells), 0, false);
            if (signs.size() > had) break;
        }
        sign(46, FLOOR + 4, 92, 1, "CLOCK", new String[] {"NOON", "DUSK", "MIDNIGHT", "DAWN"}, "", 0, false);
        sign(86, FLOOR + 5, HALL[5], 0, "CLOCK", new String[] {"NOON", "DUSK", "MIDNIGHT", "DAWN"}, "", 0, false);
        sign(65, y, 92, 3, "PLACARD", new String[] {"WAIT"}, "", 0, false);
        sign(27, y, 56, 3, "PLACARD", new String[] {"BURN"}, "", 0, true);
        sign(HALL[0], y, 8, 1, "PLACARD", new String[] {"SLEEP"}, "", 0, true);
    }

    /**
     * A way out numbered {@code n}: its number on the viewer's left of the door, on the right an arrow pointing back
     * at it, both facing {@code face}.
     */
    private void door(int n, int lx, int ly, int lz, int rx, int ry, int rz, int face) {
        sign(lx, ly, lz, face, "NUMBER", digits(n), Integer.toString(n), 0, false);
        // Pointing left as the viewer sees it: anticlockwise of where they look (the sign faces them).
        sign(rx, ry, rz, face, "ARROW", new String[] {COMPASS[(face + 1) % 4]}, "", 0, false);
    }


    private static String[] digits(int n) {
        String s = Integer.toString(n);
        String[] w = new String[s.length()];
        for (int i = 0; i < w.length; i++) w[i] = DIGITS[s.charAt(i) - '0'];
        return w;
    }

    /** Hangs a sign where there's air for it (and a wall behind it), else none. */
    private void sign(int x, int y, int z, int face, String kind, String[] words, String text, int arg, boolean crossed) {
        int bx = x - (face == 1 ? 1 : face == 3 ? -1 : 0), bz = z - (face == 2 ? 1 : face == 0 ? -1 : 0);
        if (at(x, y, z) != Kind.AIR || clear(at(bx, y, bz)) || at(bx, y, bz) == Kind.VOID) return;
        set(x, y, z, Kind.HOUSE_SIGN);
        signs.add(new HouseSign(x + fx, y + fy, z + fz, face, kind, words, text, arg, crossed));
    }

    // --- finishing ---------------------------------------------------------------------------------

    /** Trim round the floors, a baseboard along the walls, lights in every flat ceiling every four blocks. */
    private void finish() {
        List<int[]> trim = new ArrayList<>(), base = new ArrayList<>();
        for (int x = 0; x < xs; x++) for (int z = 0; z < zs; z++) {
            if (at(x, FLOOR, z) == Kind.FLOOR && at(x, FLOOR + 1, z) == Kind.AIR) {
                boolean edge = false;
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    if (at(x + d[0], FLOOR + 1, z + d[1]) != Kind.WALL) continue;
                    edge = true;
                    base.add(new int[] {x + d[0], FLOOR + 1, z + d[1]});
                }
                if (edge) trim.add(new int[] {x, z});
            }
            for (int y = 2; y < Y - 1; y++)
                if (at(x, y, z) == Kind.CEILING && at(x, y - 1, z) == Kind.AIR && x % 4 == 2 && z % 4 == 2) set(x, y, z, Kind.LIGHT);
        }
        for (int[] t : trim) set(t[0], FLOOR, t[1], Kind.TRIM);
        for (int[] b : base) set(b[0], b[1], b[2], Kind.BASE);
        for (Tag t : tags) set(t.x(), t.y(), t.z(), Kind.TAG);
        carve();
        if (layout != null) HouseMains.lay(this);
    }

    /** Where the House's carvings go: every rune block, cut on the face the room sees (floors on top). */
    private void carve() {
        for (int y = 0; y < Y; y++) for (int z = 0; z < zs; z++) for (int x = 0; x < xs; x++) {
            Kind k = at(x, y, z);
            switch (k) {
                case RUNE_FLOOR, RUNE_RED -> {
                    // A circuit is a dotted line: every other block carved, so it reads as a run of words.
                    if (Math.floorMod(x + z, 2) == 0 && clear(at(x, y + 1, z))) carvings.add(new Carving(x, y, z, 1, HouseArrays.Role.CIRCUIT, -1));
                }
                case RUNE_PLATE -> carvings.add(new Carving(x, y, z, 1, HouseArrays.Role.PLATE, -1));
                case RUNE -> {
                    int f = openFace(x, y, z);
                    if (f >= 0) carvings.add(new Carving(x, y, z, f, lintelAt.contains(idx(x, y, z)) ? HouseArrays.Role.LINTEL : HouseArrays.Role.BAND, -1));
                }
                case RUNE_RING -> {
                    int f = openFace(x, y, z), cell = -1;
                    for (Cell c : cells) if (x == c.front() && z >= c.z0() - 1 && z <= c.z1() + 1) cell = c.index();
                    if (f >= 0) carvings.add(new Carving(x, y, z, f, HouseArrays.Role.RING, cell));
                }
                default -> {}
            }
        }
    }

    /** The face of a block that looks onto open floor (sides first, then underneath, then on top), or -1. */
    private int openFace(int x, int y, int z) {
        int[][] d = {{0, 0, -1, 2}, {0, 0, 1, 3}, {-1, 0, 0, 4}, {1, 0, 0, 5}, {0, -1, 0, 0}, {0, 1, 0, 1}};
        for (int[] e : d) if (at(x + e[0], y + e[1], z + e[2]) == Kind.AIR) return e[3];
        return -1;
    }

    /** A chiselled band at height {@code y} round a room's walls. */
    private void frieze(int x0, int z0, int x1, int z1, int y) {
        for (int x = x0; x <= x1; x++) { fr(x, y, z0 - 1); fr(x, y, z1 + 1); }
        for (int z = z0; z <= z1; z++) { fr(x0 - 1, y, z); fr(x1 + 1, y, z); }
    }

    private void fr(int x, int y, int z) {
        // A band of chiselled quartz with a rune cut in every third block.
        if (at(x, y, z) == Kind.WALL) set(x, y, z, Math.floorMod(x + z, 3) == 0 ? Kind.RUNE : Kind.FRIEZE);
    }

    /** Carves a room's inside (x0..x1, z0..z1): floor at {@code floor}, air over it, ceiling at {@code ceil}. */
    private void room(int x0, int z0, int x1, int z1, int floor, int ceil) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            set(x, floor, z, Kind.FLOOR);
            if (floor > FLOOR) set(x, floor, z, Kind.BALCONY);
            for (int y = floor + 1; y < ceil; y++) set(x, y, z, Kind.AIR);
            set(x, ceil, z, Kind.CEILING);
        }
    }

    /** A passage through whatever wall is there, x0..x1 by z0..z1, from the floor at {@code floor} up to {@code top}. */
    private void opening(int x0, int x1, int z0, int z1, int floor, int top) {
        openings.add(new int[] {x0 + fx, z0 + fz, x1 + fx, z1 + fz, floor + fy, top + fy});
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (at(x, floor, z) == Kind.WALL || at(x, floor, z) == Kind.FRIEZE) set(x, floor, z, floor > FLOOR ? Kind.BALCONY : Kind.FLOOR);
            for (int y = floor + 1; y <= top; y++) set(x, y, z, Kind.AIR);
        }
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, Kind k) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, k);
    }

    private int idx(int x, int y, int z) {
        return ((y - bottom) * zs + z) * xs + x;
    }

    void set(int x, int y, int z, Kind k) {
        // A lit strip goes on a wall or a column, never across a doorway already cut (Jams 2026-10-31).
        if (k == Kind.STRIP && at(x, y, z) == Kind.AIR) return;
        x += fx;
        y += fy;
        z += fz;
        if (x >= 0 && x < xs && y >= bottom && y < Y && z >= 0 && z < zs) grid[idx(x, y, z)] = (byte) k.ordinal();
    }

    /**
     * The Archive's fold at a plan-local position, as {dx, dz}, or null: in a folding aisle, on its floor, north of
     * {@link #ARCHIVE_TURN}.
     */
    public int[] archiveFold(double x, double y, double z) {
        z -= az;
        y -= ay;
        if (z >= ARCHIVE_TURN || z < 46 || y < FLOOR + 1 || y >= 7) return null;
        for (int[] f : archiveFolds) if (x >= f[0] && x < f[1] + 1) return new int[] {f[2], ARCHIVE_FOLD};
        return null;
    }

    /** What's at a local position (VOID outside). */
    public Kind at(int x, int y, int z) {
        x += fx;
        y += fy;
        z += fz;
        return x >= 0 && x < xs && y >= bottom && y < Y && z >= 0 && z < zs ? KINDS[grid[idx(x, y, z)]] : Kind.VOID;
    }

    /** The way a step of the stairs at (x, y, z) climbs: 0 north, 1 east, 2 south, 3 west. */
    public int dir(int x, int y, int z) {
        return x >= 0 && x < xs && y >= bottom && y < Y && z >= 0 && z < zs ? dir[idx(x, y, z)] : 0;
    }

    /** Whether a block is wall nobody can see: every block round it is wall (or outside). Builders leave those unset. */
    public boolean buried(int x, int y, int z) {
        Kind k = at(x, y, z);
        if (k != Kind.WALL) return false;
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
            Kind n = at(x + d[0], y + d[1], z + d[2]);
            if (n != Kind.WALL && n != Kind.VOID && !solidDecor(n)) return false;
        }
        return true;
    }

    /** Wall-set solids that never face a room themselves unless something round them does (strips, screens' lamps). */
    private static boolean solidDecor(Kind k) {
        return k == Kind.SCREEN_BACK || k == Kind.ROOF_LIGHT;
    }

    /** Whether someone can stand at (x, y, z): their feet and head clear over something solid. */
    public boolean standable(int x, int y, int z) {
        Kind below = at(x, y - 1, z);
        return clear(at(x, y, z)) && clear(at(x, y + 1, z)) && !clear(below) && below != Kind.VOID && below != Kind.WATER
                && below != Kind.RAIL && below != Kind.BARS && below != Kind.CHAIN;
    }

    static boolean clear(Kind k) {
        return k == Kind.AIR || k == Kind.TAG || k == Kind.HOUSE_SIGN;
    }
}
