package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The School (rf156): corridors of lockers under a hum of strip lights, green-dado walls, linoleum worn grey,
 * classrooms off them with their desks in rows facing a chalkboard (sometimes something is written on it),
 * and in some regions a gym two storeys high with a balcony round it. Three storeys.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of middling cells; dead-end cells are the
 * classrooms. Stairs join each storey to the next in every region.
 */
public final class SchoolLevel extends GridLevel {
    public static final int CELLS = 9, CELL = 8, MIN_CELL = 6, MAX_CELL = 11, FLOORS = 3, STOREY = 6, HEIGHT = 20;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 6, STAIR_OPEN = 1;
    static final int BALCONY = 2;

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

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span gym, int epoch) implements Mazed {}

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
        Span gym = span(rx, rz, epoch, fl, 3, 3, 2, 0.45, "gym");
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = gym != null && gym.covers(floor) ? List.of(gym.cells()) : List.of();
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, gym, epoch);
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
        // Cells a flight runs through stay bare: a desk or a locker beside the stairs could shut a gap.
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));
        boolean classroom = !in && !flightCell && part == Part.INSIDE && classroom(cache, f, ax, az);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        if (downStep < STAIR_OPEN) out.set(x, b, z, upper && !gal ? Tile.AIR : floorTile(st, f, x, z, ax, az, in, classroom, gym, rx, rz));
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
                // A chalkboard on a classroom's front wall, facing in.
                int written = hash(ep, x, z, f, 45) < 0.3 ? 4 : 0;
                out.set(x, b + 2, z, Tile.of(Tile.CHALKBOARD, Tile.S | written));
                out.set(x, b + 3, z, Tile.of(Tile.CHALKBOARD, Tile.S | written));
            } else if (wall < 0) {
                int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
                out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_SCHOOL));
                out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_SCHOOL));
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
        if (classroom) {
            // Rows of desks facing the board (north), a chair behind each; aisles between.
            int u = ax[1], v = az[1];
            if (u % 3 == 2 && u <= ax[2] - 2 && v % 3 == 2 && v + 1 <= az[2] - 2) {
                out.set(x, b + 1, z, Tile.of(Tile.DESK, Tile.N));
            } else if (u % 3 == 2 && u <= ax[2] - 2 && v % 3 == 0 && v >= 3 && v <= az[2] - 2) {
                out.set(x, b + 1, z, Tile.of(Tile.CHAIR, Tile.N));
            }
        } else if (!in && !flightCell && part == Part.INSIDE) {
            // Lockers down the corridor walls, clear of the corners (a corner boxed in by two rows would be a trap).
            int against = againstWall(cache, f, ax, az);
            if (against >= 0) {
                boolean alongX = against == Tile.N || against == Tile.S;
                int pos = alongX ? ax[1] : az[1], len = alongX ? ax[2] : az[2];
                int edgeX = against == Tile.E ? ax[0] + 1 : ax[0], edgeZ = against == Tile.S ? az[0] + 1 : az[0];
                if (pos >= 3 && pos <= len - 3 && hash(ep, edgeX, edgeZ, f, against, 46) < 0.7) {
                    int colour = (int) (hash(ep, edgeX, edgeZ, f, against, 47) * 4);
                    int locker = Tile.of(Tile.LOCKER, ((against + 2) & 3) | colour << 2);
                    out.set(x, b + 1, z, locker);
                    out.set(x, b + 2, z, locker);
                }
            }
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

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
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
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
        if (r < 0.08) return Tile.of(Tile.LINOLEUM, 2);
        if (classroom) return Tile.of(Tile.LINOLEUM, 1);
        boolean band = ax[1] <= 1 || az[1] <= 1 || ax[1] == ax[2] - 1 || az[1] == az[2] - 1;
        return Tile.of(Tile.LINOLEUM, band ? 3 : 0);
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

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "School: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
