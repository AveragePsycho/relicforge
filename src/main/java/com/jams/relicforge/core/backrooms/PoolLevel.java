package com.jams.relicforge.core.backrooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Pool Rooms: white tile on every surface, tall bright rooms joined by tiled arches, shallow pools set
 * into the floors, and no sound but water. Three storeys, each ten blocks tall.
 *
 * <p>Each storey of each region is a {@link GridLevel} maze of big cells, its doorways arches three wide.
 * Most cells have a pool a block deep; now and then one is a chute: its middle drops through the floor
 * in a tiled tube of water into the pool of the room beneath (swim down it, or back up). Tiled stairs join
 * each storey to the next in every region.
 */
public final class PoolLevel extends GridLevel {
    public static final int CELLS = 8, CELL = 8, MIN_CELL = 6, MAX_CELL = 11, FLOORS = 3, STOREY = 10, HEIGHT = 32;
    static final int STAIR_WIDTH = 2, STAIR_RUN = 10, STAIR_OPEN = 5;
    /** An arch: three wide, open five blocks up, its haunches the sixth. */
    static final int ARCH = 3, ARCH_HIGH = 5;

    public enum Mood {
        /** Bright, every light on. */
        BRIGHT(0.25, 0.30, 0.02, 0.02, 0.55, 30),
        /** Wide open halls of pools. */
        OPEN(0.70, 0.85, 0.05, 0.03, 0.70, 14),
        /** A tighter run of tiled rooms. */
        CORRIDORS(0.08, 0.05, 0.05, 0.03, 0.30, 10),
        /** Half the lights out, still water in the gloom. */
        DIM(0.25, 0.30, 0.45, 0.08, 0.55, 8);

        final double braid, open, dead, flicker, pools;
        final int weight;

        Mood(double braid, double open, double dead, double flicker, double pools, int weight) {
            this.braid = braid;
            this.open = open;
            this.dead = dead;
            this.flicker = flicker;
            this.pools = pools;
            this.weight = weight;
        }
    }

    /** A chute: region-local cell on storey {@code floor} whose pool drops into the one below. */
    record Chute(int floor, int cx, int cz) {}

    record Storey(Edge[] west, Edge[] north, Mood mood, Flight up, Flight down, Chute chute, Chute chuteAbove, int epoch) implements Mazed {}

    public PoolLevel(long worldSeed) {
        super(worldSeed, "pool_rooms", CELLS, CELL, MIN_CELL, MAX_CELL, FLOORS, STOREY);
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    protected double borderBraid(int floor) {
        return 0.4;
    }

    @Override
    protected double borderOpen(int floor) {
        return 0.4;
    }

    public Mood mood(int rx, int rz, int epoch, int floor) {
        return rand(rx, rz, epoch, floor, "mood").pickWeighted(Arrays.asList(Mood.values()), m -> m.weight);
    }

    /** The chute from storey {@code floor} down (floor 1 and up), clear of the region's stairs; or null. */
    Chute chute(int rx, int rz, int epoch, int floor, Flight[] fl) {
        if (floor < 1) return null;
        var r = rand(rx, rz, epoch, floor, "chute");
        if (!r.chance(0.55)) return null;
        for (int attempt = 0; attempt < 10; attempt++) {
            int cx = r.nextInt(1, CELLS - 1), cz = r.nextInt(1, CELLS - 1);
            boolean clash = false;
            for (Flight f : fl) if (f != null && (f.floor() == floor || f.floor() == floor - 1 || f.floor() == floor - 2) && f.touches(cx, cz)) clash = true;
            if (!clash && cuts(true, rx)[cx + 1] - cuts(true, rx)[cx] >= 8 && cuts(false, rz)[cz + 1] - cuts(false, rz)[cz] >= 8) {
                return new Chute(floor, cx, cz);
            }
        }
        return null;
    }

    Storey storey(int rx, int rz, int epoch, int floor) {
        Mood mood = mood(rx, rz, epoch, floor);
        Flight[] fl = flights(rx, rz, epoch, STAIR_WIDTH, STAIR_RUN, 1);
        Flight up = floor + 1 < FLOORS ? fl[floor] : null, down = floor > 0 ? fl[floor - 1] : null;
        Chute chute = chute(rx, rz, epoch, floor, fl);
        Chute above = floor + 1 < FLOORS ? chute(rx, rz, epoch, floor + 1, fl) : null;
        List<int[]> forced = new ArrayList<>();
        if (up != null) forced.add(crossing(up));
        if (down != null) forced.add(crossing(down));
        // Big rooms where it's open: two by two cells, pillars at the middle post.
        List<int[]> rooms = new ArrayList<>();
        var r = rand(rx, rz, epoch, floor, "rooms");
        int n = mood == Mood.CORRIDORS ? 0 : r.nextInt(1, mood == Mood.OPEN ? 4 : 3);
        for (int k = 0; k < n; k++) {
            int x0 = r.nextInt(0, CELLS - 2), z0 = r.nextInt(0, CELLS - 2);
            rooms.add(new int[] {x0, z0, x0 + 2, z0 + 2});
        }
        Edge[][] m = maze(rand(rx, rz, epoch, floor, "edges"), new MazeSpec(mood.braid, mood.open, rooms, forced));
        return new Storey(m[0], m[1], mood, up, down, chute, above, epoch);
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

    private static final int WHITE = Tile.of(Tile.POOL_TILE, 0);

    private void column(Cache<Storey> cache, int f, int x, int z, Out out) {
        int b = base(f);
        int[] ax = locate(true, x), az = locate(false, z);
        int rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int lxc = Math.floorMod(ax[0], CELLS), lzc = Math.floorMod(az[0], CELLS);
        Storey st = cache.get(rx, rz, f);
        int ep = st.epoch();
        Mood mood = st.mood();
        int cx = ax[0], cz = az[0];
        Part part = part(ax, az);

        int downStep = st.down() == null ? -1 : flightStep(st.down(), rx, rz, x, z);
        int upStep = st.up() == null ? -1 : flightStep(st.up(), rx, rz, x, z);
        boolean flightCell = (st.up() != null && st.up().touches(lxc, lzc)) || (st.down() != null && st.down().touches(lxc, lzc));

        // The chute coming down from the storey above owns this column's ceiling and the tube under it.
        Chute above = st.chuteAbove();
        int tubeHere = above != null && above.cx() == lxc && above.cz() == lzc ? tube(ax, az) : 0;

        if (downStep < STAIR_OPEN) out.set(x, b, z, floorTile(ep, x, z, f, ax, az, part, st, flightCell, lxc, lzc));
        if (upStep >= 0) {
            stairs(st.up(), upStep, b, x, z, out);
            return;
        }
        boolean rail = st.down() != null && flightRim(st.down(), rx, rz, x, z, STAIR_OPEN);

        int wall = wall(cache, st, f, ax, az, part);
        if (wall == 1) {
            for (int y = b + 1; y <= b + 9; y++) out.set(x, y, z, wallTile(y - b, ep, x, z, f));
            int door = door(cache, st, f, ax, az, part);
            if (door >= 0) {
                out.set(x, b + 1, z, Tile.door(false, door >> 2, door & 3, Tile.STYLE_POOL));
                out.set(x, b + 2, z, Tile.door(true, door >> 2, door & 3, Tile.STYLE_POOL));
            }
            return;
        }
        for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, Tile.AIR);
        if (wall >= 2) { // an arch: open to five up, a haunch above the side columns
            for (int y = b + ARCH_HIGH + 1; y <= b + 8; y++) out.set(x, y, z, wallTile(y - b, ep, x, z, f));
            int[] arch = archInfo(cache, st, f, ax, az, part);
            if (arch[0] != 1) out.set(x, b + ARCH_HIGH, z, Tile.of(Tile.POOL_STAIR, arch[1] | 4));
        }
        if (rail) out.set(x, b + 1, z, Tile.of(Tile.POOL_TILE, 0));
        // The chute from the storey above: a tiled tube of water hanging into this storey's pool.
        if (tubeHere == 2) {
            for (int y = b + 1; y <= b + 8; y++) out.set(x, y, z, WHITE);
        } else if (tubeHere == 1) {
            for (int y = b + 1; y <= b + 9; y++) out.set(x, y, z, Tile.of(Tile.WATER, 0));
            return;
        }
        // Ceiling lights on a four-block grid.
        int ceiling = WHITE;
        if (part == Part.INSIDE && ax[1] % 4 == 2 && az[1] % 4 == 2) {
            double roll = hash(ep, x, z, f, 13);
            int state = roll < mood.dead ? Tile.LAMP_DEAD : roll < mood.dead + mood.flicker ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
            ceiling = Tile.of(Tile.POOL_LIGHT, state);
        }
        out.set(x, b + 9, z, ceiling);
    }

    /**
     * 0 open, 1 wall, 2 an arch column. Posts are solid where any wall meets them, else a pillar half the time.
     */
    private int wall(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        int cx = ax[0], cz = az[0], ep = st.epoch();
        if (part == Part.POST) {
            boolean any = west(cache, cx, cz, f) != Edge.OPEN || west(cache, cx, cz - 1, f) != Edge.OPEN
                    || north(cache, cx, cz, f) != Edge.OPEN || north(cache, cx - 1, cz, f) != Edge.OPEN;
            return any || hash(ep, cx, cz, 77) < 0.5 ? 1 : 0;
        }
        if (part == Part.INSIDE) return 0;
        boolean alongZ = part == Part.WALL_Z;
        Edge e = alongZ ? west(cache, cx, cz, f) : north(cache, cx, cz, f);
        if (e == Edge.OPEN) return 0;
        if (e == Edge.WALL) return 1;
        int[] a = archInfo(cache, st, f, ax, az, part);
        return a[0] >= 0 ? 2 : 1;
    }

    /** A changing-room door in a full wall now and then: {@code kind | facing << 2}, or -1. */
    private int door(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        if (part != Part.WALL_X && part != Part.WALL_Z) return -1;
        boolean alongZ = part == Part.WALL_Z;
        int cx = ax[0], cz = az[0], ep = st.epoch();
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        if (hash(ep, cx, cz, f, alongZ ? 5 : 6) >= 0.08 || pos != along(ep, cx, cz, f, alongZ, len)) return -1;
        double roll = hash(ep, cx, cz, f, alongZ ? 7 : 8);
        int kind = roll < 0.07 ? 1 : roll < 0.32 ? 2 : 0;
        boolean back = hash(ep, cx, cz, f, alongZ ? 15 : 16) < 0.5;
        int facing = alongZ ? (back ? Tile.W : Tile.E) : (back ? Tile.N : Tile.S);
        return kind | facing << 2;
    }

    /** For an arch column: {0 west/north haunch, 1 middle, 2 east/south haunch, or -1 not in the arch; haunch facing}. */
    private int[] archInfo(Cache<Storey> cache, Storey st, int f, int[] ax, int[] az, Part part) {
        boolean alongZ = part == Part.WALL_Z;
        int cx = ax[0], cz = az[0];
        int pos = alongZ ? az[1] : ax[1], len = (alongZ ? az[2] : ax[2]) - 1;
        boolean border = Math.floorMod(alongZ ? cx : cz, CELLS) == 0;
        int d = Math.min(along(border ? 0 : st.epoch(), cx, cz, f, alongZ, len - 1), Math.max(1, len - ARCH + 1));
        int i = pos - d;
        if (i < 0 || i >= ARCH) return new int[] {-1, 0};
        // A haunch is an upside-down stair facing into the arch.
        int facing = alongZ ? (i == 0 ? Tile.N : Tile.S) : (i == 0 ? Tile.W : Tile.E);
        return new int[] {i, facing};
    }

    private int wallTile(int ly, int ep, int x, int z, int f) {
        if (ly == 1) return Tile.of(Tile.POOL_TILE, 4); // the dark stripe at the foot of every wall
        double r = hash(ep, x, z, f, ly, 23);
        return Tile.of(Tile.POOL_TILE, r < 0.06 ? 1 : r < 0.09 ? 3 : 0);
    }

    /** The floor: tile, a pool's water (bottom blue below it), the lane stripe on a pool floor. */
    private int floorTile(int ep, int x, int z, int f, int[] ax, int[] az, Part part, Storey st, boolean flightCell, int lxc, int lzc) {
        if (part == Part.INSIDE && !flightCell && pool(ep, ax, az, f, st, lxc, lzc)) return Tile.of(Tile.WATER, 0);
        double r = hash(ep, x, z, f, 31);
        return Tile.of(Tile.POOL_TILE, r < 0.12 ? 1 : r < 0.15 ? 3 : 0);
    }

    /** Whether a cell has a pool, and this column is in it (inset two blocks from the cell's walls). */
    private boolean pool(int ep, int[] ax, int[] az, int f, Storey st, int lxc, int lzc) {
        boolean chute = st.chute() != null && st.chute().cx() == lxc && st.chute().cz() == lzc;
        boolean chuteBelow = st.chuteAbove() != null && st.chuteAbove().cx() == lxc && st.chuteAbove().cz() == lzc;
        if (!chute && !chuteBelow && hash(ep, ax[0], az[0], f, 41) >= st.mood().pools) return false;
        if (ax[2] < 6 || az[2] < 6) return false;
        return ax[1] >= 2 && ax[1] <= ax[2] - 2 && az[1] >= 2 && az[1] <= az[2] - 2;
    }

    /** In a chute cell: 1 inside the tube (the middle two by two), 2 its tiled wall, 0 neither. */
    private static int tube(int[] ax, int[] az) {
        int mx = ax[2] / 2, mz = az[2] / 2;
        int u = ax[1] - mx, v = az[1] - mz;
        if (u >= 0 && u <= 1 && v >= 0 && v <= 1) return 1;
        if (u >= -1 && u <= 2 && v >= -1 && v <= 2) return 2;
        return 0;
    }

    /** Tiled stairs: a block a step, tile under them, the storey above cut away from step 5 on. */
    private void stairs(Flight fl, int step, int b, int x, int z, Out out) {
        int facing = fl.alongX() ? Tile.E : Tile.S;
        for (int y = b + 1; y <= b + 10; y++) {
            int t = Tile.AIR;
            if (y < b + 1 + step) t = WHITE;
            else if (y == b + 1 + step) t = Tile.of(Tile.POOL_STAIR, facing);
            else if (step < STAIR_OPEN && (y == b + 9 || y == b + 10)) t = WHITE;
            out.set(x, y, z, t);
        }
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int f = floorOf(y), rx = Math.floorDiv(x, span()), rz = Math.floorDiv(z, span());
        int ep = epochs.epoch(rx, rz);
        return "Pool Rooms: storey " + f + ", " + mood(rx, rz, ep, f).name().toLowerCase() + ", region " + rx + " " + rz + " epoch " + ep;
    }
}
