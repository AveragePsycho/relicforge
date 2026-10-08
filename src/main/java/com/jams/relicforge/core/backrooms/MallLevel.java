package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Mall (rf156): an abandoned shopping centre three storeys deep. Wide tiled concourses between dark shop
 * windows and pulled-down grilles, dead signs over every front, planters of dry soil, light panels mostly
 * out, and in most regions an atrium open through every storey: galleries with glass balustrades round it,
 * a dry-tiled fountain at the bottom still holding a little water.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells, its ways through open shop fronts
 * or nothing at all; dead-end cells are the shops (carpet or wood inside). Dead escalators (steel steps) join
 * each storey to the next in every region.
 */
public final class MallLevel extends GridLevel {
    public static final int CELLS = 8, CELL = 9, MIN_CELL = 7, MAX_CELL = 12, FLOORS = 3, STOREY = 7, HEIGHT = 24;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 7, STAIR_OPEN = 2;
    /** The atrium's galleries: how far they stand out from its walls. */
    static final int GALLERY = 2;

    public enum Mood {
        /** Most panels still on. */
        LIT(0.35, 0.65, 0.15, 0.05, 20),
        /** Half dark. */
        DIM(0.30, 0.60, 0.50, 0.10, 20),
        /** Shut for good: hardly a light, every grille down. */
        CLOSED(0.20, 0.50, 0.85, 0.05, 8);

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

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Span atrium, int epoch) implements Mazed {}

    public MallLevel(long worldSeed) {
        super(worldSeed, "mall", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.45;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.6;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    Span atrium(int rx, int rz, int epoch, Flight[] fl) {
        boolean wide = rand(rx, rz, epoch, 0, "atrium-shape").chance(0.5);
        int storeys = rand(rx, rz, epoch, 0, "atrium-height").chance(0.6) ? FLOORS : 2;
        return span(rx, rz, epoch, fl, wide ? 3 : 2, wide ? 2 : 3, storeys, 0.75, "atrium");
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Span atrium = atrium(rx, rz, epoch, fl);
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        List<int[]> rooms = atrium != null && atrium.covers(floor) ? List.of(atrium.cells()) : List.of();
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, atrium, epoch);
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

    private static final int PLASTER = Tile.of(Tile.MALL_WALL, 0), MULLION = Tile.of(Tile.MALL_WALL, 3);

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Part part = part(ax, az);
        Span at = st.atrium();
        boolean in = inSpan(at, f, ax, az, lxc, lzc);
        boolean upper = in && f > at.floor(), gal = in && gallery(at, rx, rz, x, z, GALLERY);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        if (downStep < STAIR_OPEN) out.set(x, b, z, upper && !gal ? Tile.AIR : floorTile(cache, st, f, x, z, ax, az, part, in));
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }

        int wall = solid(cache, st, f, ax, az, part);
        if (wall != 0) {
            front(wall, ep, ax, az, part, f, b, x, z, out);
            ceiling(st, in, gal, f, ax, az, b, x, z, out);
            return;
        }
        for (int y = b + 1; y <= b + 5; y++) out.set(x, y, z, Tile.AIR);
        int railSide = st.down() == null ? -1 : rimSide(st.down(), rx, rz, x, z, STAIR_OPEN);
        if (railSide >= 0) out.set(x, b + 1, z, Tile.of(Tile.GLASS_RAIL, railSide));
        if (in) {
            if (upper) {
                int edge = galleryEdge(at, rx, rz, x, z, GALLERY);
                if (edge >= 0) out.set(x, b + 1, z, Tile.of(Tile.GLASS_RAIL, edge));
            } else {
                fountain(at, rx, rz, x, z, b, out);
            }
        } else if (part == Part.INSIDE && ax[1] == ax[2] / 2 && az[1] == az[2] / 2 && ax[2] >= 7 && az[2] >= 7
                && ways(cache, f, ax[0], az[0]) >= 2 && hash(ep, ax[0], az[0], f, 51) < 0.35) {
            out.set(x, b + 1, z, Tile.of(Tile.PLANTER, 0));
            out.set(x, b + 2, z, Tile.of(Tile.DEAD_PLANT, 0));
        }
        ceiling(st, in, gal, f, ax, az, b, x, z, out);
    }

    /** The atrium's floor: a raised basin in the middle, water two by two inside its tiled rim, planters at the corners. */
    private void fountain(Span at, int rx, int rz, int x, int z, int b, Out out) {
        int[] l = spanLocal(at, rx, rz, x, z);
        int u = l[0] - (l[2] / 2 - 1), v = l[1] - (l[3] / 2 - 1);
        if (u >= 0 && u <= 1 && v >= 0 && v <= 1) {
            out.set(x, b + 1, z, Tile.of(Tile.WATER, 0));
        } else if (u >= -1 && u <= 2 && v >= -1 && v <= 2) {
            out.set(x, b + 1, z, Tile.of(Tile.MALL_TILE, 1));
        } else if ((l[0] == 2 || l[0] == l[2] - 3) && (l[1] == 2 || l[1] == l[3] - 3)) {
            out.set(x, b + 1, z, Tile.of(Tile.PLANTER, 0));
            out.set(x, b + 2, z, Tile.of(Tile.DEAD_PLANT, 0));
        }
    }

    /**
     * A wall-line column: 0 open, 1 plaster, 2 a shop window, 3 a grille, 4 a shop's open front (two wide,
     * under its sign), or negative for a door ({@code -1 - (kind | facing << 2)}).
     */
    private int solid(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            int lx = Math.floorMod(cx, CELLS), lz = Math.floorMod(cz, CELLS);
            Span at = st.atrium();
            if (at != null && at.covers(f) && spanPost(at, lx, lz)) return 0;
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.3 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        if (e == Edge.OPEN) return 0;
        if (e == Edge.DOOR) {
            int d = along(border ? 0 : ep, cx, cz, f, alongZ, len);
            return pos == d || pos == d + 1 ? 4 : 2;
        }
        double roll = hash(ep, cx, cz, f, alongZ ? 61 : 62);
        boolean shut = st.mood() == Mood.CLOSED;
        if (roll < (shut ? 0.15 : 0.45)) return 2;
        if (roll < 0.7) return 3;
        int door = wallDoor(ep, cx, cz, f, alongZ, pos, len, 0.25, 0.3);
        return door >= 0 ? -1 - door : 1;
    }

    private void front(int wall, int ep, int[] ax, int[] az, Part part, int f, int b, int x, int z, Out out) {
        boolean alongZ = part == Part.WALL_Z;
        int pos = alongZ ? az[1] : ax[1];
        int cx = ax[0], cz = az[0];
        double stain = hash(ep, x, z, f, 63);
        int plaster = stain < 0.12 ? Tile.of(Tile.MALL_WALL, 1) : PLASTER;
        int sign = Tile.of(Tile.MALL_WALL, 2 | ((int) (hash(ep, cx, cz, f, alongZ ? 64 : 65) * 4) << 2));
        if (wall == 1 || part == Part.POST) {
            for (int y = b + 1; y <= b + 5; y++) out.set(x, y, z, plaster);
            return;
        }
        if (wall < 0) {
            for (int y = b + 1; y <= b + 5; y++) out.set(x, y, z, plaster);
            int kind = (-1 - wall) & 3, facing = (-1 - wall) >> 2;
            out.set(x, b + 1, z, Tile.door(false, facing, kind, Tile.STYLE_STAIRWELL));
            out.set(x, b + 2, z, Tile.door(true, facing, kind, Tile.STYLE_STAIRWELL));
            return;
        }
        // A shop front: its sign above, plaster to the ceiling.
        out.set(x, b + 4, z, sign);
        out.set(x, b + 5, z, plaster);
        if (wall == 4) {
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.AIR);
        } else if (wall == 3) {
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, Tile.of(Tile.SHUTTER, 0));
        } else if (pos % 4 == 0) {
            for (int y = b + 1; y <= b + 3; y++) out.set(x, y, z, MULLION);
        } else {
            out.set(x, b + 1, z, MULLION);
            int poster = hash(ep, x, z, f, 66) < 0.08 ? 1 : 0;
            out.set(x, b + 2, z, Tile.of(Tile.STOREFRONT, poster));
            out.set(x, b + 3, z, Tile.of(Tile.STOREFRONT, 0));
        }
    }

    /** Polished tile with a checked band round each concourse cell; carpet or wood in the shops. */
    private int floorTile(Cache<Storey> cache, Storey st, int f, int x, int z, int[] ax, int[] az, Part part, boolean atrium) {
        int ep = st.epoch();
        double r = hash(ep, x, z, f, 31);
        if (r < 0.03) return Tile.of(Tile.MALL_TILE, 3);
        if (atrium) return Tile.of(Tile.MALL_TILE, (x + z & 1) == 0 ? 1 : 0);
        if (part == Part.INSIDE && ways(cache, f, ax[0], az[0]) == 1) {
            return Tile.of(Tile.MALL_TILE, hash(ep, ax[0], az[0], f, 32) < 0.5 ? 4 : 5);
        }
        if (r < 0.1) return Tile.of(Tile.MALL_TILE, 2);
        boolean band = ax[1] <= 1 || az[1] <= 1 || ax[1] == ax[2] - 1 || az[1] == az[2] - 1;
        return Tile.of(Tile.MALL_TILE, band && (x + z & 1) == 0 ? 1 : 0);
    }

    private void ceiling(Storey st, boolean in, boolean gal, int f, int[] ax, int[] az, int b, int x, int z, Out out) {
        if (in && !st.atrium().top(f)) {
            out.set(x, b + 6, z, gal ? PLASTER : Tile.AIR);
            return;
        }
        int t = PLASTER;
        int grid = in ? 3 : 4;
        if (ax[1] != 0 && az[1] != 0 && ax[1] % grid == 2 && az[1] % grid == 2) {
            Mood m = st.mood();
            t = Tile.of(Tile.MALL_LIGHT, lampState(hash(st.epoch(), x, z, f, 13), m.dead, m.flicker));
        }
        out.set(x, b + 6, z, t);
    }

    /** Dead escalators: steel steps, plaster under them, the storey above cut away from step two on. */
    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 7; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = PLASTER;
            else if (y == b + 1 + step) t = Tile.of(Tile.STEEL_STAIR, facing);
            else if (step < STAIR_OPEN && y == b + 6) t = PLASTER;
            else if (step < STAIR_OPEN && y == b + 7) t = Tile.of(Tile.MALL_TILE, 0);
            out.set(x, y, z, t);
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Mall: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
