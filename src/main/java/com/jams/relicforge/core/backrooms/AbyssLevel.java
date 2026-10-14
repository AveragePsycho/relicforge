package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Abyss (backrooms/abyss/abyss-design.md): the Premises' reservoir, water without a surface or a floor. The
 * building recirculates it, and you with it: it loops top to bottom every {@link #PERIOD} blocks.
 *
 * <p><b>The loop.</b> Everything is drawn as if the world repeated every {@link #PERIOD} blocks up (a block at y is
 * drawn from {@code y mod PERIOD}), so the bottom {@link #OVERLAP} blocks of the dimension and the top {@link #OVERLAP}
 * are the same blocks. Swim below {@link #LOW} and a fold moves you up by {@link #PERIOD}; swim to {@link #HIGH} and it
 * moves you down by as much. Both lines sit in the middle of the shared bands, more than the fog's reach from the
 * world's real top and bottom, so nothing you can see changes as you pass. (A teleport straight up or down stays in
 * the same chunk column, which the client already holds whole: nothing loads.)
 *
 * <p><b>What hangs in the water.</b> Each 72-block region is cut into cells (3 by 3 across, 6 up the loop) and each
 * cell may hold one thing: a diving bell (air, sometimes a hatch), an upside-down lifeboat (air under its hull), a
 * chain hung with air bladders, a lamp on a chain, a buoy. Air thins with distance from the middle of the level, where
 * everyone comes in (answer 108A). A region's things are drawn from its epoch, so it drifts when it shuffles.
 */
public final class AbyssLevel implements LevelPlan {
    /** The dimension's height, the band shared by its top and bottom, and the loop (height less the band). */
    public static final int HEIGHT = 384, OVERLAP = 96, PERIOD = HEIGHT - OVERLAP;
    /** The fold lines: below LOW you come out PERIOD higher, at HIGH or above, PERIOD lower. */
    public static final int LOW = OVERLAP / 2, HIGH = LOW + PERIOD;
    public static final int SPAN = 72;
    /** How far you see (blocks of fog); less than the room past each fold line. */
    public static final float FOG = 36;
    /** Cells across a region and up the loop. */
    static final int CELLS = 3, CELL = SPAN / CELLS, LAYERS = 6, LAYER = PERIOD / LAYERS;
    /** Air sources thin out over this many blocks from the middle, to {@link #AIR_FLOOR} of what's there. */
    static final double AIR_REACH = 1500, AIR_FLOOR = 0.3;
    /** Arrivals are always within this many regions of the middle. */
    static final int ARRIVE_REACH = 3;

    static final int WATER = Tile.of(Tile.WATER, 0);

    /** What a cell can hold. */
    public enum Kind { BELL, LIFEBOAT, BLADDERS, LAMP, BUOY }

    /**
     * One thing in the water: its kind, its corner (x, z in the world, y in the loop, 0 to PERIOD - 1), a length
     * (a chain's), a facing or flag, and its own seed.
     */
    public record Thing(Kind kind, int x, int y, int z, int length, int facing, long seed) {}

    /** What a bell's hatch is: none, locked, the way to the Pool Rooms (a passage), the way out. */
    public static final int HATCH_NONE = 0, HATCH_LOCKED = 1, HATCH_PASSAGE = 2, HATCH_EXIT = 3;

    private final long seed;
    private final Map<Long, List<Thing>> cache = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<Thing>> e) {
            return size() > 512;
        }
    };

    public AbyssLevel(long worldSeed) {
        this.seed = Seeds.combine(worldSeed, Seeds.ofString("abyss"));
    }

    @Override
    public String id() {
        return "abyss";
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public int span() {
        return SPAN;
    }

    // ---- the loop ---------------------------------------------------------------------------------------------

    /** Where a block's twin is (the same block in the other copy of the shared band), or Integer.MIN_VALUE for none. */
    public static int twin(int y) {
        if (y >= 0 && y < OVERLAP) return y + PERIOD;
        if (y >= PERIOD && y < HEIGHT) return y - PERIOD;
        return Integer.MIN_VALUE;
    }

    /** The shift that carries something at feet height y back inside the fold lines: +PERIOD, -PERIOD or 0. */
    public static int wrap(double y) {
        return y < LOW ? PERIOD : y >= HIGH ? -PERIOD : 0;
    }

    /**
     * Where else something at y can be seen from: something just inside the bottom fold line shows over the top one
     * too, and the other way round. +PERIOD, -PERIOD or 0 (nowhere else).
     */
    public static int seenAlso(double y) {
        return y < LOW + OVERLAP / 2.0 ? PERIOD : y >= HIGH - OVERLAP / 2.0 ? -PERIOD : 0;
    }

    /** The difference b - a in y, the short way round the loop. */
    public static double dy(double a, double b) {
        double d = (b - a) % PERIOD;
        if (d > PERIOD / 2.0) d -= PERIOD;
        if (d < -PERIOD / 2.0) d += PERIOD;
        return d;
    }

    @Override
    public Piece.Fold foldAt(double x, double y, double z, Epochs epochs) {
        int dy = wrap(y);
        if (dy == 0) return null;
        double inf = Double.POSITIVE_INFINITY;
        return dy > 0 ? new Piece.Fold(-inf, -inf, -inf, inf, LOW, inf, 0, dy, 0)
                : new Piece.Fold(-inf, HIGH, -inf, inf, inf, inf, 0, dy, 0);
    }

    /** Live shifts open walls and close doorways; down here they would flood the bells. None. */
    @Override
    public boolean shiftable(int x, int y, int z, Epochs epochs) {
        return false;
    }

    // ---- what's in a region -----------------------------------------------------------------------------------

    /** How much air a region holds, 1 in the middle of the level down to {@link #AIR_FLOOR} far out. */
    public static double air(int rx, int rz) {
        double d = Math.hypot(rx + 0.5, rz + 0.5) * SPAN;
        return Math.max(AIR_FLOOR, 1 - d / AIR_REACH * (1 - AIR_FLOOR));
    }

    /** The things in region (rx, rz) at an epoch. */
    public List<Thing> things(int rx, int rz, int epoch) {
        long key = Seeds.combine(Seeds.combine(rx, rz), epoch);
        synchronized (cache) {
            List<Thing> got = cache.get(key);
            if (got != null) return got;
        }
        List<Thing> made = roll(rx, rz, epoch);
        synchronized (cache) {
            cache.put(key, made);
        }
        return made;
    }

    private List<Thing> roll(int rx, int rz, int epoch) {
        double air = air(rx, rz);
        List<Thing> out = new ArrayList<>();
        for (int cx = 0; cx < CELLS; cx++) for (int cz = 0; cz < CELLS; cz++) for (int cy = 0; cy < LAYERS; cy++) {
            long s = Seeds.combine(Seeds.combine(seed, Seeds.combine(rx, rz)), Seeds.combine(epoch, (cx * CELLS + cz) * LAYERS + cy));
            SeededRandom r = new SeededRandom(s);
            double roll = r.nextDouble();
            Kind kind;
            if ((roll -= 0.06 * air) < 0) kind = Kind.BELL;
            else if ((roll -= 0.13 * air) < 0) kind = Kind.LIFEBOAT;
            else if ((roll -= 0.08 + 0.12 * air) < 0) kind = Kind.BLADDERS;
            else if ((roll -= 0.12) < 0) kind = Kind.LAMP;
            else if ((roll -= 0.06) < 0) kind = Kind.BUOY;
            else continue;
            int[] size = size(kind);
            int length = kind == Kind.BLADDERS ? r.nextInt(12, 40) : kind == Kind.LAMP ? r.nextInt(8, 32) : kind == Kind.BELL ? r.nextInt(6, 24)
                    : kind == Kind.BUOY ? r.nextInt(6, 20) : 0;
            int tall = size[1] + length;
            // In its cell with a block to spare all round (so nothing touches anything else, and it all stays in the region).
            int x = rx * SPAN + cx * CELL + 1 + r.nextInt(CELL - 2 - size[0] + 1);
            int z = rz * SPAN + cz * CELL + 1 + r.nextInt(CELL - 2 - size[2] + 1);
            int y = cy * LAYER + 1 + r.nextInt(Math.max(1, LAYER - 2 - Math.min(tall, LAYER - 2) + 1));
            int facing = kind == Kind.BELL ? hatch(r) : r.nextInt(4);
            out.add(new Thing(kind, x, y, z, Math.min(length, LAYER - 2 - size[1]), facing, r.nextLong()));
        }
        return List.copyOf(out);
    }

    private static int hatch(SeededRandom r) {
        double h = r.nextDouble();
        return h < 0.30 ? HATCH_PASSAGE : h < 0.38 ? HATCH_EXIT : h < 0.78 ? HATCH_LOCKED : HATCH_NONE;
    }

    /** A thing's footprint and body height (x, y, z), before its chain. A lifeboat is square-cut to fit either way. */
    static int[] size(Kind kind) {
        return switch (kind) {
            case BELL -> new int[] {7, 8, 7};
            case LIFEBOAT -> new int[] {7, 4, 7};
            case BLADDERS, LAMP -> new int[] {3, 1, 3};
            case BUOY -> new int[] {3, 4, 3};
        };
    }

    /** Receives a thing's blocks, relative to its corner. */
    @FunctionalInterface
    interface Emit {
        void set(int dx, int dy, int dz, int tile);
    }

    static final int SHELL = Tile.of(Tile.BOILER, Tile.BOILER_SHELL), BAND = Tile.of(Tile.BOILER, Tile.BOILER_BAND),
            DECK = Tile.of(Tile.BOILER_FLOOR, 0), CHAIN = Tile.of(Tile.ABYSS_PROP, Tile.PROP_CHAIN),
            HULL = Tile.of(Tile.ABYSS_PROP, Tile.PROP_HULL), GUNWALE = Tile.of(Tile.ABYSS_PROP, Tile.PROP_GUNWALE),
            LAMP = Tile.of(Tile.ABYSS_PROP, Tile.PROP_LAMP), BLADDER = Tile.of(Tile.AIR_BLADDER, 0);

    static void draw(Thing t, Emit e) {
        switch (t.kind()) {
            case BELL -> bell(t, e);
            case LIFEBOAT -> lifeboat(t, e);
            case BLADDERS -> bladders(t, e);
            case LAMP -> lamp(t, e);
            case BUOY -> buoy(t, e);
        }
    }

    /**
     * A diving bell, seven across and eight high, hung on a chain: a riveted shell open at the bottom in a three by
     * three moon pool, a deck round it, five blocks of air inside. A bench, two caged bulbs, a gauge, portholes, lamps
     * round its crown that you see from far off, and now and then a hatch in its west wall.
     */
    static void bell(Thing t, Emit e) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            boolean corner = (x == 0 || x == 6) && (z == 0 || z == 6);
            if (corner) continue;
            boolean ring = x == 0 || x == 6 || z == 0 || z == 6;
            boolean pool = x >= 2 && x <= 4 && z >= 2 && z <= 4;
            if (ring) e.set(x, 0, z, BAND);
            else if (!pool) e.set(x, 0, z, DECK);
            for (int y = 1; y <= 5; y++) e.set(x, y, z, ring ? SHELL : Tile.AIR);
            e.set(x, 6, z, SHELL);
            if (x >= 2 && x <= 4 && z >= 2 && z <= 4) e.set(x, 7, z, BAND);
        }
        // Inside: portholes looking out, bulbs on the walls, a bench, a gauge over the hatch.
        e.set(3, 3, 0, Tile.piece(Tile.POOL_FIXTURE, Tile.S, Tile.POOL_PORTHOLE));
        e.set(3, 3, 6, Tile.piece(Tile.POOL_FIXTURE, Tile.N, Tile.POOL_PORTHOLE));
        e.set(6, 3, 3, Tile.piece(Tile.POOL_FIXTURE, Tile.W, Tile.POOL_PORTHOLE));
        e.set(2, 4, 1, Tile.of(Tile.CAGED_LAMP, Tile.S | (Tile.LAMP_ON << 2)));
        e.set(4, 4, 5, Tile.of(Tile.CAGED_LAMP, Tile.N | (Tile.LAMP_ON << 2)));
        e.set(5, 1, 3, Tile.piece(Tile.MALL_DECOR, Tile.W, Tile.DECOR_BENCH));
        e.set(1, 3, 3, Tile.of(Tile.VALVE, Tile.E));
        // Lamps in its crown, shining out into the water.
        e.set(3, 6, 0, Tile.piece(Tile.POOL_FIXTURE, Tile.N, Tile.POOL_LAMP));
        e.set(3, 6, 6, Tile.piece(Tile.POOL_FIXTURE, Tile.S, Tile.POOL_LAMP));
        e.set(0, 6, 3, Tile.piece(Tile.POOL_FIXTURE, Tile.W, Tile.POOL_LAMP));
        e.set(6, 6, 3, Tile.piece(Tile.POOL_FIXTURE, Tile.E, Tile.POOL_LAMP));
        // The hatch: a riveted door in the west wall, facing in. Like every door down here, you have to try it.
        if (t.facing() != HATCH_NONE) {
            int kind = t.facing() == HATCH_EXIT ? 1 : t.facing() == HATCH_PASSAGE ? 2 : 0;
            e.set(0, 1, 3, Tile.door(false, Tile.E, kind, Tile.STYLE_BOILER));
            e.set(0, 2, 3, Tile.door(true, Tile.E, kind, Tile.STYLE_BOILER));
        }
        for (int y = 8; y < 8 + t.length(); y++) e.set(3, y, 3, CHAIN);
    }

    /**
     * A lifeboat floating upside down, seven long and four wide (turned to run along x or z), with a pocket of air
     * trapped under its hull: two blocks high, five by two, open to the water underneath. A lamp set in each side.
     */
    static void lifeboat(Thing t, Emit e) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit r = alongZ ? (dx, dy, dz, tile) -> e.set(dz, dy, dx, tile) : e;
        for (int x = 0; x < 7; x++) for (int z = 0; z < 4; z++) {
            boolean corner = (x == 0 || x == 6) && (z == 0 || z == 3);
            if (corner) continue;
            boolean ring = x == 0 || x == 6 || z == 0 || z == 3;
            if (ring) r.set(x, 0, z, GUNWALE);
            for (int y = 1; y <= 2; y++) r.set(x, y, z, ring ? HULL : Tile.AIR);
            r.set(x, 3, z, HULL);
        }
        // A lamp in each side, shining out (the way you find one in the dark).
        r.set(3, 2, 0, Tile.piece(Tile.POOL_FIXTURE, alongZ ? Tile.W : Tile.N, Tile.POOL_LAMP));
        r.set(3, 2, 3, Tile.piece(Tile.POOL_FIXTURE, alongZ ? Tile.E : Tile.S, Tile.POOL_LAMP));
    }

    /** A chain from nowhere to nowhere, pale air bladders clinging to it every few blocks. */
    static void bladders(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        for (int y = 0; y < t.length(); y++) e.set(1, y, 1, CHAIN);
        for (int y = 2 + r.nextInt(3); y < t.length() - 1; y += 3 + r.nextInt(3)) {
            int side = r.nextInt(4);
            e.set(1 + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), y, 1 + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0), BLADDER);
        }
    }

    /** A lamp hung on a long chain, a light in the dark you see before anything round it. */
    static void lamp(Thing t, Emit e) {
        e.set(1, 0, 1, LAMP);
        for (int y = 1; y <= t.length(); y++) e.set(1, y, 1, CHAIN);
    }

    /** A buoy in red and white bands, moored on a chain hanging under it into nothing. */
    static void buoy(Thing t, Emit e) {
        int red = Tile.of(Tile.ABYSS_PROP, Tile.PROP_BUOY_RED), white = Tile.of(Tile.ABYSS_PROP, Tile.PROP_BUOY_WHITE);
        int base = t.length();
        for (int y = 0; y < base; y++) e.set(1, y, 1, CHAIN);
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
            boolean corner = (x != 1) && (z != 1);
            if (corner) continue;
            e.set(x, base, z, red);
            e.set(x, base + 1, z, white);
            e.set(x, base + 2, z, red);
        }
        e.set(1, base + 3, 1, white);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        for (int x = x0; x < x0 + sizeX; x++) for (int z = z0; z < z0 + sizeZ; z++)
            for (int y = 0; y < HEIGHT; y++) out.set(x, y, z, WATER);
        for (int rx = regionOf(x0); rx <= regionOf(x0 + sizeX - 1); rx++) {
            for (int rz = regionOf(z0); rz <= regionOf(z0 + sizeZ - 1); rz++) {
                for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
                    draw(t, (dx, dy, dz, tile) -> {
                        int x = t.x() + dx, z = t.z() + dz;
                        if (x < x0 || x >= x0 + sizeX || z < z0 || z >= z0 + sizeZ) return;
                        for (int y = Math.floorMod(t.y() + dy, PERIOD); y < HEIGHT; y += PERIOD) out.set(x, y, z, tile);
                    });
                }
            }
        }
    }

    @Override
    public int tile(int x, int y, int z, Epochs epochs) {
        if (y < 0 || y >= HEIGHT) return Tile.FILLER;
        int[] got = {WATER};
        int rx = regionOf(x), rz = regionOf(z), ly = Math.floorMod(y, PERIOD);
        for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
            draw(t, (dx, dy, dz, tile) -> {
                if (t.x() + dx == x && t.z() + dz == z && Math.floorMod(t.y() + dy, PERIOD) == ly) got[0] = tile;
            });
        }
        return got[0];
    }

    /**
     * Arriving (through the Pool Rooms' drain, or a test command): in the water just under a diving bell's moon pool
     * near the middle of the level, two strokes from air. Feet x, y, z.
     */
    @Override
    public int[] arrival(long salt, Epochs epochs) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt));
        for (int tries = 0; tries < 64; tries++) {
            int rx = r.nextInt(-ARRIVE_REACH, ARRIVE_REACH + 1), rz = r.nextInt(-ARRIVE_REACH, ARRIVE_REACH + 1);
            for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
                if (t.kind() != Kind.BELL) continue;
                int y = under(t);
                if (y >= 0) return new int[] {t.x() + 3, y, t.z() + 3};
            }
        }
        return new int[] {0, HEIGHT / 2, 0}; // open water; nothing near (in practice never)
    }

    /** The feet height three blocks under a bell's moon pool, in the copy of it between the fold lines, or -1. */
    public static int under(Thing bell) {
        for (int y = bell.y() - 3; y < HEIGHT; y += PERIOD) {
            if (y >= LOW + 2 && y + 10 < HIGH) return y;
        }
        return -1;
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int rx = regionOf(x), rz = regionOf(z);
        return String.format("Abyss: region %d, %d (epoch %d), %d down the loop, air %.0f%%", rx, rz, epochs.epoch(rx, rz),
                Math.floorMod(y, PERIOD), air(rx, rz) * 100);
    }
}
