package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The School (rf158): corridors of lockers under a hum of strip lights, green-dado walls, linoleum worn grey,
 * classrooms off them with their desks in rows facing a chalkboard (sometimes something is written on it),
 * and in some regions a gym two storeys high with a balcony round it. Three storeys.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of middling cells; dead-end cells are the
 * classrooms. Stairs join each storey to the next in every region.
 *
 * <p>The polish pass gives it its own furniture ({@link Tile#SCHOOL_FIXTURE}): pupils' desks with the chair built on in
 * rows, the teacher's desk, a clock over the board and a noticeboard at the back; trophy cases, drinking fountains,
 * noticeboards, clocks and lesson bells along the corridors; hoops in the gyms; and on the ground storey of most regions a
 * canteen, rows of long tables with their benches and a serving counter across one end, under a red and cream check.
 */
public final class SchoolLevel extends GridLevel {
    public static final int CELLS = 8, CELL = 8, MIN_CELL = 6, MAX_CELL = 11, FLOORS = 3, STOREY = 6, HEIGHT = 20;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 6, STAIR_OPEN = 1;
    static final int BALCONY = 2;
    /** The share of regions with a canteen on their ground storey (polish pass). */
    static final double CANTEENS = 0.55;
    /** G8: the share of new-generation regions with an assembly hall on one storey. */
    static final double ASSEMBLY = 0.15;

    public enum Mood {
        /** A school day, but nobody here. */
        DAY(0.15, 0.25, 0.05, 0.05, 20),
        /** After hours: half the strips off. */
        AFTER_HOURS(0.15, 0.25, 0.45, 0.10, 18),
        /** Locked up for the night. */
        NIGHT(0.10, 0.20, 0.85, 0.05, 8);

        final double braid, open, dead, flicker;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.weight = weight;
        }
    }

    /** {@code canteen}: the region's canteen if this storey has it (polish pass). */
    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span gym, Span canteen, Span assembly, int epoch,
                  boolean lair) implements Mazed {}

    public SchoolLevel(long worldSeed) {
        super(worldSeed, "school", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.25;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span gym = gym(rx, rz, epoch, fl);
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        Span canteen = canteen(rx, rz, epoch, floor, fl, gym);
        List<int[]> rooms = new ArrayList<>();
        if (gym != null && gym.covers(floor)) rooms.add(gym.cells());
        if (canteen != null) rooms.add(canteen.cells());
        Span assembly = assembly(rx, rz, epoch, fl, gym);
        if (assembly != null && assembly.covers(floor)) rooms.add(assembly.cells());
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        // Generation step 3: a few crooked runs of cells opened into odd rooms, clear of the big rooms and the stairs.
        crooked(m, rand(rx, rz, epoch, floor, "crooked"), 3, rooms, up, down);
        return new Storey(m[0], m[1], mood, up, down, gym, canteen, assembly, epoch, gym != null && lair(rx, rz, epoch));
    }

    /**
     * Generation G8: the region's assembly hall, now and then (new generation only): four cells by three on one storey, clear
     * of the gym, the ground storey's canteen and the stairs. A stage across one end, a lectern on it, rows of chairs facing
     * it with an aisle up the middle; one chair in the front rows sits turned round, facing the room.
     */
    Span assembly(int rx, int rz, int epoch, Flight[] fl, Span gym) {
        return setPiece(rx, rz, epoch, fl, 4, 3, ASSEMBLY, "assembly", null, lair(rx, rz, epoch), gym, canteen(rx, rz, epoch, 0, fl, gym));
    }

    /**
     * The region's canteen (polish pass), on its ground storey only: three cells by two, a cell in from the border, clear of
     * the gym and of the stairs up and down.
     */
    private Span canteen(int rx, int rz, int epoch, int floor, Flight[] flights, Span gym) {
        if (floor != 0) return null;
        SeededRandom r = rand(rx, rz, epoch, floor, "canteen");
        if (!r.chance(CANTEENS)) return null;
        for (int attempt = 0; attempt < 12; attempt++) {
            int x0 = r.nextInt(1, CELLS - 4), z0 = r.nextInt(1, CELLS - 3);
            boolean clash = gym != null && gym.covers(floor) && x0 < gym.cx1() + 1 && x0 + 4 > gym.cx0() && z0 < gym.cz1() + 1 && z0 + 3 > gym.cz0();
            for (Flight fl : flights) {
                if (fl == null || fl.floor() < floor - 1 || fl.floor() > floor) continue;
                for (int z = z0 - 1; z <= z0 + 2; z++) for (int x = x0 - 1; x <= x0 + 3; x++) if (fl.touches(x, z)) clash = true;
            }
            if (!clash) return new Span(floor, 1, x0, z0, x0 + 3, z0 + 2);
        }
        return null;
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Cache<Storey> cache = new Cache<>(epochs, this::storey);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                for (int f = 0; f < FLOORS; f++) column(cache, f, x, z, out);
                for (int y = base(FLOORS); y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
            }
        }
    }

    private static final int DADO = Tile.of(Tile.SCHOOL_WALL, 1), CREAM = Tile.of(Tile.SCHOOL_WALL, 0);

    /** Whether a cell is a classroom: a dead end, big enough for rows of desks. */
    private boolean classroom(Cache<Storey> cache, int f, int[] ax, int[] az) {
        return ax[2] >= 7 && az[2] >= 7 && ways(cache, f, ax[0], az[0]) == 1;
    }

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Mood mood = st.mood();
        Part part = part(ax, az);
        Span gym = st.gym();
        boolean in = inSpan(gym, f, ax, az, lxc, lzc);
        boolean upper = in && f > gym.floor(), gal = in && gallery(gym, rx, rz, x, z, BALCONY);
        boolean canteen = inSpan(st.canteen(), f, ax, az, lxc, lzc);
        boolean assembly = inSpan(st.assembly(), f, ax, az, lxc, lzc);
        // Cells a flight runs through stay bare: a desk or a locker beside the stairs could shut a gap.
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));
        boolean classroom = !in && !canteen && !assembly && !flightCell && part == Part.INSIDE && classroom(cache, f, ax, az);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        if (downStep < STAIR_OPEN) {
            out.set(x, b, z, upper && !gal ? Tile.AIR : canteen ? Tile.of(Tile.LINOLEUM, 4) : assembly ? Tile.of(Tile.GYM_FLOOR, 0) : floorTile(st, f, x, z, ax, az, in, classroom, gym, rx, rz));
        }
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }

        int wall = solid(cache, st, f, ax, az, part);
        if (wall != 0) {
            int cream = hash(ep, x, z, f, 41) < 0.08 ? Tile.of(Tile.SCHOOL_WALL, 2) : CREAM;
            out.set(x, b + 1, z, DADO);
            out.set(x, b + 2, z, DADO);
            out.set(x, b + 3, z, cream);
            out.set(x, b + 4, z, cream);
            if (wall == 3) {
                for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.AIR);
            } else if (wall == 4) {
                // A chalkboard on a classroom's front wall, facing in: three blocks by two, now and then with the last
                // lesson still on it (polish pass: one piece of writing across the whole board, a section to a block).
                if (hash(ep, ax[0], az[0], f, 45) < 0.3) {
                    int col = ax[1] - ax[2] / 2 + 1;
                    out.set(x, b + 2, z, Tile.of(Tile.CHALKBOARD, Tile.S | (2 + col) << 2));
                    out.set(x, b + 3, z, Tile.of(Tile.CHALKBOARD, Tile.S | (5 + col) << 2));
                } else {
                    out.set(x, b + 2, z, Tile.of(Tile.CHALKBOARD, Tile.S | Tile.BOARD_LOW << 2));
                    out.set(x, b + 3, z, Tile.of(Tile.CHALKBOARD, Tile.S));
                }
            } else if (wall < 0) {
                int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
                out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_SCHOOL));
                out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_SCHOOL));
            } else if (wall == 1 && st.lair() && scoreboard(st.gym(), rx, rz, f, x, z)) {
                // rf291: the lair gym's scoreboard, high on its north wall over the balcony, facing the court.
                out.set(x, b + 2, z, Tile.of(Tile.CHALKBOARD, Tile.S | 4));
                out.set(x, b + 3, z, Tile.of(Tile.CHALKBOARD, Tile.S | 4));
            }
            ceiling(st, in, gal, f, ax, az, b, x, z, out);
            return;
        }
        for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, Tile.AIR);
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.RAILING, railSide));
        if (upper) {
            int edge = galleryEdge(gym, rx, rz, x, z, BALCONY);
            if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.RAILING, edge));
        }
        if (in && !upper && st.lair()) gymFittings(cache, st, f, rx, rz, x, z, b, out);
        else if (in && !upper) hoop(cache, st, f, gym, rx, rz, x, z, b, out);
        if (canteen) {
            canteen(spanLocal(st.canteen(), rx, rz, x, z), b, x, z, plainWall(cache, f, x, z, Tile.N), out);
        } else if (assembly) {
            assembly(spanLocal(st.assembly(), rx, rz, x, z), ep, f, b, x, z, plainWall(cache, f, x, z, Tile.N), out);
        } else if (classroom) {
            classroom(cache, f, ax, az, b, x, z, out);
        } else if (!in && !flightCell && part == Part.INSIDE) {
            corridor(cache, ep, f, ax, az, b, x, z, out);
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

    /**
     * A classroom (polish pass): pupils' desks in rows facing the board (north), an aisle between every two; the teacher's
     * desk at the front, off to one side, facing the class; the clock over the board; two noticeboards on the back wall.
     * The row inside each wall is left clear, so a way in on any side stays open.
     */
    private void classroom(Cache<Storey> cache, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        int u = ax[1], v = az[1], w = ax[2], d = az[2];
        if (u % 2 == 0 && u >= 2 && u <= w - 2 && v % 2 == 0 && v >= 4 && v <= d - 2) {
            out.set(x, b + 1, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.N, Tile.SCH_DESK));
        } else if (v == 2 && u == w - 3) {
            out.set(x, b + 1, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.S, Tile.SCH_TEACHER));
        } else if (v == 1 && u == w / 2 && north(cache, ax[0], az[0], f) == Edge.WALL && wallBehind(cache, f, x, z, Tile.N) >= 1) {
            // Over the board (4) is fine: the clock hangs above it.
            out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.S, Tile.SCH_CLOCK));
        } else if (v == d - 1 && (u == 2 || u == 3) && north(cache, ax[0], az[0] + 1, f) == Edge.WALL && plainWall(cache, f, x, z, Tile.S)) {
            out.set(x, b + 2, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.N, Tile.SCH_NOTICES));
        }
    }

    /**
     * A corridor column against a wall: lockers down the wall, clear of the corners (a corner boxed in by two rows would be a
     * trap). In the polish pass some runs have a trophy case in their middle or a drinking fountain at their head, the walls
     * without lockers a noticeboard; now and then a lesson bell or a clock high up over the middle.
     */
    private void corridor(Cache<Storey> cache, int ep, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        int against = againstWall(cache, f, ax, az);
        // Nothing stands or hangs in front of a door, a doorway or a chalkboard in the wall (the decor audit).
        if (against < 0 || !plainWall(cache, f, x, z, against)) return;
        boolean alongX = against == Tile.N || against == Tile.S;
        int pos = alongX ? ax[1] : az[1], len = alongX ? ax[2] : az[2], mid = len / 2;
        int edgeX = against == Tile.E ? ax[0] + 1 : ax[0], edgeZ = against == Tile.S ? az[0] + 1 : az[0];
        int face = (against + 2) & 3;
        boolean lockers = hash(ep, edgeX, edgeZ, f, against, 46) < 0.7;
        if (lockers && pos >= 3 && pos <= len - 3) {
            double kind = hash(ep, edgeX, edgeZ, f, against, 48);
            if (kind < 0.12 && Math.abs(pos - mid) <= 1) {
                out.set(x, b + 1, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_CASE));
                out.set(x, b + 2, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_CASE_TOP));
            } else if (kind >= 0.12 && kind < 0.27 && pos == 3) {
                out.set(x, b + 1, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_FOUNTAIN));
            } else {
                int colour = (int) (hash(ep, edgeX, edgeZ, f, against, 47) * 4);
                int locker = Tile.of(Tile.LOCKER, face | colour << 2);
                out.set(x, b + 1, z, locker);
                out.set(x, b + 2, z, locker);
            }
        } else if (!lockers && (pos == mid || pos == mid + 1) && pos >= 2 && pos <= len - 2) {
            out.set(x, b + 2, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_NOTICES));
        } else if (!lockers && pos >= 2 && pos <= len - 2) {
            // Generation step 7: a fire alarm, an extinguisher, an evacuation plan, a poster, a light switch.
            int[] fit = wallFitting(hash(ep, x, z, f, 151), hash(ep, x, z, f, 152), 0.1, face, FITTINGS, FITTING_WEIGHTS);
            if (fit != null) out.set(x, b + fit[1], z, fit[0]);
        }
        if (pos == mid && hash(ep, edgeX, edgeZ, f, against, 49) < 0.12) {
            out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_BELL));
        } else if (pos == mid - 2 && pos >= 1 && hash(ep, edgeX, edgeZ, f, against, 50) < 0.1) {
            out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, face, Tile.SCH_CLOCK));
        }
    }

    /**
     * A canteen's furniture (polish pass; {@code l} the column's span-local place): the serving counter across the north
     * end with the kitchen side behind it, the clock on the wall over it, and long tables with their benches in rows down
     * the hall, a gap every seventh block to get between them. Nothing within two blocks of the walls.
     */
    private static void canteen(int[] l, int b, int x, int z, boolean wallNorth, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        if (v == 2 && u >= 2 && u <= w - 3) {
            out.set(x, b + 1, z, Tile.piece(Tile.MALL_FIXTURE, Tile.S, Tile.FIX_COUNTER));
        } else if (v == 0 && u == w / 2 && wallNorth) { // not over a doorway (the decor audit)
            out.set(x, b + 3, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.S, Tile.SCH_CLOCK));
        } else if (v >= 5 && v <= d - 3 && (v - 5) % 3 == 0 && u >= 2 && u <= w - 3 && (u - 2) % 7 != 6) {
            out.set(x, b + 1, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.N, Tile.SCH_LUNCH));
        }
    }

    /**
     * G8: an assembly hall's fit-out ({@code l} the column's span-local place). The stage across the north end, a block up,
     * two rows in from the end wall and two in from each side (so a way along every wall stays open), two steps up its
     * front in the middle, the lectern on it facing the hall; the clock on the end wall over it; rows of chairs from the
     * seventh row back to two short of the south wall, every other row, an aisle two wide up the middle and a gap every
     * seventh seat.
     */
    private void assembly(int[] l, int ep, int f, int b, int x, int z, boolean wallNorth, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3], mid = w / 2;
        boolean side = u >= 2 && u <= w - 3;
        if (side && v >= 1 && v <= 3) {
            out.set(x, b + 1, z, DADO);
            if (v == 2 && u == mid) out.set(x, b + 2, z, Tile.piece(Tile.LIBRARY_FIXTURE, Tile.S, Tile.LIB_LECTERN));
        } else if (v == 4 && (u == mid - 1 || u == mid)) {
            out.set(x, b + 1, z, Tile.of(Tile.SCHOOL_STAIR, Tile.N));
        } else if (v == 0 && u == mid && wallNorth) {
            out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.S, Tile.SCH_CLOCK));
        } else if (side && v >= 7 && v <= d - 3 && (v - 7) % 2 == 0 && u != mid - 1 && u != mid && (u - 2) % 7 != 6) {
            // The one turned round: a seat in the first three rows, the same for everyone who comes in.
            int rows = (d - 3 - 7) / 2 + 1, row = (int) (hash(ep, x - u, z - v, f, 183) * Math.min(3, rows));
            int seat = 2 + (int) (hash(ep, x - u, z - v, f, 184) * (w - 4));
            boolean turned = (v - 7) / 2 == row && u == seat;
            out.set(x, b + 1, z, Tile.of(Tile.CHAIR, turned ? Tile.S : Tile.N));
        }
    }

    /**
     * A gym's hoops (polish pass, not the lair's): one on the middle of each end wall, under the balcony; and caged lamps
     * round its walls under the balcony every four blocks, so the court isn't left in the dark.
     */
    private void hoop(Cache<Storey> cache, Storey st, int f, Span gym, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(gym, rx, rz, x, z);
        int u = l[0], v = l[1], w = l[2], d = l[3];
        int against = u == 0 ? Tile.W : u == w - 1 ? Tile.E : v == 0 ? Tile.N : v == d - 1 ? Tile.S : -1;
        if (against >= 0 && !plainWall(cache, f, x, z, against)) return; // a doorway in the gym's wall
        int along = against == Tile.W || against == Tile.E ? v : u;
        if (against >= 0 && along % 4 == 2 && along != d / 2) {
            int state = lampState(hash(st.epoch(), x, z, f, 14), st.mood().dead * 0.6, st.mood().flicker);
            out.set(x, b + 3, z, Tile.of(Tile.CAGED_LAMP, ((against + 2) & 3) | state << 2));
        }
        if (v != d / 2) return;
        if (u == 0) out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.E, Tile.SCH_HOOP));
        else if (u == w - 1) out.set(x, b + 4, z, Tile.piece(Tile.SCHOOL_FIXTURE, Tile.W, Tile.SCH_HOOP));
    }

    /**
     * Whether the column next to (x, z) towards {@code side} is plain wall on floor {@code f} (not a door, a doorway, a
     * chalkboard or open floor): what a locker, a noticeboard or a lamp needs behind it.
     */
    private static final int[] FITTINGS = {Tile.OFF_ALARM, Tile.OFF_EXTINGUISHER, Tile.OFF_PLAN, Tile.OFF_POSTER, Tile.OFF_SWITCH},
            FITTING_WEIGHTS = {3, 3, 3, 4, 2};

    private boolean plainWall(Cache<Storey> cache, int f, int x, int z, int side) {
        return wallBehind(cache, f, x, z, side) == 1;
    }

    /** The wall-line code ({@link #solid}) of the column next to (x, z) towards {@code side}. */
    private int wallBehind(Cache<Storey> cache, int f, int x, int z, int side) {
        int wx = x + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), wz = z + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0);
        // A wall line in the next region is drawn at its epoch: nothing this region hangs may depend on it.
        if (Math.floorDiv(wx, span()) != Math.floorDiv(x, span()) || Math.floorDiv(wz, span()) != Math.floorDiv(z, span())) return 0;
        int[] ax = locate(true, wx), az = locate(false, wz);
        Storey st = cache.get(Math.floorDiv(wx, span()), Math.floorDiv(wz, span()), f);
        return solid(cache, st, f, ax, az, part(ax, az));
    }

    /** Generation G1: a pillar in a plain corridor cell (not the gym, the canteen, a classroom or by the stairs). */
    private boolean pillar(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az) {
        if (!pillar(st.epoch(), f, ax, az, PILLARS)) return false;
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        if (inSpan(st.gym(), f, ax, az, lxc, lzc) || inSpan(st.canteen(), f, ax, az, lxc, lzc) || inSpan(st.assembly(), f, ax, az, lxc, lzc)) return false;
        if ((st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc))) return false;
        return !classroom(cache, f, ax, az);
    }

    static final double PILLARS = 0.18;

    /**
     * A wall-line column: 0 open, 1 wall, 3 a doorway, 4 a chalkboard, or negative for a door
     * ({@code -1 - (kind | facing << 2)}).
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span gym = st.gym();
            if (gym != null && gym.covers(f) && spanPost(gym, lx, lz)) return 0;
            if (st.canteen() != null && st.canteen().covers(f) && spanPost(st.canteen(), lx, lz)) return 0;
            if (st.assembly() != null && st.assembly().covers(f) && spanPost(st.assembly(), lx, lz)) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return pillar(cache, st, f, ax, az) ? 1 : 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        if (e == Edge.OPEN) return 0;
        if (e == Edge.DOOR) {
            int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
            return pos == d || pos == d + 1 ? 3 : 1;
        }
        // A classroom's north wall carries its board (the middle of the wall).
        if (!alongZ && pos >= 2 && pos <= len - 1 && Math.abs(pos - (len + 1) / 2) <= 1) {
            int[] axc = {cx, 1, ax[2]}, azc = {cz, 1, cellWidth(false, cz)};
            if (classroom(cache, f, axc, azc)) return 4;
        }
        int door = wallDoor(ep, cx, cz, f, alongZ, pos, len, 0.3, 0.03, 0.08);
        return door >= 0 ? -1 - door : 1;
    }

    private int floorTile(Storey st, int f, int x, int z, int[] ax, int[] az, boolean gymFloor, boolean classroom, Span gym, int rx, int rz) {
        int ep = st.epoch();
        if (gymFloor) {
            int[] l = spanLocal(gym, rx, rz, x, z);
            boolean line = l[0] == l[2] / 2 || l[0] == 2 || l[0] == l[2] - 3 || l[1] == 2 || l[1] == l[3] - 3;
            return Tile.of(Tile.GYM_FLOOR, line ? 1 : 0);
        }
        double r = hash(ep, x, z, f, 31);
        if (classroom) return Tile.of(Tile.LINOLEUM, 1);
        boolean band = ax[1] <= 1 || az[1] <= 1 || ax[1] == ax[2] - 1 || az[1] == az[2] - 1;
        if (band) return Tile.of(Tile.LINOLEUM, 3);
        return Tile.of(Tile.LINOLEUM, r < 0.08 ? 2 : 0); // scuffs only on the cream (polish pass: they glared on the border)
    }

    /** The drop ceiling, a strip light every four blocks; the gym's lower storey is open to its roof. */
    private void ceiling(Storey st, boolean in, boolean gal, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        if (in && !st.gym().top(f)) {
            out.set(x, b + 5, z, gal ? Tile.CEILING : Tile.AIR);
            return;
        }
        int t = Tile.CEILING;
        if (ax[1] != 0 && az[1] != 0 && ax[1] % 4 == 2 && az[1] % 4 == 2) {
            int state = lampState(hash(st.epoch(), x, z, f, 13), st.mood().dead, st.mood().flicker);
            t = Tile.of(state == Tile.LAMP_DEAD ? Tile.LIGHT_DEAD : state == Tile.LAMP_FLICKER ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
        }
        out.set(x, b + 5, z, t);
    }

    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 6; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = DADO;
            else if (y == b + 1 + step) t = Tile.of(Tile.SCHOOL_STAIR, facing);
            else if (step < STAIR_OPEN && y == b + 5) t = Tile.CEILING;
            else if (step < STAIR_OPEN && y == b + 6) t = Tile.of(Tile.LINOLEUM, 0);
            out.set(x, y, z, t);
        }
    }

    // ---- the Principal's lair (rf291, Backrooms bosses step 4) ----------------------------------------------

    /** Regions are grouped this many to a side; one of each group is the group's lair region, open at this share of its epochs. */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;
    /** The scoreboard is this many blocks either side of the middle of the gym's north wall. */
    static final int SCOREBOARD_HALF = 2;

    /** Whether a region holds the Principal's lair at an epoch: its gym, always drawn there then. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /**
     * The region's gym (rf158), or null: three cells square, two storeys, clear of the flights. A lair region always has
     * one: the same roll with the chance taken out (a gym that was there anyway stays as it was), and if the flights
     * crowd that one out, the first place it fits on the ground storey from a seeded start.
     */
    Span gym(int rx, int rz, int epoch, Flight[] fl) {
        boolean lair = lair(rx, rz, epoch);
        Span s = span(rx, rz, epoch, fl, 3, 3, 2, lair ? 1 : 0.45, "gym");
        if (s == null && lair) s = lairGym(rx, rz, epoch, fl, 1);
        if (s == null && lair) s = lairGym(rx, rz, epoch, fl, 0);
        if (s == null && lair) s = lairGym(rx, rz, epoch, fl, -1);   // rf658: smaller regions, the border ring too
        return s;
    }

    private Span lairGym(int rx, int rz, int epoch, Flight[] fl, int ring) {
        // ring -1: up against the region's near (west, north) edge as well (rf658), touching nothing; never the far one,
        // whose wall is the next region's.
        int edge = ring < 0 ? 0 : 1, places = CELLS - 3 - edge, start = rand(rx, rz, epoch, 0, "lair gym").nextInt(places * places);
        ring = Math.max(0, ring);
        for (int i = 0; i < places * places; i++) {
            int p = (start + i) % (places * places), x0 = edge + p % places, z0 = edge + p / places;
            boolean clash = false;
            for (Flight f : fl) {
                if (f == null) continue;
                for (int z = z0 - ring; z < z0 + 3 + ring; z++) for (int x = x0 - ring; x < x0 + 3 + ring; x++) clash |= f.touches(x, z);
            }
            if (!clash) return new Span(0, 2, x0, z0, x0 + 3, z0 + 3);
        }
        return null;
    }

    /**
     * The lair's arena: the gym from its court to the roof over the balcony, its wall ring included (so a stage can pull
     * the scoreboard off it).
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        Span g = gym(rx, rz, epoch, flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1));
        if (g == null) return null;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        return new int[] {ox + cx[g.cx0()], base(g.floor()), oz + cz[g.cz0()], ox + cx[g.cx1()], base(g.floor() + 1) + STOREY - 1,
                oz + cz[g.cz1()]};
    }

    /**
     * rf291: the ways onto the lair gym's court, each {x, y, z, side}: the court's column just inside a run of doorway,
     * door or missing wall in its ground storey's wall ring (at feet height; the middle of the run), and the side it
     * faces into the gym. Empty where the region holds no lair. The Principal leaves by one and comes back by another.
     */
    public List<int[]> lairDoors(int rx, int rz, int epoch) {
        List<int[]> out = new ArrayList<>();
        int[] a = lairArena(rx, rz, epoch);
        if (a == null) return out;
        Cache<Storey> cache = new Cache<>((x, z) -> epoch, this::storey);
        int f = cache.get(rx, rz, 0).gym().floor();
        for (int wall : new int[] {Tile.N, Tile.E, Tile.S, Tile.W}) {
            boolean alongX = wall == Tile.N || wall == Tile.S;
            int fixed = wall == Tile.N ? a[2] : wall == Tile.S ? a[5] : wall == Tile.W ? a[0] : a[3];
            int in = wall == Tile.N || wall == Tile.W ? 1 : -1;
            int into = wall == Tile.N ? Tile.S : wall == Tile.S ? Tile.N : wall == Tile.W ? Tile.E : Tile.W;
            int lo = alongX ? a[0] + 1 : a[2] + 1, hi = alongX ? a[3] - 1 : a[5] - 1, run = Integer.MIN_VALUE;
            for (int u = lo; u <= hi + 1; u++) {
                boolean open = u <= hi && passable(cache, f, alongX ? u : fixed, alongX ? fixed : u);
                if (open && run == Integer.MIN_VALUE) run = u;
                if (!open && run != Integer.MIN_VALUE) {
                    int mid = Math.floorDiv(run + u - 1, 2);
                    out.add(new int[] {alongX ? mid : fixed + in, base(f) + 1, alongX ? fixed + in : mid, into});
                    run = Integer.MIN_VALUE;
                }
            }
        }
        return out;
    }

    /** Whether a wall-line column of a storey lets you through at feet height: a doorway, a door, or no wall there. */
    private boolean passable(Cache<Storey> cache, int f, int x, int z) {
        int[] ax = locate(true, x), az = locate(false, z);
        Part part = part(ax, az);
        if (part == Part.INSIDE) return true;
        Storey st = cache.get(Math.floorDiv(x, span()), Math.floorDiv(z, span()), f);
        int wall = solid(cache, st, f, ax, az, part);
        return wall == 0 || wall == 3 || wall < 0;
    }

    /** Whether a way through the wall line is within 2 columns of (x, z) along it ({@code alongX}: the line runs along x). */
    private boolean nearOpening(Cache<Storey> cache, int f, int x, int z, boolean alongX) {
        for (int k = -2; k <= 2; k++) if (passable(cache, f, alongX ? x + k : x, alongX ? z : z + k)) return true;
        return false;
    }

    /** Whether a wall column is one of the lair gym's scoreboard's: the middle of its north wall, on its upper storey. */
    private boolean scoreboard(Span gym, int rx, int rz, int f, int x, int z) {
        if (gym == null || f != gym.floor() + 1) return false;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        if (z != oz + cz[gym.cz0()]) return false;
        int x0 = ox + cx[gym.cx0()], x1 = ox + cx[gym.cx1()];
        return Math.abs(2 * x - (x0 + x1)) <= 2 * SCOREBOARD_HALF;
    }

    /**
     * rf291: the lair gym's fittings on its court: banks of lockers down its west, north and east walls, two rows of
     * bleachers along its south wall (the back row a step up on a block), clear of the corners and of every way in
     * (two columns either side). The stage pulls take them.
     */
    private void gymFittings(Cache<Storey> cache, Storey st, int f, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(st.gym(), rx, rz, x, z);
        int lx = l[0], lz = l[1], w = l[2], d = l[3];
        if (lz >= d - 2 && lx >= 2 && lx <= w - 3) {
            if (nearOpening(cache, f, x, z + d - lz, true)) return;
            int step = Tile.of(Tile.SCHOOL_STAIR, Tile.S);
            if (lz == d - 1) {
                out.set(x, b + 1, z, DADO);
                out.set(x, b + 2, z, step);
            } else {
                out.set(x, b + 1, z, step);
            }
            return;
        }
        int against = -1, along = 0;
        if (lx == 0 && lz >= 2 && lz <= d - 3 && !nearOpening(cache, f, x - 1, z, false)) {
            against = Tile.W;
            along = lz;
        } else if (lx == w - 1 && lz >= 2 && lz <= d - 3 && !nearOpening(cache, f, x + 1, z, false)) {
            against = Tile.E;
            along = lz;
        } else if (lz == 0 && lx >= 2 && lx <= w - 3 && !nearOpening(cache, f, x, z - 1, true)) {
            against = Tile.N;
            along = lx;
        }
        if (against < 0) return;
        int colour = (int) (hash(st.epoch(), against, along / 3, f, 49) * 4);
        int locker = Tile.of(Tile.LOCKER, ((against + 2) & 3) | colour << 2);
        out.set(x, b + 1, z, locker);
        out.set(x, b + 2, z, locker);
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "School: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
