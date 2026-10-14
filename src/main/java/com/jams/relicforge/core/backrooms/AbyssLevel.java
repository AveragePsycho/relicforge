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
 *
 * <p><b>Step 2.</b> More in the cells: pump halls (dry machine rooms full of air), sunken floors (a broken-off slab of
 * another level, flooded and tilted), a few cables, a lone chandelier. Some regions are a cable forest or a chandelier
 * field (most of their cells hung with cables, or with chandeliers). And now and then a region's middle column of cells
 * holds something that runs right round the loop: the Riser (a lift shaft in a concrete column, a landing every
 * {@link #LAYER} blocks, a lift car at each) or an anchor chain (links as big as a house, an anchor once a loop).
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
    public static final int CELLS = 3, CELL = SPAN / CELLS, LAYERS = 6, LAYER = PERIOD / LAYERS;
    /** Air sources thin out over this many blocks from the middle, to {@link #AIR_FLOOR} of what's there. */
    static final double AIR_REACH = 1500, AIR_FLOOR = 0.3;
    /** Arrivals are always within this many regions of the middle. */
    static final int ARRIVE_REACH = 3;

    static final int WATER = Tile.of(Tile.WATER, 0);

    /** What a cell can hold. */
    public enum Kind { BELL, LIFEBOAT, BLADDERS, LAMP, BUOY, PUMP_HALL, SUNKEN, CABLES, CHANDELIERS, RISER, ANCHOR }

    /** What a region's middle column of cells holds, right round the loop (step 2): nothing, the Riser, an anchor chain. */
    static final double RISER_CHANCE = 0.06, ANCHOR_CHANCE = 0.06;
    /** How often a region is a cable forest or a chandelier field, and how many of such a region's cells it takes. */
    static final double CABLE_FOREST = 0.12, CHANDELIER_FIELD = 0.10, THEMED_CELLS = 0.8;
    /** The levels a sunken floor can be broken off (a {@link Kind#SUNKEN}'s facing). */
    static final String[] SUNK_FROM = {"lobby", "hotel", "mall", "school", "parkade", "library"};

    /**
     * One thing in the water: its kind, its corner (x, z in the world, y in the loop, 0 to PERIOD - 1), a length
     * (a chain's), a facing or flag, and its own seed.
     */
    public record Thing(Kind kind, int x, int y, int z, int length, int facing, long seed) {}

    /** What a bell's hatch is: none, locked, the way to the Pool Rooms (a passage), the way out. */
    public static final int HATCH_NONE = 0, HATCH_LOCKED = 1, HATCH_PASSAGE = 2, HATCH_EXIT = 3;

    private final long seed, worldSeed;
    private final Map<Long, List<Thing>> cache = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<Thing>> e) {
            return size() > 512;
        }
    };

    public AbyssLevel(long worldSeed) {
        this.seed = Seeds.combine(worldSeed, Seeds.ofString("abyss"));
        this.worldSeed = worldSeed;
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
        SeededRandom g = regionRandom(rx, rz, epoch);
        Kind[] kinds = regionKinds(g);
        Kind column = kinds[0], theme = kinds[1];
        if (column != null) {
            int[] size = size(column);
            int x = rx * SPAN + CELL + 1 + g.nextInt(CELL - 2 - size[0] + 1);
            int z = rz * SPAN + CELL + 1 + g.nextInt(CELL - 2 - size[2] + 1);
            out.add(new Thing(column, x, 0, z, PERIOD, column == Kind.ANCHOR ? g.nextInt(LINKS - 3) : 0, g.nextLong()));
        }
        for (int cx = 0; cx < CELLS; cx++) for (int cz = 0; cz < CELLS; cz++) for (int cy = 0; cy < LAYERS; cy++) {
            if (column != null && cx == 1 && cz == 1) continue;
            long s = Seeds.combine(Seeds.combine(seed, Seeds.combine(rx, rz)), Seeds.combine(epoch, (cx * CELLS + cz) * LAYERS + cy));
            SeededRandom r = new SeededRandom(s);
            double roll = r.nextDouble();
            Kind kind;
            if (theme != null && new SeededRandom(Seeds.combine(s, THEME_SALT)).chance(THEMED_CELLS)) kind = theme;
            else if ((roll -= 0.06 * air) < 0) kind = Kind.BELL;
            else if ((roll -= 0.13 * air) < 0) kind = Kind.LIFEBOAT;
            else if ((roll -= 0.08 + 0.12 * air) < 0) kind = Kind.BLADDERS;
            else if ((roll -= 0.12) < 0) kind = Kind.LAMP;
            else if ((roll -= 0.06) < 0) kind = Kind.BUOY;
            else if ((roll -= 0.035 * air) < 0) kind = Kind.PUMP_HALL;
            else if ((roll -= 0.045) < 0) kind = Kind.SUNKEN;
            else if ((roll -= 0.05) < 0) kind = Kind.CABLES;
            else if ((roll -= 0.03) < 0) kind = Kind.CHANDELIERS;
            else continue;
            int[] size = size(kind);
            int length = switch (kind) {
                case BLADDERS -> r.nextInt(12, 40);
                case LAMP -> r.nextInt(8, 32);
                case BELL -> r.nextInt(6, 24);
                case BUOY -> r.nextInt(6, 20);
                // How many cables or chandeliers: a forest's or a field's cells are thick with them, a lone cell has a few.
                case CABLES -> kind == theme ? r.nextInt(14, 28) : r.nextInt(3, 7);
                case CHANDELIERS -> kind == theme ? r.nextInt(2, 5) : 1;
                default -> 0;
            };
            if (kind == Kind.BELL || kind == Kind.BLADDERS || kind == Kind.LAMP || kind == Kind.BUOY)
                length = Math.min(length, LAYER - 2 - size[1]);
            int tall = extent(kind, length)[1];
            // In its cell with a block to spare all round (so nothing touches anything else, and it all stays in the region).
            int x = rx * SPAN + cx * CELL + 1 + r.nextInt(CELL - 2 - size[0] + 1);
            int z = rz * SPAN + cz * CELL + 1 + r.nextInt(CELL - 2 - size[2] + 1);
            int y = cy * LAYER + 1 + r.nextInt(Math.max(1, LAYER - 2 - Math.min(tall, LAYER - 2) + 1));
            int facing = switch (kind) {
                case BELL -> hatch(r);
                case PUMP_HALL -> pumpHatch(r) | (r.nextInt(2) << 2);
                case SUNKEN -> r.nextInt(SUNK_FROM.length);
                default -> r.nextInt(4);
            };
            out.add(new Thing(kind, x, y, z, length, facing, r.nextLong()));
        }
        return List.copyOf(out);
    }

    private SeededRandom regionRandom(int rx, int rz, int epoch) {
        return new SeededRandom(Seeds.combine(Seeds.combine(seed, REGION_SALT), Seeds.combine(Seeds.combine(rx, rz), epoch)));
    }

    /** A region's middle column (RISER, ANCHOR or null) and its theme (CABLES, CHANDELIERS or null), from its own random. */
    private static Kind[] regionKinds(SeededRandom g) {
        double f = g.nextDouble(), th = g.nextDouble();
        return new Kind[] {f < RISER_CHANCE ? Kind.RISER : f < RISER_CHANCE + ANCHOR_CHANCE ? Kind.ANCHOR : null,
                th < CABLE_FOREST ? Kind.CABLES : th < CABLE_FOREST + CHANDELIER_FIELD ? Kind.CHANDELIERS : null};
    }

    private static final long REGION_SALT = Seeds.ofString("abyss_region"), THEME_SALT = Seeds.ofString("abyss_theme");

    private static int hatch(SeededRandom r) {
        double h = r.nextDouble();
        return h < 0.30 ? HATCH_PASSAGE : h < 0.38 ? HATCH_EXIT : h < 0.78 ? HATCH_LOCKED : HATCH_NONE;
    }

    /** A pump hall's hatch (Q99: sometimes the way out). */
    private static int pumpHatch(SeededRandom r) {
        double h = r.nextDouble();
        return h < 0.35 ? HATCH_PASSAGE : h < 0.5 ? HATCH_EXIT : h < 0.8 ? HATCH_LOCKED : HATCH_NONE;
    }

    /** A thing's footprint and body height (x, y, z), before its chain. A lifeboat or pump hall is square-cut to fit either way. */
    static int[] size(Kind kind) {
        return switch (kind) {
            case BELL -> new int[] {7, 8, 7};
            case LIFEBOAT -> new int[] {7, 4, 7};
            case BLADDERS, LAMP -> new int[] {3, 1, 3};
            case BUOY -> new int[] {3, 4, 3};
            case PUMP_HALL -> new int[] {17, 9, 17};
            case SUNKEN -> new int[] {SUNK_W, SUNK_TALL, SUNK_W};
            case CABLES, CHANDELIERS -> new int[] {CELL - 2, LAYER - 2, CELL - 2};
            case RISER -> new int[] {18, PERIOD, 13};
            case ANCHOR -> new int[] {19, PERIOD, 19};
        };
    }

    /** The box a thing's blocks fill (x, y, z from its corner), chain and all. */
    static int[] extent(Kind kind, int length) {
        int[] s = size(kind);
        return switch (kind) {
            case BELL -> new int[] {s[0], s[1] + length, s[2]};
            case BLADDERS -> new int[] {s[0], length, s[2]};
            case LAMP -> new int[] {s[0], length + 1, s[2]};
            case BUOY -> new int[] {s[0], length + s[1], s[2]};
            default -> s;
        };
    }

    /** Receives a thing's blocks, relative to its corner. */
    @FunctionalInterface
    public interface Emit {
        void set(int dx, int dy, int dz, int tile);
    }

    static final int SHELL = Tile.of(Tile.BOILER, Tile.BOILER_SHELL), BAND = Tile.of(Tile.BOILER, Tile.BOILER_BAND),
            DECK = Tile.of(Tile.BOILER_FLOOR, 0), CHAIN = Tile.of(Tile.ABYSS_PROP, Tile.PROP_CHAIN),
            HULL = Tile.of(Tile.ABYSS_PROP, Tile.PROP_HULL), GUNWALE = Tile.of(Tile.ABYSS_PROP, Tile.PROP_GUNWALE),
            LAMP = Tile.of(Tile.ABYSS_PROP, Tile.PROP_LAMP), BLADDER = Tile.of(Tile.AIR_BLADDER, 0),
            CABLE = Tile.of(Tile.ABYSS_PROP, Tile.PROP_CABLE), IRON = Tile.of(Tile.ABYSS_PROP, Tile.PROP_IRON),
            DRY_CHAIN = Tile.of(Tile.ABYSS_PROP, Tile.PROP_CHAIN | Tile.PROP_DRY), GRATE = Tile.of(Tile.GRATE, 0);

    public void draw(Thing t, Emit e) {
        switch (t.kind()) {
            case BELL -> bell(t, e);
            case LIFEBOAT -> lifeboat(t, e);
            case BLADDERS -> bladders(t, e);
            case LAMP -> lamp(t, e);
            case BUOY -> buoy(t, e);
            case PUMP_HALL -> pumpHall(t, e);
            case SUNKEN -> sunken(t, e);
            case CABLES -> cables(t, e);
            case CHANDELIERS -> chandeliers(t, e);
            case RISER -> riser(t, e);
            case ANCHOR -> anchor(t, e);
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

    // ---- step 2 ---------------------------------------------------------------------------------------------

    static final int SUNK_W = 13, SUNK_TALL = 22;
    /** The anchor chain's links: one every LINK_PITCH blocks up the loop (an even number of them, so they alternate right round). */
    static final int LINK_PITCH = 12, LINKS = PERIOD / LINK_PITCH;

    /** A quick hash of a seed and three numbers, 0 (inclusive) to 1. */
    static double hash(long s, int a, int b, int c) {
        long z = s ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL) ^ (c * 0x165667B19E3779F9L);
        return (Seeds.mix(z) >>> 11) * 0x1.0p-53;
    }

    static int concrete(long s, int x, int y, int z) {
        double h = hash(s, x, y, z);
        return Tile.of(Tile.CONCRETE, h < 0.12 ? 1 : h < 0.16 ? 2 : 0);
    }

    /** A lamp's state: mostly lit, now and then flickering or dead. */
    static int lampState(double h) {
        return h < 0.1 ? Tile.LAMP_DEAD : h < 0.25 ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
    }

    static int caged(int facing, int state) {
        return Tile.of(Tile.CAGED_LAMP, facing | (state << 2));
    }

    static int poolLamp(int facing) {
        return Tile.piece(Tile.POOL_FIXTURE, facing, Tile.POOL_LAMP);
    }

    static int porthole(int facing) {
        return Tile.piece(Tile.POOL_FIXTURE, facing, Tile.POOL_PORTHOLE);
    }

    /**
     * A pump hall: a dry machine room in the Boiler Rooms' brick, seventeen by eleven, its air held in by a moon pool in
     * its floor (the way in, from below). Two pumps with their flywheels, valves, pipes under the ceiling, caged bulbs,
     * portholes down its long walls, lamps outside so you find it in the dark, and sometimes a hatch in its far end (Q99).
     * Facing bits 0-1 its hatch, bit 2 turned to run along z.
     */
    static void pumpHall(Thing t, Emit e) {
        boolean alongZ = (t.facing() & 4) != 0;
        int hatch = t.facing() & 3;
        Emit r = alongZ ? (dx, dy, dz, tile) -> e.set(dz, dy, dx, tile) : e;
        java.util.function.IntUnaryOperator f = alongZ ? d -> 3 - d : d -> d; // turning x into z turns the facings with it
        long s = t.seed();
        final int L = 17, W = 11, H = 8;
        for (int x = 0; x < L; x++) for (int z = 0; z < W; z++) {
            boolean wall = x == 0 || x == L - 1 || z == 0 || z == W - 1;
            boolean pool = x >= 2 && x <= 3 && z >= 4 && z <= 6;
            double h = hash(s, x, 0, z);
            if (wall) r.set(x, 0, z, Tile.of(Tile.BRICK, 1));
            else if (!pool) r.set(x, 0, z, Tile.of(Tile.BOILER_FLOOR, h < 0.25 ? 1 : 0));
            for (int y = 1; y < H; y++) {
                double b = hash(s, x, y, z);
                r.set(x, y, z, wall ? Tile.of(Tile.BRICK, b < 0.2 ? 1 : b < 0.35 ? 2 : 0) : Tile.AIR);
            }
            r.set(x, H, z, Tile.of(Tile.CONCRETE, h < 0.3 ? 1 : 0));
        }
        // Portholes down both long walls, pipes along the top of them.
        for (int x = 4; x < L - 2; x += 3) {
            r.set(x, 3, 0, porthole(f.applyAsInt(Tile.S)));
            r.set(x, 3, W - 1, porthole(f.applyAsInt(Tile.N)));
        }
        for (int x = 1; x < L - 1; x++) {
            r.set(x, H - 1, 1, Tile.of(Tile.PIPES, f.applyAsInt(Tile.S)));
            r.set(x, H - 1, W - 2, Tile.of(Tile.PIPES, f.applyAsInt(Tile.N)));
        }
        // The pumps: riveted drums two by two, a glowing firebox, a flue up to the ceiling, a flywheel, a valve.
        for (int px : new int[] {6, 10}) {
            for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
                r.set(px + dx, 1, 4 + dz, Tile.of(Tile.BOILER, Tile.BOILER_BAND | (f.applyAsInt(Tile.S) << 3)));
                r.set(px + dx, 2, 4 + dz, Tile.of(Tile.BOILER, Tile.BOILER_SHELL | (f.applyAsInt(Tile.S) << 3)));
                r.set(px + dx, 3, 4 + dz, Tile.of(Tile.BOILER, Tile.BOILER_SHELL | (f.applyAsInt(Tile.S) << 3)));
                r.set(px + dx, 4, 4 + dz, Tile.of(Tile.BOILER, Tile.BOILER_BAND | (f.applyAsInt(Tile.S) << 3)));
            }
            r.set(px, 2, 5, Tile.of(Tile.BOILER, Tile.BOILER_FIREBOX | (f.applyAsInt(Tile.S) << 3)));
            for (int y = 5; y < H; y++) r.set(px + 1, y, 4, Tile.of(Tile.BOILER, Tile.BOILER_FLUE | (f.applyAsInt(Tile.S) << 3)));
            r.set(px - 1, 1, 4, Tile.piece(Tile.MACHINE, f.applyAsInt(Tile.E), Tile.MACH_FLYWHEEL));
            r.set(px, 3, 3, Tile.of(Tile.VALVE, f.applyAsInt(Tile.N)));
        }
        r.set(13, 1, 1, Tile.piece(Tile.MACHINE, f.applyAsInt(Tile.S), Tile.MACH_CABINET));
        r.set(14, 1, 1, Tile.piece(Tile.MACHINE, f.applyAsInt(Tile.S), Tile.MACH_CABINET));
        r.set(5, 1, W - 2, Tile.piece(Tile.MALL_DECOR, f.applyAsInt(Tile.N), Tile.DECOR_BENCH));
        r.set(13, 2, W - 2, Tile.of(Tile.VALVE, f.applyAsInt(Tile.N)));
        // Bulbs on the walls inside; lamps on the walls outside.
        r.set(1, 5, 5, caged(f.applyAsInt(Tile.E), lampState(hash(s, 1, 5, 5))));
        r.set(L - 2, 5, 3, caged(f.applyAsInt(Tile.W), lampState(hash(s, 15, 5, 3))));
        r.set(8, 5, 1, caged(f.applyAsInt(Tile.S), lampState(hash(s, 8, 5, 1))));
        r.set(8, 5, W - 2, caged(f.applyAsInt(Tile.N), lampState(hash(s, 8, 5, 9))));
        r.set(0, 5, 3, poolLamp(f.applyAsInt(Tile.W)));
        r.set(L - 1, 5, 8, poolLamp(f.applyAsInt(Tile.E)));
        r.set(12, 5, 0, poolLamp(f.applyAsInt(Tile.N)));
        r.set(4, 5, W - 1, poolLamp(f.applyAsInt(Tile.S)));
        if (hatch != HATCH_NONE) {
            int kind = hatch == HATCH_EXIT ? 1 : hatch == HATCH_PASSAGE ? 2 : 0;
            r.set(L - 1, 1, 5, Tile.door(false, f.applyAsInt(Tile.W), kind, Tile.STYLE_BOILER));
            r.set(L - 1, 2, 5, Tile.door(true, f.applyAsInt(Tile.W), kind, Tile.STYLE_BOILER));
        }
    }

    /**
     * A sunken floor: a slab of another level (its facing says which) broken off and hanging in the water at a tilt,
     * flooded, its furniture still in place, the concrete it broke away with under it, its edges ragged and its
     * ceiling half fallen in. Cut from that level's own plan, so it's drawn in that level's own tiles.
     */
    void sunken(Thing t, Emit e) {
        int[] slab = slab(t);
        int h = slab.length / (SUNK_W * SUNK_W);
        SeededRandom r = new SeededRandom(t.seed());
        double kx = r.nextDouble(-0.4, 0.4), kz = r.nextDouble(-0.4, 0.4);
        if (Math.abs(kx) < 0.15 && Math.abs(kz) < 0.15) kx = kx < 0 ? -0.3 : 0.3;
        double c = (SUNK_W - 1) / 2.0, radius = r.nextDouble(5.2, 6.4);
        int lo = (int) Math.floor(Math.min(0, kx * (SUNK_W - 1)) + Math.min(0, kz * (SUNK_W - 1)));
        long s = t.seed();
        for (int x = 0; x < SUNK_W; x++) for (int z = 0; z < SUNK_W; z++) {
            double d = Math.hypot(x - c, z - c), edge = radius - 1.6 + 2.2 * hash(s, x, -1, z);
            if (d > edge) continue;
            int o = (int) Math.round(kx * x + kz * z) - lo;
            e.set(x, o, z, Tile.of(Tile.CONCRETE, 2));
            e.set(x, o + 1, z, Tile.of(Tile.CONCRETE, 1));
            for (int y = 0; y < h; y++) {
                int tile = slab[(y * SUNK_W + z) * SUNK_W + x];
                if (tile == Tile.AIR) continue;
                if (y == h - 1 && hash(s, x, y, z) < 0.35) continue; // the ceiling, half fallen in
                if (y >= h - 2 && d > edge - 1.5 && hash(s, x, y + 7, z) < 0.6) continue; // its top edges crumbled
                e.set(x, o + 2 + y, z, tile);
            }
        }
    }

    private final LevelPlan[] sources = new LevelPlan[SUNK_FROM.length];
    private final Map<Long, int[]> slabs = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, int[]> e) {
            return size() > 64;
        }
    };

    private LevelPlan source(int i) {
        synchronized (sources) {
            if (sources[i] == null) sources[i] = switch (SUNK_FROM[i]) {
                case "lobby" -> new BackroomsLayout(worldSeed);
                case "hotel" -> new HotelLevel(worldSeed);
                case "mall" -> new MallLevel(worldSeed);
                case "school" -> new SchoolLevel(worldSeed);
                case "parkade" -> new ParkadeLevel(worldSeed);
                default -> new LibraryLevel(worldSeed);
            };
            return sources[i];
        }
    }

    /**
     * A sunken floor's slab, SUNK_W square: one storey of its level from the floor to the ceiling, flooded (air left as
     * AIR here, meaning nothing: the water is already there), its doors gone (open doorways), everything else
     * {@link Tile#SUNK}. Indexed (y * SUNK_W + z) * SUNK_W + x.
     */
    int[] slab(Thing t) {
        synchronized (slabs) {
            int[] got = slabs.get(t.seed());
            if (got != null) return got;
        }
        int[] made = cut(source(t.facing()), new SeededRandom(Seeds.combine(t.seed(), SLAB_SALT)));
        synchronized (slabs) {
            slabs.put(t.seed(), made);
        }
        return made;
    }

    private static final long SLAB_SALT = Seeds.ofString("abyss_slab");

    static int[] cut(LevelPlan from, SeededRandom r) {
        final int w = SUNK_W, h = from.height(), span = from.span();
        int[] col = new int[w * w * h];
        int y0 = 0, y1 = 4;
        for (int tries = 0; tries < 4; tries++) {
            int sx = r.nextInt(-40, 40) * span + r.nextInt(span), sz = r.nextInt(-40, 40) * span + r.nextInt(span);
            java.util.Arrays.fill(col, Tile.FILLER);
            from.fill(sx, sz, w, w, Epochs.NONE, (x, y, z, tile) -> {
                if (y >= 0 && y < h) col[(y * w + (z - sz)) * w + (x - sx)] = tile;
            });
            // The floor: the height where most columns have something solid under two blocks of room.
            int best = -1;
            for (int y = 0; y + 2 < h; y++) {
                int n = 0;
                for (int i = 0; i < w * w; i++)
                    if (!Tile.open(col[y * w * w + i]) && Tile.open(col[(y + 1) * w * w + i]) && Tile.open(col[(y + 2) * w * w + i])) n++;
                if (n > best) { best = n; y0 = y; }
            }
            // The ceiling: the lowest height over that where the most columns stop being open.
            best = -1;
            y1 = Math.min(h - 1, y0 + 4);
            for (int y = y0 + 3; y <= Math.min(h - 1, y0 + 8); y++) {
                int n = 0;
                for (int i = 0; i < w * w; i++) if (!Tile.open(col[y * w * w + i]) && Tile.open(col[(y - 1) * w * w + i])) n++;
                if (n > best) { best = n; y1 = y; }
            }
            int open = 0;
            for (int y = y0 + 1; y < y1; y++) for (int i = 0; i < w * w; i++) if (Tile.open(col[y * w * w + i])) open++;
            if (open * 3 >= w * w * (y1 - y0 - 1)) break; // a room, not the inside of a wall
        }
        int[] out = new int[w * w * (y1 - y0 + 1)];
        for (int y = y0; y <= y1; y++) for (int i = 0; i < w * w; i++) {
            int tile = col[y * w * w + i], k = Tile.kind(tile);
            boolean gone = k == Tile.AIR || k == Tile.WATER || k == Tile.DOOR_LOWER || k == Tile.DOOR_UPPER || k == Tile.ROOM_DOOR;
            out[(y - y0) * w * w + i] = gone ? Tile.AIR : Tile.sunk(tile);
        }
        return out;
    }

    /**
     * Cables: black cables and chains hanging from nowhere, some the whole height of the cell, the rest stopping short
     * with a bare bulb on the end, lit or dead. The Abyss's kelp. A cable forest's cells are thick with them.
     */
    static void cables(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        int top = LAYER - 3;
        for (int i = 0; i < t.length(); i++) {
            int x = r.nextInt(CELL - 2), z = r.nextInt(CELL - 2);
            boolean whole = r.chance(0.4);
            int y0 = whole ? 0 : r.nextInt(4, top - 6);
            int line = r.chance(0.6) ? CABLE : CHAIN;
            for (int y = y0; y <= top; y++) e.set(x, y, z, line);
            if (!whole && line == CABLE) {
                double b = r.nextDouble();
                if (b < 0.3) e.set(x, y0, z, Tile.of(Tile.ABYSS_PROP, Tile.PROP_BULB));
                else if (b < 0.6) e.set(x, y0, z, Tile.of(Tile.ABYSS_PROP, Tile.PROP_BULB_DEAD));
            }
        }
    }

    /**
     * Chandeliers: hotel chandeliers on long chains from nowhere, lit (a few flicker, a few are dead); half are grand,
     * five hung together, the middle one lowest. The brightest places in the Abyss.
     */
    static void chandeliers(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        int top = LAYER - 3;
        for (int i = 0; i < t.length(); i++) {
            int x = r.nextInt(2, CELL - 4), z = r.nextInt(2, CELL - 4), y = r.nextInt(4, 30);
            double h = r.nextDouble();
            int state = h < 0.08 ? Tile.LAMP_DEAD : h < 0.2 ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
            hang(e, x, y, z, top, state);
            if (r.chance(0.5)) {
                hang(e, x + 2, y + 2, z, top, state);
                hang(e, x - 2, y + 2, z, top, state);
                hang(e, x, y + 2, z + 2, top, state);
                hang(e, x, y + 2, z - 2, top, state);
            }
        }
    }

    private static void hang(Emit e, int x, int y, int z, int top, int state) {
        e.set(x, y, z, Tile.sunk(Tile.of(Tile.CHANDELIER, state | Tile.HUNG)));
        for (int up = y + 1; up <= top; up++) e.set(x, up, z, CHAIN);
    }

    /**
     * The Riser: a lift shaft in a concrete column eleven blocks across inside, right round the loop. A landing every
     * {@link #LAYER} blocks, the same landing each time, a little different: its bulbs, what's left on it. At each a lift
     * car with its controls (they take you up a landing, or down one), and a way out through a little room on the column's
     * side whose floor opens on the water (the way in, too). A ladder up the south wall, with a grate to rest on every
     * twelve blocks. Portholes, and lamps on the outside so you see it coming.
     */
    static void riser(Thing t, Emit e) {
        long s = t.seed();
        for (int y = 0; y < PERIOD; y++) {
            for (int i = 0; i <= 12; i++) {
                e.set(0, y, i, concrete(s, 0, y, i));
                e.set(12, y, i, concrete(s, 12, y, i));
                e.set(i, y, 0, concrete(s, i, y, 0));
                e.set(i, y, 12, concrete(s, i, y, 12));
            }
            for (int x = 1; x <= 11; x++) for (int z = 1; z <= 11; z++) e.set(x, y, z, Tile.AIR);
            e.set(8, y, 11, Tile.of(Tile.POOL_LADDER, Tile.N));
        }
        for (int k = 0; k < LAYERS; k++) {
            int lf = k * LAYER;
            double rk = hash(s, k, 0, 99);
            // The landing's floor, the lift car's grate in it (the car waits at every landing), the ladder through it.
            for (int x = 1; x <= 11; x++) for (int z = 1; z <= 11; z++) {
                if (x == 8 && z == 11) continue;
                boolean well = x <= 5 && z >= 4 && z <= 8;
                e.set(x, lf, z, well ? GRATE : Tile.of(Tile.BOILER_FLOOR, hash(s, x, lf, z) < 0.3 ? 1 : 0));
            }
            for (int x = 1; x <= 5; x++) {
                e.set(x, lf + 1, 4, Tile.of(Tile.RAILING, Tile.N));
                e.set(x, lf + 1, 8, Tile.of(Tile.RAILING, Tile.S));
                for (int z = 4; z <= 8; z++) e.set(x, lf + 4, z, GRATE);
            }
            e.set(1, lf + 1, 6, Tile.of(Tile.ABYSS_PROP, Tile.PROP_LIFT));
            e.set(1, lf + 3, 5, caged(Tile.E, Tile.LAMP_ON));
            for (int y = lf + 5; y < lf + LAYER; y++) e.set(3, y, 6, DRY_CHAIN);
            // Grates to rest on beside the ladder.
            for (int up = 12; up < LAYER; up += 12) for (int x = 7; x <= 9; x++) for (int z = 9; z <= 10; z++) e.set(x, lf + up, z, GRATE);
            // The way out: a doorway in the east wall into a little room on the column's side, open to the water below.
            e.set(12, lf + 1, 6, Tile.AIR);
            e.set(12, lf + 2, 6, Tile.AIR);
            for (int x = 13; x <= 17; x++) for (int z = 4; z <= 8; z++) {
                boolean wall = x == 17 || z == 4 || z == 8;
                boolean hole = !wall && x >= 14 && x <= 15;
                if (!hole) e.set(x, lf, z, wall ? concrete(s, x, lf, z) : Tile.of(Tile.BOILER_FLOOR, 1));
                for (int y = lf + 1; y <= lf + 3; y++) e.set(x, y, z, wall ? concrete(s, x, y, z) : Tile.AIR);
                e.set(x, lf + 4, z, concrete(s, x, lf + 4, z));
            }
            e.set(15, lf + 2, 4, porthole(Tile.S));
            e.set(15, lf + 2, 8, porthole(Tile.N));
            e.set(17, lf + 2, 6, poolLamp(Tile.E));
            e.set(16, lf + 3, 6, caged(Tile.W, lampState(hash(s, k, 1, 99))));
            // The landing's own bulbs, portholes and lamps; something left on it.
            e.set(6, lf + 3, 1, caged(Tile.S, lampState(hash(s, k, 2, 99))));
            e.set(11, lf + 3, 2, caged(Tile.W, lampState(hash(s, k, 3, 99))));
            e.set(6, lf + 24, 1, caged(Tile.S, lampState(hash(s, k, 4, 99))));
            e.set(8, lf + 2, 0, porthole(Tile.S));
            e.set(0, lf + 2, 2, porthole(Tile.E));
            e.set(8, lf + 14, 0, porthole(Tile.S));
            e.set(8, lf + 32, 0, porthole(Tile.S));
            // Lamps up its outside, a ring every twelve blocks (the way you see it from far off).
            for (int up = 3; up < LAYER; up += 12) {
                e.set(0, lf + up, 10, poolLamp(Tile.W));
                e.set(5, lf + up, 12, poolLamp(Tile.S));
                e.set(4, lf + up + 6, 0, poolLamp(Tile.N));
                e.set(12, lf + up + 6, 10, poolLamp(Tile.E));
            }
            switch ((int) (rk * 5)) {
                case 0 -> e.set(10, lf + 1, 1, Tile.piece(Tile.MALL_DECOR, Tile.S, Tile.DECOR_BENCH));
                case 1 -> {
                    e.set(11, lf + 2, 5, Tile.of(Tile.VALVE, Tile.W));
                    for (int z = 1; z <= 10; z++) e.set(11, lf + 5, z, Tile.of(Tile.PIPES, Tile.W));
                }
                case 2 -> e.set(9, lf + 1, 6, Tile.piece(Tile.MALL_DECOR, Tile.W, Tile.DECOR_WET_FLOOR));
                case 3 -> e.set(10, lf + 1, 2, Tile.piece(Tile.MALL_DECOR, Tile.S, Tile.DECOR_BIN));
                default -> { } // nothing, this time
            }
        }
    }

    /**
     * An anchor chain: links eighteen blocks tall and nine across, two thick, each turned square to the last, falling
     * right round the loop; once a loop, three links' worth of anchor hanging off the next (its shackle): the shank,
     * the stock across it near the top, the crown and two arms with their flukes. Its facing says which link.
     */
    static void anchor(Thing t, Emit e) {
        int c = 9, a = t.facing();
        for (int i = 0; i < LINKS; i++) if (i < a || i >= a + 3) {
            link(e, c, i * LINK_PITCH, (i & 1) == 0);
            // A lamp hung off every third link's corner, so there's something to see it by.
            if (i % 3 == 0) e.set((i & 1) == 0 ? c + 4 : c, i * LINK_PITCH, (i & 1) == 0 ? c : c + 4, LAMP);
        }
        int b = a * LINK_PITCH;
        for (int y = b + 6; y <= b + 37; y++) box(e, c - 1, y, c - 1, c + 1, y, c + 1);
        // The stock, across the arms, its ends swelling.
        box(e, c - 1, b + 30, c - 8, c + 1, b + 31, c + 8);
        box(e, c - 1, b + 29, c - 8, c + 1, b + 32, c - 7);
        box(e, c - 1, b + 29, c + 7, c + 1, b + 32, c + 8);
        e.set(c, b + 28, c - 8, LAMP); // lamps hung under the stock's ends
        e.set(c, b + 28, c + 8, LAMP);
        // The crown, and the arms rising from it to the flukes.
        box(e, c - 3, b + 6, c - 1, c + 3, b + 8, c + 1);
        for (int i = 0; i <= 6; i++) {
            int y = b + 7 + i, wide = i >= 4 ? 3 : 1;
            box(e, c - 3 - i, y, c - wide, c - 3 - i, y + 1, c + wide);
            box(e, c + 3 + i, y, c - wide, c + 3 + i, y + 1, c + wide);
        }
    }

    /** One link of the anchor chain, from y0 up, across x ({@code inX}) or across z, centred on c. */
    private static void link(Emit e, int c, int y0, boolean inX) {
        for (int u = -4; u <= 4; u++) for (int v = 0; v < 18; v++) {
            if (Math.abs(u) < 3 && v >= 2 && v < 16) continue; // the hole
            if (Math.abs(u) == 4 && (v == 0 || v == 17)) continue; // rounded corners
            for (int w = -1; w <= 1; w++) {
                if (inX) e.set(c + u, y0 + v, c + w, IRON);
                else e.set(c + w, y0 + v, c + u, IRON);
            }
        }
    }

    private static void box(Emit e, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) e.set(x, y, z, IRON);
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
            int[] ex = extent(t.kind(), t.length());
            if (x < t.x() || x >= t.x() + ex[0] || z < t.z() || z >= t.z() + ex[2]) continue;
            if (ex[1] < PERIOD && Math.floorMod(ly - t.y(), PERIOD) >= ex[1]) continue;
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
        Kind[] kinds = regionKinds(regionRandom(rx, rz, epochs.epoch(rx, rz)));
        return String.format("Abyss: region %d, %d (epoch %d), %d down the loop, air %.0f%%%s%s", rx, rz, epochs.epoch(rx, rz),
                Math.floorMod(y, PERIOD), air(rx, rz) * 100, kinds[0] == Kind.RISER ? ", the Riser" : kinds[0] == Kind.ANCHOR ? ", an anchor chain" : "",
                kinds[1] == Kind.CABLES ? ", a cable forest" : kinds[1] == Kind.CHANDELIERS ? ", a chandelier field" : "");
    }
}
