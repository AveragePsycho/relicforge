package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Library (rf156): tall oak-panelled rooms whose walls are bookcases, stacks in rows with narrow aisles
 * between them, reading rooms of tables under green lamps, pendant lights hung from a coffered ceiling, and in
 * most regions a great reading hall open through both storeys with a gallery round it. Silence.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells; oak stairs join the two storeys in
 * every region.
 */
public final class LibraryLevel extends GridLevel {
    public static final int CELLS = 8, CELL = 9, MIN_CELL = 7, MAX_CELL = 12, FLOORS = 2, STOREY = 9, HEIGHT = 20;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 9, STAIR_OPEN = 4;
    static final int GALLERY = 2;

    public enum Mood {
        /** Lamps lit on every table. */
        READING(0.25, 0.30, 0.10, 0.03, 0.10, 20),
        /** Half the lamps out, dust on the shelves. */
        HUSHED(0.25, 0.30, 0.45, 0.06, 0.45, 18),
        /** The stacks in the dark. */
        STACKS(0.15, 0.20, 0.85, 0.05, 0.6, 8);

        final double braid, open, dead, flicker, dust;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double dust, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.dust = dust;
            this.weight = weight;
        }
    }

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span hall, int epoch) implements Mazed {}

    public LibraryLevel(long worldSeed) {
        super(worldSeed, "library", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.35;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span hall = span(rx, rz, epoch, fl, 3, 3, 2, 0.7, "hall");
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = hall != null && hall.covers(floor) ? List.of(hall.cells()) : List.of();
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, hall, epoch);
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

    private static final int OAK = Tile.of(Tile.LIBRARY_WALL, 0), DARK = Tile.of(Tile.LIBRARY_WALL, 1), COFFER = Tile.of(Tile.LIBRARY_WALL, 2);

    /** What a cell is furnished as: 0 stacks (rows of bookcases), 1 a reading room, 2 bare. */
    private int use(Storey st, int f, int cx, int cz) {
        double r = hash(st.epoch(), cx, cz, f, 52);
        return r < 0.55 ? 0 : r < 0.85 ? 1 : 2;
    }

    private int shelf(Storey st, int x, int y, int z, int f) {
        double r = hash(st.epoch(), x, y, z, f, 53);
        return Tile.of(Tile.BOOKSHELF, r < st.mood().dust * 0.5 ? 2 : r > 0.93 ? 3 : r > 0.8 ? 1 : 0);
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
        Span hall = st.hall();
        boolean in = inSpan(hall, f, ax, az, lxc, lzc);
        boolean upper = in && f > hall.floor(), gal = in && gallery(hall, rx, rz, x, z, GALLERY);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));
        int use = in ? 1 : flightCell ? 2 : use(st, f, ax[0], az[0]);
        if (downStep < STAIR_OPEN) out.set(x, b, z, upper && !gal ? Tile.AIR : floorTile(st, f, x, z, ax, az, part, use));
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }

        int wall = solid(cache, st, f, ax, az, part);
        if (wall != 0) {
            for (int y = b + 1; y <= b + 7; y++) out.set(x, y, z, y == b + 1 ? DARK : OAK);
            if (wall == 2) {
                for (int y = b + 1; y <= b + 5; y++) out.set(x, y, z, shelf(st, x, y, z, f));
            } else if (wall == 3) {
                for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, Tile.AIR);
            } else if (wall < 0) {
                int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
                out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_LIBRARY));
                out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_LIBRARY));
            }
            ceiling(st, in, gal, f, ax, az, b, x, z, out);
            return;
        }
        for (int y = b + 1; y <= b + 7; y++) out.set(x, y, z, Tile.AIR);
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, railSide));
        if (upper) {
            int edge = galleryEdge(hall, rx, rz, x, z, GALLERY);
            if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, edge));
        } else if (part == Part.INSIDE) {
            int u = ax[1], v = az[1], w = ax[2], d = az[2];
            if (in) {
                int[] l = spanLocal(hall, rx, rz, x, z);
                u = l[0] + 1;
                v = l[1] + 1;
                w = l[2] + 1;
                d = l[3] + 1;
            }
            if (use == 0 && v % 3 == 0 && v <= d - 2 && u >= 2 && u <= w - 2) {
                // A row of stacks, four high, open at both ends.
                for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, shelf(st, x, y, z, f));
            } else if (use == 1 && u % 4 == 2 && u <= w - 2 && v % 3 == 2 && v <= d - 2) {
                // A reading table, its lamp.
                out.set(x, b + 1, z, Tile.of(Tile.DESK, (u / 4) % 2 == 0 ? Tile.S : Tile.N));
                out.set(x, b + 2, z, Tile.of(Tile.READING_LAMP, lampState(hash(ep, x, z, f, 54), mood.dead, mood.flicker)));
            } else if (use == 1 && u % 4 == 2 && u <= w - 2 && v % 3 == 0 && v >= 3 && v <= d - 2) {
                out.set(x, b + 1, z, Tile.of(Tile.CHAIR, Tile.N));
            }
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

    /**
     * A wall-line column: 0 open, 1 panelling, 2 bookcases, 3 a doorway (four high), or negative for a door
     * ({@code -1 - (kind | facing << 2)}).
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span hall = st.hall();
            if (hall != null && hall.covers(f) && spanPost(hall, lx, lz)) return 0;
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
            return pos == d || pos == d + 1 ? 3 : 2;
        }
        int door = wallDoor(ep, cx, cz, f, alongZ, pos, len, 0.2, 0.25);
        if (door >= 0) return -1 - door;
        return hash(ep, cx, cz, f, alongZ ? 55 : 56) < 0.7 ? 2 : 1;
    }

    private int floorTile(Storey st, int f, int x, int z, int[] ax, int[] az, Part part, int use) {
        double r = hash(st.epoch(), x, z, f, 31);
        boolean band = ax[1] <= 1 || az[1] <= 1 || ax[1] == ax[2] - 1 || az[1] == az[2] - 1;
        if (use == 1 && part == Part.INSIDE && !band) return Tile.of(Tile.LIBRARY_FLOOR, 2);
        return Tile.of(Tile.LIBRARY_FLOOR, r < 0.15 ? 1 : 0);
    }

    /** The coffered ceiling, a pendant lamp every four blocks; the hall's lower storey is open to its roof. */
    private void ceiling(Storey st, boolean in, boolean gal, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        if (in && !st.hall().top(f)) {
            out.set(x, b + 8, z, gal ? COFFER : Tile.AIR);
            return;
        }
        int t = COFFER;
        if (ax[1] != 0 && az[1] != 0 && ax[1] % 4 == 2 && az[1] % 4 == 2) {
            t = Tile.of(Tile.PENDANT, lampState(hash(st.epoch(), x, z, f, 13), st.mood().dead, st.mood().flicker));
        }
        out.set(x, b + 8, z, t);
    }

    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 9; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = DARK;
            else if (y == b + 1 + step) t = Tile.of(Tile.LIBRARY_STAIR, facing);
            else if (step < STAIR_OPEN && y == b + 8) t = COFFER;
            else if (step < STAIR_OPEN && y == b + 9) t = Tile.of(Tile.LIBRARY_FLOOR, 0);
            out.set(x, y, z, t);
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Library: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
