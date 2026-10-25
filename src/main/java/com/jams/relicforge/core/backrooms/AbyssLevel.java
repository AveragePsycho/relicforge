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
    public enum Kind {
        BELL, LIFEBOAT, BLADDERS, LAMP, BUOY, PUMP_HALL, SUNKEN, CABLES, CHANDELIERS, RISER, ANCHOR,
        /** Step 4: filter screens and the long things that take a row of cells (the Aquarium tunnel, drowned escalators). */
        SCREEN, AQUARIUM, ESCALATOR,
        /** Step 4: things in a cell. */
        WHALE_FALL, POOL, VENT,
        /** Step 5: the Leviathan's lair, a whole layer of its region. */
        SUMP
    }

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
    public boolean hasFolds() {
        return true;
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
        boolean[] taken = new boolean[CELLS * CELLS * LAYERS];
        // Step 4: a filter screen across the region (part of one running on through its neighbours) takes the middle row
        // of cells for its height, and the middle column with them (no Riser or anchor chain through a screen).
        Thing screen = screen(rx, rz);
        if (screen != null) {
            out.add(screen);
            column = null;
            boolean alongZ = (screen.facing() & 1) == 1;
            for (int k = 0; k < SCREEN_LAYERS; k++) for (int c = 0; c < CELLS; c++) {
                int cy = (screen.y() / LAYER + k) % LAYERS;
                taken[cell(alongZ ? 1 : c, alongZ ? c : 1, cy)] = true;
            }
        }
        // Step 5: the Sump takes a whole layer of its region, and the middle column with it.
        Thing sump = sump(rx, rz, epoch);
        if (sump != null) {
            out.add(sump);
            column = null;
            int cy = sump.y() / LAYER;
            for (int cx = 0; cx < CELLS; cx++) for (int cz = 0; cz < CELLS; cz++) taken[cell(cx, cz, cy)] = true;
        }
        if (column != null) {
            for (int cy = 0; cy < LAYERS; cy++) taken[cell(1, 1, cy)] = true;
            int[] size = size(column);
            int x = rx * SPAN + CELL + 1 + g.nextInt(CELL - 2 - size[0] + 1);
            int z = rz * SPAN + CELL + 1 + g.nextInt(CELL - 2 - size[2] + 1);
            out.add(new Thing(column, x, 0, z, PERIOD, column == Kind.ANCHOR ? g.nextInt(LINKS - 3) : 0, g.nextLong()));
        }
        // Step 4: now and then a long thing takes a whole row of cells in one layer: the Aquarium tunnel (air, so it thins
        // out far from the middle as the rest of the air does), a drowned escalator.
        for (Kind row : new Kind[] {Kind.AQUARIUM, Kind.ESCALATOR}) {
            double chance = row == Kind.AQUARIUM ? AQUARIUM_CHANCE * air : ESCALATOR_CHANCE;
            if (!g.chance(chance)) continue;
            boolean alongZ = g.chance(0.5);
            int line = g.nextInt(CELLS), cy = g.nextInt(LAYERS);
            boolean free = true;
            for (int c = 0; c < CELLS; c++) free &= !taken[cell(alongZ ? line : c, alongZ ? c : line, cy)];
            if (!free) continue;
            for (int c = 0; c < CELLS; c++) taken[cell(alongZ ? line : c, alongZ ? c : line, cy)] = true;
            int[] b = row == Kind.AQUARIUM ? new int[] {AQ_LEN, AQ_TALL, AQ_W} : new int[] {ESC_LEN, ESC_TALL, ESC_W};
            int along = 1 + g.nextInt(SPAN - 2 - b[0] + 1), across = line * CELL + 1 + g.nextInt(CELL - 2 - b[2] + 1);
            int y = cy * LAYER + 1 + g.nextInt(LAYER - 2 - b[1] + 1);
            int x = rx * SPAN + (alongZ ? across : along), z = rz * SPAN + (alongZ ? along : across);
            out.add(new Thing(row, x, y, z, 0, alongZ ? 1 : 0, g.nextLong()));
        }
        for (int cx = 0; cx < CELLS; cx++) for (int cz = 0; cz < CELLS; cz++) for (int cy = 0; cy < LAYERS; cy++) {
            if (taken[cell(cx, cz, cy)]) continue;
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
            else if ((roll -= 0.025) < 0) kind = Kind.WHALE_FALL;
            else if ((roll -= 0.03) < 0) kind = Kind.POOL;
            else if ((roll -= 0.05) < 0) kind = Kind.VENT;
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
                case VENT -> VENT_RISE;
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
                // A pool's drain is now and then the way back up to the Pool Rooms (bit 1).
                case POOL -> r.nextInt(2) | (r.chance(POOL_DRAIN_CHANCE) ? 2 : 0);
                default -> r.nextInt(4);
            };
            out.add(new Thing(kind, x, y, z, length, facing, r.nextLong()));
        }
        return List.copyOf(out);
    }

    /** A cell's index in a region's {@code taken} cells. */
    private static int cell(int cx, int cz, int cy) {
        return (cx * CELLS + cz) * LAYERS + cy;
    }

    // ---- step 4: filter screens -----------------------------------------------------------------------------------

    /** How often a run of regions along a line has a screen, how many regions a run is, and how many layers high it stands. */
    static final double SCREEN_CHANCE = 0.16;
    static final int SCREEN_RUN = 4, SCREEN_LAYERS = 3, SCREEN_THICK = 3;
    private static final long SCREEN_SALT = Seeds.ofString("abyss_screen");

    /**
     * The piece of a filter screen crossing region (rx, rz), or null. Screens stand on lines (along x through a row of
     * regions, along z through a column of them) in runs of {@link #SCREEN_RUN} regions, so one is hundreds of blocks wide;
     * they're the same in every epoch (the building's own walls, not things adrift), so a run never breaks where a region
     * has shuffled. Across the middle of the region; its facing's bit 0 set if it runs along z.
     */
    Thing screen(int rx, int rz) {
        long s = Seeds.combine(seed, SCREEN_SALT);
        for (int axis = 0; axis < 2; axis++) {
            int line = axis == 0 ? rz : rx, run = Math.floorDiv(axis == 0 ? rx : rz, SCREEN_RUN);
            if (hash(s, axis, line, run) >= SCREEN_CHANCE) continue;
            int y = (int) (hash(s, axis + 2, line, run) * LAYERS) * LAYER;
            int across = CELL + CELL / 2 - SCREEN_THICK / 2;
            return axis == 0
                    ? new Thing(Kind.SCREEN, rx * SPAN, y, rz * SPAN + across, SCREEN_LAYERS * LAYER, 0, Seeds.combine(s, Seeds.combine(rx, rz)))
                    : new Thing(Kind.SCREEN, rx * SPAN + across, y, rz * SPAN, SCREEN_LAYERS * LAYER, 1, Seeds.combine(s, Seeds.combine(rx, rz)));
        }
        return null;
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
            case LIFEBOAT -> new int[] {7, 4, 7};   // (square, to fit turned either way)
            case BLADDERS, LAMP -> new int[] {3, 1, 3};
            case BUOY -> new int[] {3, 4, 3};
            case PUMP_HALL -> new int[] {17, 9, 17};
            case SUNKEN -> new int[] {SUNK_W, SUNK_TALL, SUNK_W};
            case CABLES, CHANDELIERS -> new int[] {CELL - 2, LAYER - 2, CELL - 2};
            case RISER -> new int[] {18, PERIOD, 13};
            case ANCHOR -> new int[] {19, PERIOD, 19};
            case SCREEN -> new int[] {SPAN, SCREEN_LAYERS * LAYER, SCREEN_THICK};
            case AQUARIUM -> new int[] {AQ_LEN, AQ_TALL, AQ_W};
            case ESCALATOR -> new int[] {ESC_LEN, ESC_TALL, ESC_W};
            case WHALE_FALL -> new int[] {CELL - 2, FALL_TALL, CELL - 2};
            case POOL -> new int[] {POOL_L, POOL_TALL, POOL_L};
            case VENT -> new int[] {5, 2, 5};
            case SUMP -> new int[] {SUMP_W, SUMP_TALL, SUMP_W};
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
            case VENT -> new int[] {s[0], length, s[2]};   // (and its current over it)
            default -> s;
        };
    }

    /** The box a thing's blocks fill, turned the way it lies (a screen or a long thing running along z). */
    public static int[] box(Thing t) {
        int[] e = extent(t.kind(), t.length());
        boolean turns = t.kind() == Kind.SCREEN || t.kind() == Kind.AQUARIUM || t.kind() == Kind.ESCALATOR;
        return turns && (t.facing() & 1) == 1 ? new int[] {e[2], e[1], e[0]} : e;
    }

    /** Receives a thing's blocks, relative to its corner. */
    @FunctionalInterface
    public interface Emit {
        void set(int dx, int dy, int dz, int tile);

        /**
         * A chain or cable hung from (dx, dy, dz): up ({@code dir} 1) or down (-1) round the loop for as long as there's open
         * water, so it reaches the top (or the bottom) of the Abyss, which is to say it never ends (Jams). Drawn after
         * everything else; where it meets something it stops.
         */
        default void hang(int dx, int dy, int dz, int tile, int dir) {}
    }

    /**
     * How far a hung line runs: half the loop. Further and a line hung up from a thing would come round the loop and up
     * into its own underside; half the loop is far past what the fog lets anyone see, so it still never seems to end.
     */
    static final int HANG_REACH = PERIOD / 2;

    /** A hung line, as {@link #fill} and {@link #tile} gather them: where it starts (world x, z; loop y), what, which way. */
    private record Hang(int x, int y, int z, int tile, int dir) {}

    /** Where a thing's hung lines start. */
    private static List<Hang> hangs(AbyssLevel l, Thing t) {
        List<Hang> out = new ArrayList<>();
        l.draw(t, new Emit() {
            @Override
            public void set(int dx, int dy, int dz, int tile) {}

            @Override
            public void hang(int dx, int dy, int dz, int tile, int dir) {
                out.add(new Hang(t.x() + dx, Math.floorMod(t.y() + dy, PERIOD), t.z() + dz, tile, dir));
            }
        });
        return out;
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
            case SCREEN -> filterScreen(t, e);
            case AQUARIUM -> aquarium(t, e);
            case ESCALATOR -> escalator(t, e);
            case WHALE_FALL -> whaleFall(t, e);
            case POOL -> pool(t, e);
            case VENT -> vent(t, e);
            case SUMP -> sump(t, sunk(e));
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
        e.hang(3, 8, 3, CHAIN, 1);
    }

    /**
     * A lifeboat floating upside down: seven long, pointed at the bow and blunt at the stern, five across at its widest,
     * its keel along the top and its gunwale round the bottom. Under the hull a pocket of air a block high, just room
     * for your head between the water and the planking (a cramped place to breathe). A lamp set in each side. Turned to
     * run along x or z.
     */
    static void lifeboat(Thing t, Emit e) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit r = alongZ ? (dx, dy, dz, tile) -> e.set(dz, dy, dx, tile) : e;
        for (int x = 0; x < 7; x++) for (int z = 0; z < 5; z++) {
            if (!boatHull(x, z)) continue;
            boolean pocket = boatPocket(x, z);
            if (!pocket) {
                r.set(x, 0, z, GUNWALE);
                r.set(x, 1, z, HULL);
            } else r.set(x, 1, z, Tile.AIR);
            r.set(x, 2, z, HULL);
        }
        for (int x = 1; x < 7; x++) r.set(x, 3, 2, HULL);   // the keel (a gunwale is drawn in its block's top half: it floated)
        // A lamp in each side, shining out (the way you find one in the dark).
        r.set(3, 1, 0, Tile.piece(Tile.POOL_FIXTURE, alongZ ? Tile.W : Tile.N, Tile.POOL_LAMP));
        r.set(3, 1, 4, Tile.piece(Tile.POOL_FIXTURE, alongZ ? Tile.E : Tile.S, Tile.POOL_LAMP));
    }

    /** A lifeboat's outline seen from above: the bow (x 0) a point, the stern (x 6) blunt. */
    static boolean boatHull(int x, int z) {
        int half = x == 0 ? 0 : x == 1 || x == 6 ? 1 : 2;
        return Math.abs(z - 2) <= half;
    }

    /** Where under the hull there's air. */
    static boolean boatPocket(int x, int z) {
        return x >= 2 && x <= 4 && z >= 1 && z <= 3 || (x == 1 || x == 5) && z == 2;
    }

    /** A chain from nowhere to nowhere, pale air bladders clinging to it every few blocks. */
    static void bladders(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        e.hang(1, 0, 1, CHAIN, 1);
        for (int y = 2 + r.nextInt(3); y < t.length() - 1; y += 3 + r.nextInt(3)) {
            int side = r.nextInt(4);
            e.set(1 + (side == Tile.E ? 1 : side == Tile.W ? -1 : 0), y, 1 + (side == Tile.S ? 1 : side == Tile.N ? -1 : 0), BLADDER);
        }
    }

    /** A lamp hung on a long chain, a light in the dark you see before anything round it. */
    static void lamp(Thing t, Emit e) {
        e.set(1, 0, 1, LAMP);
        e.hang(1, 1, 1, CHAIN, 1);
    }

    /** A buoy in red and white bands, moored on a chain hanging under it into nothing. */
    static void buoy(Thing t, Emit e) {
        int red = Tile.of(Tile.ABYSS_PROP, Tile.PROP_BUOY_RED), white = Tile.of(Tile.ABYSS_PROP, Tile.PROP_BUOY_WHITE);
        int base = t.length();
        e.hang(1, base - 1, 1, CHAIN, -1);   // its mooring, down to the bottom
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
     * Cables: black cables and chains hanging from nowhere, up past where anyone can see; some go on down out of sight
     * too, the rest stop short with a bare bulb on the end, lit or dead. The Abyss's kelp. A cable forest's cells are thick with them.
     */
    static void cables(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        int top = LAYER - 3;
        for (int i = 0; i < t.length(); i++) {
            int x = r.nextInt(CELL - 2), z = r.nextInt(CELL - 2);
            boolean whole = r.chance(0.4);
            int y0 = whole ? 0 : r.nextInt(4, top - 6);
            int line = r.chance(0.6) ? CABLE : CHAIN;
            e.set(x, y0, z, line);
            e.hang(x, y0 + 1, z, line, 1);
            if (whole) e.hang(x, y0 - 1, z, line, -1);   // from top to bottom
            if (!whole && line == CABLE) {
                double b = r.nextDouble();
                if (b < 0.3) e.set(x, y0, z, Tile.of(Tile.ABYSS_PROP, Tile.PROP_BULB));
                else if (b < 0.6) e.set(x, y0, z, Tile.of(Tile.ABYSS_PROP, Tile.PROP_BULB_DEAD));
            }
        }
    }

    /**
     * Chandeliers: hotel chandeliers on chains that go up out of sight, lit (a few flicker, a few are dead); half are grand,
     * five hung together, the middle one lowest. The brightest places in the Abyss.
     */
    static void chandeliers(Thing t, Emit e) {
        SeededRandom r = new SeededRandom(t.seed());
        for (int i = 0; i < t.length(); i++) {
            int x = r.nextInt(2, CELL - 4), z = r.nextInt(2, CELL - 4), y = r.nextInt(4, 30);
            double h = r.nextDouble();
            int state = h < 0.08 ? Tile.LAMP_DEAD : h < 0.2 ? Tile.LAMP_FLICKER : Tile.LAMP_ON;
            hang(e, x, y, z, state);
            if (r.chance(0.5)) {
                hang(e, x + 2, y + 2, z, state);
                hang(e, x - 2, y + 2, z, state);
                hang(e, x, y + 2, z + 2, state);
                hang(e, x, y + 2, z - 2, state);
            }
        }
    }

    private static void hang(Emit e, int x, int y, int z, int state) {
        e.set(x, y, z, Tile.sunk(Tile.of(Tile.CHANDELIER, state | Tile.HUNG)));
        e.hang(x, y + 1, z, CHAIN, 1);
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

    // ---- step 4 ---------------------------------------------------------------------------------------------

    /** The Aquarium tunnel: its length, height and width; how often a region has one (times its air). */
    static final int AQ_LEN = 58, AQ_TALL = 7, AQ_W = 7;
    static final double AQUARIUM_CHANCE = 0.14;
    /** A drowned escalator: its length, height (a layer's, less a block each end) and width; how often a region has one. */
    static final int ESC_LEN = 54, ESC_TALL = LAYER - 2, ESC_W = 4, ESC_LANDING = 6;
    static final double ESCALATOR_CHANCE = 0.12;
    static final int FALL_TALL = 14, POOL_L = 19, POOL_TALL = 10;
    /** How high a bubble vent's current carries you, and how often a sunken pool's drain goes back up to the Pool Rooms. */
    public static final int VENT_RISE = LAYER - 4;
    static final double POOL_DRAIN_CHANCE = 0.35;

    static final int SCREEN_GRILLE = Tile.of(Tile.ABYSS_PROP, Tile.PROP_SCREEN), GLASS = Tile.of(Tile.ABYSS_PROP, Tile.PROP_GLASS),
            HEAP = Tile.of(Tile.ABYSS_PROP, Tile.PROP_HEAP), VENT_GRATE = Tile.of(Tile.ABYSS_PROP, Tile.PROP_VENT),
            SILT = Tile.of(Tile.SILT, 0), CLADDING = Tile.of(Tile.MALL_WALL, Tile.MALL_CLADDING);

    static int bone(int axis) {
        return Tile.of(Tile.BONE, axis);
    }

    /** An emitter that draws along x turned to run along z instead (x and z swapped), and one that sinks everything. */
    static Emit turned(Emit e, boolean alongZ) {
        return !alongZ ? e : new Emit() {
            @Override
            public void set(int dx, int dy, int dz, int tile) {
                e.set(dz, dy, dx, tile);
            }

            @Override
            public void hang(int dx, int dy, int dz, int tile, int dir) {
                e.hang(dz, dy, dx, tile, dir);
            }
        };
    }

    static Emit sunk(Emit e) {
        return new Emit() {
            @Override
            public void set(int dx, int dy, int dz, int tile) {
                e.set(dx, dy, dz, Tile.sunk(tile));
            }

            @Override
            public void hang(int dx, int dy, int dz, int tile, int dir) {
                e.hang(dx, dy, dz, tile, dir);   // (a chain or a cable holds water already)
            }
        };
    }

    /** Facings turned with a thing turned to run along z (x and z swapped). */
    static int face(boolean alongZ, int d) {
        return alongZ ? 3 - d : d;
    }

    /**
     * A filter screen's piece in one region: a grille three layers high across the whole region (so it meets the next
     * region's piece), on rusted iron posts every twelve blocks and beams every twenty-four, and clogged on its near face
     * with what the building lost: furniture of every level, signs, the processing plants' pale lumps, and now and then a
     * Lost Property container of some floor, still shut.
     */
    static void filterScreen(Thing t, Emit e0) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit e = turned(e0, alongZ);
        Emit wet = sunk(e);
        long s = t.seed();
        int h = t.length();
        for (int x = 0; x < SPAN; x++) for (int y = 0; y < h; y++) {
            boolean post = Math.floorMod(x - 6, 12) < 2, beam = y % 24 < 2 || y == h - 1;
            for (int z = 0; z < SCREEN_THICK; z++) if (post || beam) e.set(x, y, z, IRON);
            if (!post && !beam) e.set(x, y, 1, SCREEN_GRILLE);
        }
        // What's caught on it: drifts of it, thicker low down on each panel, against its near face.
        boolean lost = false;
        for (int x = 0; x < SPAN; x++) for (int y = 2; y < h - 1; y++) {
            if (Math.floorMod(x - 6, 12) < 2 || y % 24 < 2) continue;
            double drift = hash(s, x / 4, y / 4, 1) * 0.7 + hash(s, x / 9, y / 7, 2) * 0.5 - (y % 24) * 0.012;
            if (drift < 0.72 || hash(s, x, y, 3) < 0.3) continue;
            double pick = hash(s, x, y, 4);
            int f = face(alongZ, Tile.N);
            if (!lost && pick < 0.006 && y % 24 > 2) {
                // A Lost Property container: some floor's, lost down here; you can still open it.
                e.set(x, y, 0, Tile.of(Tile.LOST, f | ((int) (hash(s, x, y, 5) * 8) << 2)));
                lost = true;
                continue;
            }
            int junk = (int) (pick * 12);
            wet.set(x, y, 0, switch (junk) {
                case 0 -> Tile.piece(Tile.MALL_DECOR, f, Tile.DECOR_BENCH);
                case 1 -> Tile.piece(Tile.MALL_DECOR, f, Tile.DECOR_BIN);
                case 2 -> Tile.of(Tile.CHAIR, f);
                case 3 -> Tile.piece(Tile.HOTEL_FURNITURE, f, Tile.FURN_ARMCHAIR);
                case 4 -> Tile.of(Tile.LOCKER, f | ((int) (hash(s, x, y, 6) * 4) << 2));
                case 5 -> Tile.piece(Tile.PARKADE_FIXTURE, f, Tile.PK_CONE);
                case 6 -> Tile.piece(Tile.SCHOOL_FIXTURE, f, Tile.SCH_DESK);
                case 7 -> Tile.of(Tile.BOOKSHELF, 2);
                case 8 -> Tile.mallSign(alongZ ? Tile.E : Tile.N, (int) (hash(s, x, y, 7) * 5), 0, false);
                case 9 -> Tile.piece(Tile.LIBRARY_FIXTURE, f, Tile.LIB_CART);
                default -> Tile.of(Tile.PRODUCT, Tile.GOODS_LUMP);   // pale lumps, from the processing plants
            });
        }
        // Lamps on the posts here and there, so it looms out of the dark before you hit it.
        for (int x = 6; x < SPAN; x += 12) for (int y = 12; y < h; y += 24) {
            if (hash(s, x, y, 8) < 0.6) {
                e.set(x, y, 0, poolLamp(face(alongZ, Tile.N)));
                e.set(x + 1, y, 2, poolLamp(face(alongZ, Tile.S)));
            }
        }
    }

    /**
     * The Aquarium tunnel: a glass tube of a corridor, carpeted, dry inside, on steel ribs every six blocks, a bulkhead at
     * each end and a hatch in the floor by each (a moon pool: the way in, from below). Benches along it facing the glass,
     * a placard on its stand by each, caged bulbs on the ribs, and lamps set in the ribs outside so it shows in the dark.
     * The Premises built it for residents to look at the water.
     */
    static void aquarium(Thing t, Emit e0) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit e = turned(e0, alongZ);
        long s = t.seed();
        for (int x = 0; x < AQ_LEN; x++) {
            boolean end = x == 0 || x == AQ_LEN - 1, rib = x % 6 == 0;
            int shell = end ? concrete(s, x, 0, 0) : rib ? CLADDING : GLASS;
            for (int z = 0; z < AQ_W; z++) for (int y = 0; y < AQ_TALL; y++) {
                boolean inside = z >= 1 && z <= 5 && y >= 1 && y <= 4 || z >= 2 && z <= 4 && y == 5;
                boolean skin = !inside && (y == 0 || (z == 0 || z == 6) && y <= 4 || (z == 1 || z == 5) && y == 5 || y == 6 && z >= 2 && z <= 4);
                if (y == 0) {
                    // The floor: carpet down the middle, a steel kerb each side; a moon pool by each end.
                    boolean hatch = (x == 2 || x == 3 || x == AQ_LEN - 3 || x == AQ_LEN - 4) && z >= 2 && z <= 4;
                    e.set(x, y, z, end ? shell : hatch ? Tile.AIR : z == 0 || z == 6 ? CLADDING : Tile.of(Tile.HOTEL_CARPET, hash(s, x, 0, z) < 0.2 ? 1 : 0));
                } else if (inside) e.set(x, y, z, end ? shell : Tile.AIR);
                else if (skin) e.set(x, y, z, shell);
            }
        }
        // Rails round the moon pools.
        for (int z = 2; z <= 4; z++) {
            e.set(4, 1, z, Tile.of(Tile.RAILING, face(alongZ, Tile.W)));
            e.set(AQ_LEN - 5, 1, z, Tile.of(Tile.RAILING, face(alongZ, Tile.E)));
        }
        // Along it: benches facing the glass, a placard on a stand beside each, bulbs on the ribs, lamps outside.
        for (int x = 9, i = 0; x < AQ_LEN - 6; x += 6, i++) {
            boolean north = (i & 1) == 0;
            int z = north ? 2 : 4, toGlass = face(alongZ, north ? Tile.N : Tile.S);
            e.set(x, 1, z, Tile.piece(Tile.MALL_DECOR, toGlass, Tile.DECOR_BENCH));
            e.set(x + 1, 1, north ? 1 : 5, Tile.piece(Tile.LIBRARY_FIXTURE, toGlass, Tile.LIB_LECTERN));
        }
        for (int x = 6; x < AQ_LEN - 1; x += 6) {
            e.set(x, 4, 1, caged(face(alongZ, Tile.S), lampState(hash(s, x, 4, 1))));
            e.set(x, 4, 5, caged(face(alongZ, Tile.N), lampState(hash(s, x, 4, 5))));
            if (x % 12 == 0) {
                e.set(x, 3, 0, poolLamp(face(alongZ, Tile.N)));
                e.set(x, 3, 6, poolLamp(face(alongZ, Tile.S)));
            }
        }
    }

    /**
     * A drowned escalator, still running, carrying silt: a scrap of the Mall's floor at the top with silt heaped on it
     * and a lamp hung over it, then two lanes of steps going down a whole layer into the dark on their steel truss, the
     * last of them broken off. Climbing it is walking west (or north, turned), so it runs east (or south), down.
     */
    static void escalator(Thing t, Emit e0) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit e = sunk(turned(e0, alongZ));
        long s = t.seed();
        int top = ESC_TALL - 9, up = face(alongZ, Tile.W);
        for (int x = 0; x < ESC_LANDING; x++) for (int z = 0; z < ESC_W; z++) {
            double h = hash(s, x, 0, z);
            if (x == 0 && h < 0.5) continue;   // its edge broken
            e.set(x, top - 1, z, Tile.of(Tile.CONCRETE, 2));
            e.set(x, top, z, Tile.of(Tile.MALL_TILE, h < 0.3 ? 2 : 0));
            if (hash(s, x, 1, z) < 0.35) e.set(x, top + 1, z, SILT);
        }
        e.set(2, top + 1, 0, Tile.piece(Tile.MALL_DECOR, face(alongZ, Tile.S), Tile.DECOR_WET_FLOOR));
        e.hang(2, top + 6, 2, CHAIN, 1);
        e.set(2, top + 5, 2, LAMP);
        for (int k = 0; ESC_LANDING + k < ESC_LEN && top - k >= 0; k++) {
            int x = ESC_LANDING + k, y = top - k;
            if (top - k < 6 && hash(s, k, 0, 9) < 0.5) break;   // the bottom of it broken off into the dark
            for (int z = 1; z <= 2; z++) {
                // Each lane's balustrade on the flight's outside (seen going up, the low lane's is on its right).
                int rail = (z == 1) != alongZ ? Tile.ESCALATOR_FAR : 0;
                e.set(x, y, z, Tile.of(Tile.STEEL_STAIR, up | Tile.ESCALATOR | rail));
                e.set(x, y - 1, z, CLADDING);
                if (k % 8 == 0) e.set(x, y - 2, z, CLADDING);
            }
            e.set(x, y - 1, 0, CLADDING);
            e.set(x, y - 1, 3, CLADDING);
            // Lamps set in the skirts every few steps, still lit (it's still running), down into the dark.
            if (k % 6 == 3) {
                e.set(x, y - 1, 0, poolLamp(face(alongZ, Tile.N)));
                e.set(x, y - 1, 3, poolLamp(face(alongZ, Tile.S)));
            }
        }
    }

    /**
     * A whale fall: a dead Mutant, megalodon-sized, picked to the bones on a raft of silt and broken concrete. Its spine
     * along the middle, ribs standing up off it like a building's frame, its skull with the jaw dropped open, the tail
     * vertebrae shrinking away; and in the silt, heaps of the parts the picking left (fangs, scales, flukes, ribs).
     */
    static void whaleFall(Thing t, Emit e0) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit e = sunk(turned(e0, alongZ));
        long s = t.seed();
        int w = CELL - 2;
        double cz = (w - 1) / 2.0;
        // The raft: broken concrete under a mound of silt.
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) {
            double d = Math.hypot((x - cz) / 10.5, (z - cz) / 6.5);
            if (d > 1 - 0.25 * hash(s, x, -1, z)) continue;
            e.set(x, 0, z, Tile.of(Tile.CONCRETE, 2));
            e.set(x, 1, z, SILT);
            if (d < 0.6 && hash(s, x, 2, z) < 0.5) e.set(x, 2, z, SILT);
        }
        int c = (int) cz;   // the spine's two blocks: c, c + 1
        // The spine: vertebrae with gaps, along x.
        for (int x = 3; x <= 16; x++) if (x % 3 != 2) for (int z = c; z <= c + 1; z++) e.set(x, 3, z, bone(1));
        for (int x = 0; x <= 2; x++) e.set(x, 2, c, bone(1));   // the tail, shrinking away
        // Ribs: arching up and out from the spine on each side, tall in the middle of the chest.
        int[][] arch = {{1, 0, 2}, {2, 1, 2}, {3, 2, 2}, {4, 3, 0}, {4, 4, 0}, {4, 5, 0}, {4, 6, 0}, {3, 7, 2}, {3, 8, 0}, {2, 9, 2}};
        for (int x = 6; x <= 15; x += 2) {
            int tall = x >= 8 && x <= 12 ? arch.length : arch.length - 3;
            if (hash(s, x, 0, 3) < 0.15) tall -= 3;   // one snapped short
            for (int side : new int[] {-1, 1}) for (int i = 0; i < tall; i++) {
                int z = side < 0 ? c - arch[i][0] : c + 1 + arch[i][0];
                e.set(x, 3 + arch[i][1], z, bone(arch[i][2] == 0 ? 0 : 2));
            }
        }
        // The skull: a long block of bone at the front, eye sockets hollow, the jaw dropped open under it.
        for (int x = 17; x <= 20; x++) for (int y = 3; y <= 5; y++) for (int z = c - 2; z <= c + 3; z++) {
            boolean socket = x == 18 && y == 5 && (z == c - 2 || z == c + 3);
            if (!socket && !(y == 5 && x == 20 && (z == c - 2 || z == c + 3))) e.set(x, y, z, bone(1));
        }
        for (int x = 17; x <= 21; x++) {
            e.set(x, 2, c - 2, bone(1));
            e.set(x, 2, c + 3, bone(1));
        }
        // Someone's lamps on cables hung over it, from nowhere: what you see it by.
        for (int i = 0; i < 3; i++) {
            int x = 5 + i * 6, z = (i & 1) == 0 ? c - 5 : c + 6, y = 7 + (int) (hash(s, i, 8, 9) * 3);
            if (hash(s, i, 9, 9) < 0.15) continue;
            e.set(x, y, z, Tile.of(Tile.ABYSS_PROP, Tile.PROP_BULB));
            e.hang(x, y + 1, z, CABLE, 1);
        }
        // What the picking left: heaps of parts in the silt.
        int heaps = 1 + (int) (hash(s, 0, 0, 7) * 3);
        for (int i = 0; i < heaps; i++) {
            int x = 4 + (int) (hash(s, i, 1, 7) * 14), z = hash(s, i, 2, 7) < 0.5 ? c - 4 : c + 5;
            e.set(x, 2, z, HEAP);
        }
    }

    /**
     * A sunken pool: a tiled pool room broken off at one end, under water: a pool in the sea. The basin with its lane
     * stripes and lamps, lane ropes across it, a ladder, the lifeguard's chair, a lounger, a ceiling of lights; and the
     * diving board at the broken end, pointing out into nothing. Now and then the drain in its floor is the way back up to
     * the Pool Rooms (facing bit 1). Facing bit 0: turned to run along z.
     */
    static void pool(Thing t, Emit e0) {
        boolean alongZ = (t.facing() & 1) == 1;
        Emit e = sunk(turned(e0, alongZ));
        long s = t.seed();
        final int L = 15, W = 13, DECK = 3, H = 9;
        for (int x = 0; x < L; x++) for (int z = 0; z < W; z++) {
            boolean broken = x >= L - 2 && hash(s, x, 0, z) < 0.45 * (x - L + 3);
            if (broken) continue;
            boolean basin = x >= 2 && x <= 11 && z >= 2 && z <= 10;
            if (basin) e.set(x, 0, z, Tile.of(Tile.POOL_TILE, z == 4 || z == 8 ? 4 : 2));
            else for (int y = 0; y <= DECK; y++) e.set(x, y, z, Tile.of(Tile.POOL_TILE, y == DECK ? (hash(s, x, y, z) < 0.2 ? 3 : 1) : 0));
            boolean wall = x == 0 || z == 0 || z == W - 1;
            if (wall) for (int y = DECK + 1; y < H; y++) {
                if (x >= L - 4 && hash(s, x, y, z) < 0.15 * (x - L + 5) + (y - DECK) * 0.05) continue;   // its far end crumbling
                e.set(x, y, z, Tile.of(Tile.POOL_TILE, hash(s, x, y, z) < 0.15 ? 3 : 0));
            }
            if (x < L - 3 || hash(s, x, H, z) < 0.4) {
                boolean light = x % 4 == 2 && z % 4 == 2 && !wall;
                e.set(x, H, z, light ? Tile.of(Tile.POOL_LIGHT, lampState(hash(s, x, H, z))) : Tile.of(Tile.POOL_TILE, 0));
            }
        }
        // In the basin: lane ropes across it at the water line, a ladder down its side, lamps in its walls.
        for (int x = 2; x <= 11; x++) for (int z : new int[] {4, 8}) e.set(x, DECK, z, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.E), Tile.POOL_ROPE));
        for (int y = 1; y <= DECK; y++) e.set(3, y, 2, Tile.of(Tile.POOL_LADDER, face(alongZ, Tile.S)));
        for (int x : new int[] {5, 9}) {
            e.set(x, 2, 1, poolLamp(face(alongZ, Tile.S)));
            e.set(x, 2, W - 2, poolLamp(face(alongZ, Tile.N)));
        }
        if ((t.facing() & 2) != 0) e.set(7, 0, 6, Tile.of(Tile.DRAIN, 0));
        // On the deck: the lifeguard's chair, a lounger, and the diving board pointing out of the broken end into nothing.
        e.set(7, DECK + 1, 1, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.S), Tile.POOL_CHAIR));
        e.set(7, DECK + 2, 1, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.S), Tile.POOL_CHAIR_TOP));
        e.set(4, DECK + 1, W - 2, Tile.piece(Tile.LOUNGER, face(alongZ, Tile.E), Tile.LOUNGER_HEAD));
        e.set(5, DECK + 1, W - 2, Tile.piece(Tile.LOUNGER, face(alongZ, Tile.E), Tile.LOUNGER_FOOT));
        e.set(12, DECK + 1, 6, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.E), Tile.POOL_STAND));
        for (int x = 13; x <= 16; x++) e.set(x, DECK + 1, 6, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.E), Tile.POOL_BOARD));
        e.set(17, DECK + 1, 6, Tile.piece(Tile.POOL_FIXTURE, face(alongZ, Tile.E), Tile.POOL_BOARD_TIP));
    }

    /**
     * A bubble vent: a grating in nothing on a rusted iron flange, pouring bubbles straight up. The bubbles (and the current
     * they make, which carries you up {@link #VENT_RISE} blocks, and the air in the thick of them) are the game side's.
     */
    static void vent(Thing t, Emit e) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            boolean rim = x == 0 || x == 4 || z == 0 || z == 4;
            e.set(x, 1, z, rim ? IRON : VENT_GRATE);
            if (!rim) e.set(x, 0, z, IRON);
        }
        // Lamps in the flange's sides, lighting the bubbles from under.
        e.set(2, 1, 0, poolLamp(Tile.N));
        e.set(2, 1, 4, poolLamp(Tile.S));
        e.set(0, 1, 2, poolLamp(Tile.W));
        e.set(4, 1, 2, poolLamp(Tile.E));
    }

    // ---- step 5: the Sump --------------------------------------------------------------------------------------

    /** One region in each {@link #SUMP_GROUP} by {@link #SUMP_GROUP} block of regions has a Sump, at this share of its epochs. */
    static final int SUMP_GROUP = 3;
    static final double SUMP_OPEN = 0.85;
    /**
     * The funnel's radius at its grate and at its rim, how tall it stands over the grate, how deep the impeller's housing
     * goes under it, and the box all of it takes (with its rim walk and lamps).
     */
    public static final int SUMP_LOW = 4, SUMP_TOP = 17, FUNNEL_TALL = 28, HOUSING = 7;
    static final int SUMP_W = 2 * (SUMP_TOP + 4) + 1, SUMP_TALL = HOUSING + FUNNEL_TALL + 3;
    /** Valves round the funnel's wall (they slow the impeller, as the Foreman's bleed its gauges), and the height they're at. */
    public static final int SUMP_VALVES = 4, VALVE_UP = 12;
    private static final long SUMP_SALT = Seeds.ofString("abyss_sump");

    /**
     * The Sump in region (rx, rz) at an epoch, or null: the Leviathan's lair (design 5), a funnel of the building's
     * concrete down to a grate over the impeller that keeps the water moving. One region in each group of nine has one,
     * in one layer (never one a filter screen crosses).
     */
    public Thing sump(int rx, int rz, int epoch) {
        if (!LevelPlan.lairRegion(seed, rx, rz, epoch, SUMP_GROUP, SUMP_OPEN)) return null;
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, SUMP_SALT), Seeds.combine(Seeds.combine(rx, rz), epoch)));
        Thing screen = screen(rx, rz);
        List<Integer> layers = new ArrayList<>();
        for (int cy = 0; cy < LAYERS; cy++) {
            boolean crossed = false;
            if (screen != null) for (int k = 0; k < SCREEN_LAYERS; k++) crossed |= (screen.y() / LAYER + k) % LAYERS == cy;
            if (!crossed) layers.add(cy);
        }
        if (layers.isEmpty()) return null;
        int cy = layers.get(r.nextInt(layers.size()));
        int x = rx * SPAN + 2 + r.nextInt(SPAN - 4 - SUMP_W + 1), z = rz * SPAN + 2 + r.nextInt(SPAN - 4 - SUMP_W + 1);
        int y = cy * LAYER + 2 + r.nextInt(LAYER - 4 - SUMP_TALL + 1);
        return new Thing(Kind.SUMP, x, y, z, 0, 0, r.nextLong());
    }

    /** The Sump's lair box, as a Department Head's arena: the region it's in, right round the loop (it hunts all of it). */
    @Override
    public int[] lairArena(int rx, int rz, int epoch) {
        if (sump(rx, rz, epoch) == null) return null;
        return new int[] {rx * SPAN, 0, rz * SPAN, rx * SPAN + SPAN - 1, HEIGHT - 1, rz * SPAN + SPAN - 1};
    }

    /** The funnel's radius {@code h} blocks over its grate. */
    public static double funnelRadius(double h) {
        return SUMP_LOW + (SUMP_TOP - SUMP_LOW) * Math.max(0, Math.min(1, h / FUNNEL_TALL));
    }

    /** The middle of a Sump's grate (its x, z middle; y the grate's own block), loop y. */
    public static int[] grate(Thing sump) {
        int c = SUMP_W / 2;
        return new int[] {sump.x() + c, sump.y() + HOUSING, sump.z() + c};
    }

    /** The funnel's box, world x0, y0, z0, x1, y1, z1 inclusive (the housing to its rim walk), loop y. */
    public static int[] funnelBox(Thing sump) {
        return new int[] {sump.x(), sump.y(), sump.z(), sump.x() + SUMP_W - 1, sump.y() + SUMP_TALL - 1, sump.z() + SUMP_W - 1};
    }

    /**
     * The Sump: under a grate, the impeller in its housing (iron blades on a hub); over it the funnel, its wall of the
     * building's shell banded every six blocks and opening out to a walk round its rim, lamps on the rim and round the
     * wall halfway up, and valves on the wall (they slow the impeller). Everything in it is under water.
     */
    static void sump(Thing t, Emit e) {
        int c = SUMP_W / 2;
        // The impeller's housing: a drum under the grate, its blades on a hub.
        for (int dx = -c; dx <= c; dx++) for (int dz = -c; dz <= c; dz++) {
            double d = Math.hypot(dx, dz);
            if (d <= SUMP_LOW + 2.4) e.set(c + dx, 0, c + dz, SHELL);
            for (int y = 1; y < HOUSING; y++) if (d > SUMP_LOW + 1.0 && d <= SUMP_LOW + 2.4) e.set(c + dx, y, c + dz, y == 3 ? BAND : SHELL);
            if (d <= SUMP_LOW + 1.0) e.set(c + dx, HOUSING, c + dz, Tile.sunk(GRATE));
        }
        for (int y = 1; y < HOUSING; y++) e.set(c, y, c, IRON);
        for (int k = 1; k <= SUMP_LOW; k++) {
            e.set(c + k, 3, c, IRON);
            e.set(c - k, 3, c, IRON);
            e.set(c, 3, c + k, IRON);
            e.set(c, 3, c - k, IRON);
            if (k <= SUMP_LOW - 1) {
                e.set(c + k, 4, c + k, IRON);
                e.set(c - k, 4, c - k, IRON);
                e.set(c + k, 4, c - k, IRON);
                e.set(c - k, 4, c + k, IRON);
            }
        }
        // The funnel.
        for (int h = 0; h <= FUNNEL_TALL; h++) {
            double rr = funnelRadius(h);
            int y = HOUSING + h;
            for (int dx = -c; dx <= c; dx++) for (int dz = -c; dz <= c; dz++) {
                double d = Math.hypot(dx, dz);
                if (d >= rr + 0.5 && d < rr + 2.0) e.set(c + dx, y, c + dz, h > 0 && h % 6 == 0 ? BAND : SHELL);
                // Its rim walk, three wide, round the top.
                if (h == FUNNEL_TALL && d >= rr + 0.5 && d < rr + 3.6) e.set(c + dx, y, c + dz, DECK);
            }
        }
        int top = HOUSING + FUNNEL_TALL;
        // Lamps round the rim, and round the wall halfway up.
        for (int k = 0; k < 12; k++) {
            double a = k * Math.PI / 6;
            double rr = funnelRadius(FUNNEL_TALL) + 2.5;
            e.set(c + (int) Math.round(Math.cos(a) * rr), top + 1, c + (int) Math.round(Math.sin(a) * rr), LAMP);
        }
        for (int mid : new int[] {6, 18}) {
            for (int k = 0; k < 8; k++) {
                double a = (k + (mid == 6 ? 0 : 0.5)) * Math.PI / 4, rr = funnelRadius(mid) - 0.2;
                e.set(c + (int) Math.round(Math.cos(a) * rr), HOUSING + mid, c + (int) Math.round(Math.sin(a) * rr), LAMP);
            }
        }
        // Lamps in the housing's wall, lighting the blades from under the grate.
        e.set(c + SUMP_LOW + 1, 2, c, poolLamp(Tile.W));
        e.set(c - SUMP_LOW - 1, 2, c, poolLamp(Tile.E));
        e.set(c, 2, c + SUMP_LOW + 1, poolLamp(Tile.N));
        e.set(c, 2, c - SUMP_LOW - 1, poolLamp(Tile.S));
        // Its valves, on the wall at the four points, facing in.
        int vr = (int) Math.floor(funnelRadius(VALVE_UP) + 0.5) - 0, vy = HOUSING + VALVE_UP;
        e.set(c + vr, vy, c, Tile.of(Tile.VALVE, Tile.W));
        e.set(c - vr, vy, c, Tile.of(Tile.VALVE, Tile.E));
        e.set(c, vy, c + vr, Tile.of(Tile.VALVE, Tile.N));
        e.set(c, vy, c - vr, Tile.of(Tile.VALVE, Tile.S));
    }

    /** Where a Sump's valves are, world x, y (loop), z each. */
    public static int[][] valves(Thing sump) {
        int c = SUMP_W / 2, vr = (int) Math.floor(funnelRadius(VALVE_UP) + 0.5), vy = sump.y() + HOUSING + VALVE_UP;
        return new int[][] {{sump.x() + c + vr, vy, sump.z() + c}, {sump.x() + c - vr, vy, sump.z() + c},
                {sump.x() + c, vy, sump.z() + c + vr}, {sump.x() + c, vy, sump.z() + c - vr}};
    }

    /** Whether (x, z) and loop height y is inside a Sump's funnel (the water it pulls on), and how far from its axis; or -1. */
    public static double inFunnel(Thing sump, double x, double y, double z) {
        int[] g = grate(sump);
        double h = Math.floorMod((int) Math.floor(y) - g[1], PERIOD);
        if (h > FUNNEL_TALL + 6) return -1;
        double d = Math.hypot(x - (g[0] + 0.5), z - (g[2] + 0.5));
        return d <= funnelRadius(h) + 1 ? d : -1;
    }

    /** Whether (x, y, z) is in a vent's current (its column over the grating), and how far from its middle: or -1. */
    public static double inVent(Thing vent, double x, double y, double z) {
        double cx = vent.x() + 2.5, cz = vent.z() + 2.5, d = Math.hypot(x - cx, z - cz);
        if (d > VENT_REACH) return -1;
        double up = Math.floorMod((int) Math.floor(y) - vent.y() - 2, PERIOD);
        return up < VENT_RISE - 2 ? d : -1;
    }

    /** How far out from a vent's middle its current is felt, and how near its middle you breathe. */
    public static final double VENT_REACH = 2.2, VENT_AIR = 1.0;

    /** The things in the regions within {@code reach} blocks of (x, z). */
    public List<Thing> near(int x, int z, int reach, Epochs epochs) {
        List<Thing> out = new ArrayList<>();
        for (int rx = regionOf(x - reach); rx <= regionOf(x + reach); rx++)
            for (int rz = regionOf(z - reach); rz <= regionOf(z + reach); rz++) out.addAll(things(rx, rz, epochs.epoch(rx, rz)));
        return out;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        int[] buf = new int[sizeX * sizeZ * HEIGHT];
        java.util.Arrays.fill(buf, WATER);
        List<Hang> hung = new ArrayList<>();
        for (int rx = regionOf(x0); rx <= regionOf(x0 + sizeX - 1); rx++) {
            for (int rz = regionOf(z0); rz <= regionOf(z0 + sizeZ - 1); rz++) {
                for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
                    draw(t, new Emit() {
                        @Override
                        public void set(int dx, int dy, int dz, int tile) {
                            int x = t.x() + dx, z = t.z() + dz;
                            if (x < x0 || x >= x0 + sizeX || z < z0 || z >= z0 + sizeZ) return;
                            for (int y = Math.floorMod(t.y() + dy, PERIOD); y < HEIGHT; y += PERIOD)
                                buf[(y * sizeZ + (z - z0)) * sizeX + (x - x0)] = tile;
                        }

                        @Override
                        public void hang(int dx, int dy, int dz, int tile, int dir) {
                            int x = t.x() + dx, z = t.z() + dz;
                            if (x >= x0 && x < x0 + sizeX && z >= z0 && z < z0 + sizeZ)
                                hung.add(new Hang(x, Math.floorMod(t.y() + dy, PERIOD), z, tile, dir));
                        }
                    });
                }
            }
        }
        // The hung lines, through open water only (what else was drawn stops them, not each other).
        int[] hard = hung.isEmpty() ? buf : buf.clone();
        for (Hang h : hung) {
            int col = (h.z() - z0) * sizeX + (h.x() - x0);
            for (int k = 0; k < HANG_REACH; k++) {
                int ly = Math.floorMod(h.y() + h.dir() * k, PERIOD);
                if (hard[ly * sizeZ * sizeX + col] != WATER) break;
                for (int y = ly; y < HEIGHT; y += PERIOD) buf[y * sizeZ * sizeX + col] = h.tile();
            }
        }
        for (int y = 0; y < HEIGHT; y++) for (int z = 0; z < sizeZ; z++) for (int x = 0; x < sizeX; x++)
            out.set(x0 + x, y, z0 + z, buf[(y * sizeZ + z) * sizeX + x]);
    }

    @Override
    public int tile(int x, int y, int z, Epochs epochs) {
        if (y < 0 || y >= HEIGHT) return Tile.FILLER;
        int got = hardTile(x, y, z, epochs);
        if (got != WATER) return got;
        int rx = regionOf(x), rz = regionOf(z), ly = Math.floorMod(y, PERIOD);
        for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
            for (Hang h : hangs(this, t)) {
                if (h.x() != x || h.z() != z) continue;
                for (int k = 0; k < HANG_REACH; k++) {
                    int l = Math.floorMod(h.y() + h.dir() * k, PERIOD);
                    if (hardTile(x, l, z, epochs) != WATER) break;
                    if (l == ly) {
                        got = h.tile();
                        break;
                    }
                }
            }
        }
        return got;
    }

    /** What's drawn at a block, but for the hung lines. */
    private int hardTile(int x, int y, int z, Epochs epochs) {
        int[] got = {WATER};
        int rx = regionOf(x), rz = regionOf(z), ly = Math.floorMod(y, PERIOD);
        for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
            int[] ex = box(t);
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
    public int[] arrival(long salt, Epochs epochs, Arrivals.Area near) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, salt));
        // Near someone (Arrivals): the bells in the regions round there; anywhere, or the middle, as it always was.
        int cx = near == null ? 0 : regionOf(near.x()), cz = near == null ? 0 : regionOf(near.z());
        int reach = near == null ? ARRIVE_REACH : Math.max(1, Math.min(ARRIVE_REACH, near.reach() / SPAN));
        for (int tries = 0; tries < 64; tries++) {
            int rx = cx + r.nextInt(-reach, reach + 1), rz = cz + r.nextInt(-reach, reach + 1);
            for (Thing t : things(rx, rz, epochs.epoch(rx, rz))) {
                if (t.kind() != Kind.BELL) continue;
                int y = under(t);
                if (y >= 0) return new int[] {t.x() + 3, y, t.z() + 3};
            }
        }
        if (near != null) return arrival(salt, epochs, null);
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
