package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Library (rf158): tall oak-panelled rooms whose walls are bookcases, stacks in rows with narrow aisles
 * between them, reading rooms of tables under green lamps, pendant lights hung from a coffered ceiling, and in
 * most regions a great reading hall open through both storeys with a gallery round it. Silence.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells; oak stairs join the two storeys in
 * every region.
 *
 * <p>The polish pass gives it its own furniture ({@link Tile#LIBRARY_FIXTURE}): long reading tables with chairs down both
 * sides and a lamp on every other place; ladders against the stacks, trolleys and piles of books left in the aisles; rooms
 * of card catalogues with a dictionary on its lectern; studies of wing chairs round a globe; and in the reading hall (not
 * the Archivist's) the circulation desk, catalogues either side of it, the lectern, globes and the long tables.
 */
public final class LibraryLevel extends GridLevel {
    public static final int CELLS = 7, CELL = 9, MIN_CELL = 7, MAX_CELL = 12, FLOORS = 2, STOREY = 9, HEIGHT = 20;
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

    /** {@code lair} (rf291): the region holds the Archivist's lair at this epoch (its hall is drawn and dressed for it). */
    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span hall, Span close, int epoch, boolean lair) implements Mazed {}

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
        Span hall = hall(rx, rz, epoch, fl);
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        Span close = closeStacks(rx, rz, epoch, fl, hall);
        if (close != null && !close.covers(floor)) close = null;
        List<int[]> rooms = new ArrayList<>();
        if (hall != null && hall.covers(floor)) rooms.add(hall.cells());
        if (close != null) rooms.add(close.cells());
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        // Generation step 3: a few crooked runs of cells opened into odd rooms, clear of the hall and the stairs.
        Span closed = close;
        crooked(m, rand(rx, rz, epoch, floor, "crooked"), 3, (lx, lz) -> !(hall != null && hall.covers(floor) && hall.in(lx, lz))
                && !(closed != null && closed.in(lx, lz)) && !(up != null && up.touches(lx, lz)) && !(down != null && down.touches(lx, lz)));
        return new Storey(m[0], m[1], mood, up, down, hall, close, epoch, lair(rx, rz, epoch));
    }

    /** G8: the share of new-generation regions with the close stacks on one storey. */
    static final double CLOSE_STACKS = 0.25;

    /**
     * Generation G8: the close stacks, now and then (new generation only): three cells square on one storey, clear of the
     * reading hall and the stairs, its walls between cells gone and its floor packed with shelves from floor to ceiling, rows
     * three apart with aisles two wide, now and then a shelf across an aisle so it ends in a wall of books. A clear way runs
     * round the inside of its walls, so every aisle has a way out at an end and every door in stays open.
     */
    Span closeStacks(int rx, int rz, int epoch, Flight[] fl, Span hall) {
        return setPiece(rx, rz, epoch, fl, 3, 3, CLOSE_STACKS, "close stacks", null, lair(rx, rz, epoch), hall);
    }

    /** G8: the close stacks at one inside column ({@code l} span-local): shelf (a full-height bookcase), or nothing. */
    private boolean closeShelf(Storey st, int f, int[] l, int ox, int oz) {
        int u = l[0], v = l[1], w = l[2], d = l[3];
        if (u < 2 || u > w - 3 || v < 2 || v > d - 3) return false;
        if (v % 3 == 2) return hash(st.epoch(), ox, oz, f, v, u / 4, 191) >= 0.12;   // a row, gapped now and then
        // A shelf across the aisle (one row to the next), never in the end columns, so the aisle splits into two dead ends.
        int across = 4 + (int) (hash(st.epoch(), ox, oz, f, v / 3, 192) * Math.max(1, w - 8));
        return u == across && hash(st.epoch(), ox, oz, f, v / 3, 193) < 0.5;
    }

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        Cache<Storey> cache = new Cache<>(epochs, this::storey);
        for (int z = z0; z < z0 + sizeZ; z++) {
            for (int x = x0; x < x0 + sizeX; x++) {
                for (int f = 0; f < FLOORS; f++) column(cache, f, x, z, out);
                for (int y = base(FLOORS); y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
                dome(cache, x, z, out);
            }
        }
    }

    private static final int OAK = Tile.of(Tile.LIBRARY_WALL, 0), DARK = Tile.of(Tile.LIBRARY_WALL, 1), COFFER = Tile.of(Tile.LIBRARY_WALL, 2);

    /** What a cell is furnished as. */
    static final int STACKS = 0, READING = 1, BARE = 2, CATALOGUE = 3, STUDY = 4;

    /** What a cell is furnished as: stacks (rows of bookcases), a reading room, a catalogue room, a study, or bare. */
    private int use(Storey st, int f, int cx, int cz) {
        double r = hash(st.epoch(), cx, cz, f, 52);
        return r < 0.55 ? STACKS : r < 0.82 ? READING : r < 0.90 ? CATALOGUE : r < 0.96 ? STUDY : BARE;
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
        boolean close = inSpan(st.close(), f, ax, az, lxc, lzc);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));
        int use = in ? READING : flightCell || close ? BARE : use(st, f, ax[0], az[0]);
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
        if (close) {
            int[] l = spanLocal(st.close(), rx, rz, x, z);
            if (closeShelf(st, f, l, x - l[0], z - l[1])) for (int y = b + 1; y <= b + 7; y++) out.set(x, y, z, shelf(st, x, y, z, f));
            else if (hash(ep, x, z, f, 194) < 0.015) out.set(x, b + 1, z, piece((int) (hash(ep, x, z, f, 195) * 4), Tile.LIB_PILE));
            ceiling(st, false, false, f, ax, az, b, x, z, out);
            return;
        }
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, railSide));
        if (upper) {
            int edge = galleryEdge(hall, rx, rz, x, z, GALLERY);
            if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.WOOD_RAIL, edge));
        } else if (part == Part.INSIDE && in && !st.lair()) {
            hall(st, f, spanLocal(hall, rx, rz, x, z), b, x, z, out);
        } else if (part == Part.INSIDE && !in) {
            furnish(st, f, use, ax[1], az[1], ax[2], az[2], b, x, z, out);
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
            } else if (in && st.lair() && v % 6 == 0 && v <= d - 3 && u >= 2 && u <= w - 3 && u % 5 != 0) {
                // rf291: a lair hall's low stacks between the tables, three high, gapped every few blocks (cover, and
                // what the Archivist's Avalanche pulls down).
                for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, shelf(st, x, y, z, f));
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

    private static int piece(int facing, int part) {
        return Tile.piece(Tile.LIBRARY_FIXTURE, facing, part);
    }

    /**
     * A cell's furniture at one of its inside columns ({@code u}, {@code v} its offsets, {@code w}, {@code d} the cell's
     * size; the row inside each wall stays clear, so every way in stays open). Polish pass:
     * <ul>
     *   <li>stacks: rows of bookcases four high, open at both ends; in the aisles now and then a ladder leaning on the row
     *   in front, a trolley half full, books piled on the floor;
     *   <li>a reading room: long tables, a lamp on every other place, chairs down both sides, a rug under them;
     *   <li>a catalogue room: two rows of card catalogues back to back, a dictionary on its lectern, a trolley;
     *   <li>a study: wing chairs round a globe, a side table with its lamp, books piled beside a chair.
     * </ul>
     */
    private void furnish(Storey st, int f, int use, int u, int v, int w, int d, int b, int x, int z, Out out) {
        int ep = st.epoch();
        boolean inner = u >= 2 && u <= w - 2 && v >= 2 && v <= d - 2;
        if (!inner) return;
        switch (use) {
            case STACKS -> {
                if (v % 3 == 0) {
                    // A row of stacks, four high, open at both ends.
                    for (int y = b + 1; y <= b + 4; y++) out.set(x, y, z, shelf(st, x, y, z, f));
                    return;
                }
                double r = hash(ep, x, z, f, 57);
                if (v % 3 == 1 && u % 4 == 3 && r < 0.12) {
                    out.set(x, b + 1, z, piece(Tile.S, Tile.LIB_LADDER));
                    out.set(x, b + 2, z, piece(Tile.S, Tile.LIB_LADDER));
                    out.set(x, b + 3, z, piece(Tile.S, Tile.LIB_LADDER));
                } else if (v % 3 == 2 && v <= d - 3 && r < 0.05) {
                    out.set(x, b + 1, z, piece(hash(ep, x, z, f, 58) < 0.5 ? Tile.E : Tile.W, Tile.LIB_CART));
                } else if (r > 0.97) {
                    out.set(x, b + 1, z, piece((int) (hash(ep, x, z, f, 59) * 4), Tile.LIB_PILE));
                }
            }
            case READING -> reading(st, f, u, v, 3, w - 3, d, b, x, z, out);
            case CATALOGUE -> {
                int mid = d / 2;
                if ((v == mid || v == mid + 1) && u >= 3 && u <= w - 3) {
                    out.set(x, b + 1, z, piece(v == mid ? Tile.N : Tile.S, Tile.LIB_CATALOGUE));
                } else if (v == 2 && u == w / 2) {
                    out.set(x, b + 1, z, piece(Tile.S, Tile.LIB_LECTERN));
                } else if (v == d - 2 && u == 3 && hash(ep, x, z, f, 60) < 0.6) {
                    out.set(x, b + 1, z, piece(Tile.E, Tile.LIB_CART));
                }
            }
            case STUDY -> {
                int cu = w / 2, cv = d / 2;
                if (u == cu && v == cv) {
                    out.set(x, b + 1, z, piece((int) (hash(ep, x, z, f, 61) * 4), Tile.LIB_GLOBE));
                } else if (v == cv && (u == cu - 2 || u == cu + 2)) {
                    out.set(x, b + 1, z, piece(u < cu ? Tile.E : Tile.W, Tile.LIB_ARMCHAIR));
                } else if (u == cu && v == cv + 2) {
                    out.set(x, b + 1, z, piece(Tile.N, Tile.LIB_ARMCHAIR));
                } else if (u == cu + 2 && v == cv + 2) {
                    // A side table with its lamp, lit more often than the reading rooms' are.
                    out.set(x, b + 1, z, piece(Tile.N, Tile.LIB_TABLE));
                    out.set(x, b + 2, z, Tile.of(Tile.READING_LAMP, lampState(hash(ep, x, z, f, 65), st.mood().dead * 0.5, st.mood().flicker)));
                } else if (u == cu - 2 && v == cv + 1 && hash(ep, x, z, f, 62) < 0.6) {
                    out.set(x, b + 1, z, piece((int) (hash(ep, x, z, f, 63) * 4), Tile.LIB_PILE));
                }
            }
            default -> {}
        }
    }

    /**
     * Long reading tables across {@code u0..u1} on rows {@code v % 4 == 3} (up to three from the far wall): a lamp on every
     * other place, a chair at it on each side facing the table.
     */
    private void reading(Storey st, int f, int u, int v, int u0, int u1, int d, int b, int x, int z, Out out) {
        if (u < u0 || u > u1) return;
        int ep = st.epoch();
        if (v % 4 == 3 && v <= d - 3) {
            out.set(x, b + 1, z, piece(Tile.N, Tile.LIB_TABLE));
            if (u % 2 == 1) out.set(x, b + 2, z, Tile.of(Tile.READING_LAMP, lampState(hash(ep, x, z, f, 54), st.mood().dead, st.mood().flicker)));
        } else if (u % 2 == 1 && (v % 4 == 2 && v + 1 <= d - 3 || v % 4 == 0 && v - 1 <= d - 3 && v >= 4)) {
            out.set(x, b + 1, z, piece(v % 4 == 2 ? Tile.S : Tile.N, Tile.LIB_CHAIR));
        }
    }

    /**
     * The reading hall's ground floor (not a lair's; {@code l} the column's span-local place): the circulation desk across
     * the north end with card catalogues either side of it, the dictionary on its lectern in the middle of the hall, globes
     * in the far corners, and long tables down the rest with an aisle up the middle.
     */
    private void hall(Storey st, int f, int[] l, int b, int x, int z, Out out) {
        int u = l[0], v = l[1], w = l[2], d = l[3], cu = w / 2, ep = st.epoch();
        if (f != st.hall().floor()) return;
        if (v == 3 && Math.abs(u - cu) <= 3) {
            out.set(x, b + 1, z, piece(Tile.S, Tile.LIB_DESK));
            if (Math.abs(u - cu) == 3) out.set(x, b + 2, z, Tile.of(Tile.READING_LAMP, lampState(hash(ep, x, z, f, 66), 0, st.mood().flicker)));
        } else if (v == 3 && Math.abs(u - cu) >= 6 && Math.abs(u - cu) <= 8 && u >= 3 && u <= w - 4) {
            out.set(x, b + 1, z, piece(Tile.S, Tile.LIB_CATALOGUE));
        } else if (u == cu && v == 6) {
            out.set(x, b + 1, z, piece(Tile.S, Tile.LIB_LECTERN));
        } else if (v == d - 4 && (u == 3 || u == w - 4)) {
            out.set(x, b + 1, z, piece((int) (hash(ep, x, z, f, 64) * 4), Tile.LIB_GLOBE));
        } else if (v >= 8 && Math.abs(u - cu) >= 2) {
            reading(st, f, u, v - 4, 3, w - 4, d - 4, b, x, z, out);
        }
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
            if (st.close() != null && spanPost(st.close(), lx, lz)) return 0;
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

    // ---- the Archivist's lair (rf291, Backrooms bosses step 4) ----------------------------------------------

    /** Regions are grouped this many to a side; one of each group is the group's lair region, open at this share of its epochs. */
    public static final int LAIR_GROUP = 4;
    public static final double LAIR_OPEN = 0.6;
    /** How far in from the hall's walls its dome steps up a block, and two. */
    static final int DOME_IN = GALLERY + 2, DOME_TOP = GALLERY + 5;

    /** Whether a region holds the Archivist's lair at an epoch: its reading hall, always drawn there then, under a dome. */
    public boolean lair(int rx, int rz, int epoch) {
        return LevelPlan.lairRegion(seed, rx, rz, epoch, LAIR_GROUP, LAIR_OPEN);
    }

    /**
     * The region's reading hall (rf158), or null: three cells square, both storeys, clear of the flights. A lair region
     * (rf291) always has one: the same roll with the chance taken out (a hall that was there anyway stays as it was), and
     * if the flights crowd that one out, the first place it fits from a seeded start.
     */
    Span hall(int rx, int rz, int epoch, Flight[] fl) {
        boolean lair = lair(rx, rz, epoch);
        Span s = span(rx, rz, epoch, fl, 3, 3, FLOORS, lair ? 1 : 0.7, "hall");
        // rf658: ring -1 is up against the region's edge as well (smaller regions), touching nothing.
        for (int ring = 1; s == null && lair && ring >= -1; ring--) s = lairHall(rx, rz, epoch, fl, ring);
        return s;
    }

    /** A lair's hall where the roll found none: every place tried in turn, kept {@code ring} cells clear of the flights. */
    private Span lairHall(int rx, int rz, int epoch, Flight[] fl, int ring) {
        int edge = ring < 0 ? 0 : 1, places = CELLS - 3 - edge, start = rand(rx, rz, epoch, 0, "lair hall").nextInt(places * places);
        ring = Math.max(0, ring);
        for (int i = 0; i < places * places; i++) {
            int p = (start + i) % (places * places), x0 = edge + p % places, z0 = edge + p / places;
            boolean clash = false;
            for (Flight f : fl) {
                if (f == null) continue;
                for (int z = z0 - ring; z < z0 + 3 + ring; z++) for (int x = x0 - ring; x < x0 + 3 + ring; x++) clash |= f.touches(x, z);
            }
            if (!clash) return new Span(0, FLOORS, x0, z0, x0 + 3, z0 + 3);
        }
        return null;
    }

    /**
     * rf291: the lair's arena: the reading hall from its floor to the top of its dome, its walls included (so a stage
     * can pull the bookcases out of them), the gallery inside.
     */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (!lair(rx, rz, epoch)) return null;
        Span h = hall(rx, rz, epoch, flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1));
        if (h == null) return null;
        int[] cx = cuts(true, rx), cz = cuts(false, rz);
        int ox = rx * span(), oz = rz * span();
        return new int[] {ox + cx[h.cx0()], base(h.floor()), oz + cz[h.cz0()], ox + cx[h.cx1()], HEIGHT - 1, oz + cz[h.cz1()]};
    }

    /**
     * The dome over a lair's reading hall (the design's "reading hall under the dome"): in from the gallery the coffered
     * ceiling steps up a block, and over the middle a block more, into the level's last two blocks; pendants hang in it
     * on the same four-block grid as the rest of the ceiling. Drawn after the filler over the top storey.
     */
    private void dome(Cache<Storey> cache, int x, int z, Out out) {
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int f = FLOORS - 1;
        Storey st = cache.get(rx, rz, f);
        Span hall = st.hall();
        if (!st.lair() || hall == null || !hall.covers(f)) return;
        int[] l = spanLocal(hall, rx, rz, x, z);
        int in = Math.min(Math.min(l[0], l[1]), Math.min(l[2] - 1 - l[0], l[3] - 1 - l[1]));
        if (in < DOME_IN) return;
        int b = base(f), top = in >= DOME_TOP ? b + 10 : b + 9;
        for (int y = b + 8; y < top; y++) out.set(x, y, z, Tile.AIR);
        boolean lamp = l[0] % 4 == 2 && l[1] % 4 == 2;
        out.set(x, top, z, lamp ? Tile.of(Tile.PENDANT, lampState(hash(st.epoch(), x, z, f, 14), st.mood().dead * 0.5, st.mood().flicker))
                : COFFER);
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Library: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
