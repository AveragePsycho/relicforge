package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * The Off-Plan floors (secrets design, "Off-Plan floors", step 5): the floors the Mall and Hotel directories list that
 * aren't on any plan, B1, B2, B3 ... with no bottom. One dimension holds them all: every lift trip down gets a slot of its
 * own, {@link #SLOT} blocks square, and a floor is drawn in it (a second group riding to the same depth gets its own copy).
 *
 * <p><b>Mixed.</b> A floor rolls two or three real levels (three from B4) and lays a {@link #SIDE} by {@link #SIDE} grid of
 * their regions, alternating between them, each drawn by its own level's plan at a far-off region and an epoch nobody has
 * seen, so every piece is that level's own polished rooms. Between and round them run seam halls: one storey tall, the
 * floor, walls and ceiling of whichever piece is nearest, so carpet runs into tile where two meet. Every region has a
 * doorway on each side of each storey, so each piece meets the seams and the floor is one connected place.
 *
 * <p><b>Mutations</b> ({@link Mutation}) stack with depth: none on B1 and B2, one more every third floor. <b>Boss floors</b>
 * (every fifth) put a lair region of one of the levels in the middle, with its arena ({@link Floor#arena}).
 *
 * <p>All of it rolls from the world secret's seed and the depth, so B7 on one server is not B7 on another. Pure: the game
 * side hands it the levels' plans and what each slot holds.
 */
public final class OffPlanLevel implements LevelPlan {
    public static final String ID = "off_plan";
    /** Blocks per slot side; slots per row of slots. */
    public static final int SLOT = 1024, ROW = 256;
    /** Region pieces per floor side; the box each one sits in (the widest region plus its far wall line). */
    public static final int SIDE = 3, BOX = 73;
    /** Seam hall width, and with {@link Mutation#LONG_HALLS}. */
    public static final int SEAM = 7, LONG_SEAM = 15;
    /** The level's height; the seam halls' ceiling (floor at 0, air 1 to 4). */
    public static final int HEIGHT = 48, SEAM_TOP = 5;
    /** The levels a floor can be stitched from (the Abyss is no room to stitch). */
    public static final List<String> SOURCES = List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library");
    /** Floors per boss floor. */
    public static final int BOSS_EVERY = 5;

    /** What stacks on a floor as it goes down. */
    public enum Mutation {
        /** The seam halls between pieces stretch to twice their width and more. */
        LONG_HALLS,
        /** Knee-deep water through the seam halls. */
        FLOODED_SEAMS,
        /** Some pieces with every light dead. */
        DARK_ROOMS,
        /** Some pieces with every light flickering. */
        FLICKER
    }

    /** One piece: which level, which of its regions at which epoch, where its window sits (local), its lights. */
    public record Patch(int index, String source, int rx, int rz, int epoch, int wx, int wz, int size, int lamp) {}

    /** One rolled floor. Local coordinates run from the slot's corner. */
    public static final class Floor {
        public final int depth;
        public final long seed;
        public final List<String> sources;
        public final List<Patch> patches;
        public final Set<Mutation> mutations;
        public final int seam, size;
        public final boolean boss;
        /** The level whose lair is in the middle (boss floors), or null. */
        @Nullable public final String bossSource;
        /** The boss's arena (local, inclusive {x0, y0, z0, x1, y1, z1}), or null. */
        @Nullable public final int[] arena;
        /** The lift you came in by (in the south wall, faces north) and the one on (in the north wall, faces south). */
        public final int[] entry, exit;
        /** Where riders step out (feet), in front of the entry lift. */
        public final int[] arrival;

        Floor(int depth, long seed, List<String> sources, List<Patch> patches, Set<Mutation> mutations, int seam, boolean boss,
              @Nullable String bossSource, @Nullable int[] arena) {
            this.depth = depth;
            this.seed = seed;
            this.sources = sources;
            this.patches = patches;
            this.mutations = mutations;
            this.seam = seam;
            this.size = SIDE * BOX + (SIDE + 1) * seam;
            this.boss = boss;
            this.bossSource = bossSource;
            this.arena = arena;
            this.entry = new int[] {3, 1, size - 1};
            this.exit = new int[] {size - 4, 1, 0};
            this.arrival = new int[] {3, 1, size - 3};
        }

        /** The piece whose box holds (or is nearest) local column (x, z). */
        public Patch nearest(int x, int z) {
            int i = Math.max(0, Math.min(SIDE - 1, Math.floorDiv(x - seam / 2, BOX + seam)));
            int j = Math.max(0, Math.min(SIDE - 1, Math.floorDiv(z - seam / 2, BOX + seam)));
            return patches.get(j * SIDE + i);
        }

        /** The piece whose window holds local column (x, z), or null (a seam, a wall, outside). */
        @Nullable
        public Patch inWindow(int x, int z) {
            Patch p = nearest(x, z);
            return x >= p.wx && x < p.wx + p.size && z >= p.wz && z < p.wz + p.size ? p : null;
        }

        /** A line naming it, for the F3 screen and the admin command. */
        public String describe() {
            StringBuilder b = new StringBuilder("B").append(depth).append(" ").append(String.join("+", sources));
            if (!mutations.isEmpty()) b.append(" ").append(mutations);
            if (boss) b.append(" boss ").append(bossSource);
            return b.toString();
        }
    }

    /** The two numbers a slot is rolled from: its depth and the world secret's seed when it was made. */
    public record SlotInfo(int depth, long secretSeed) {}

    private final Function<String, LevelPlan> plans;
    private final IntFunction<SlotInfo> slots;
    private final Map<Integer, Floor> floors = new ConcurrentHashMap<>();

    /**
     * @param plans the real levels' plans by id
     * @param slots what each slot holds (null: nothing yet, drawn solid)
     */
    public OffPlanLevel(Function<String, LevelPlan> plans, IntFunction<SlotInfo> slots) {
        this.plans = plans;
        this.slots = slots;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    /** A region is a whole slot: region lines run through the solid between floors, where nothing is drawn. */
    @Override
    public int span() {
        return SLOT;
    }

    // ---- slots --------------------------------------------------------------------------------------

    /** The slot holding block column (x, z), or -1 outside every slot. */
    public static int slotOf(int x, int z) {
        int sx = Math.floorDiv(x, SLOT), sz = Math.floorDiv(z, SLOT);
        return sx < 0 || sx >= ROW || sz < 0 ? -1 : sz * ROW + sx;
    }

    /** The slot's corner (block x and z). */
    public static int[] origin(int slot) {
        return new int[] {(slot % ROW) * SLOT, (slot / ROW) * SLOT};
    }

    /** The floor in a slot, or null if the slot holds none yet. */
    @Nullable
    public Floor floor(int slot) {
        if (slot < 0) return null;
        Floor f = floors.get(slot);
        if (f != null) return f;
        SlotInfo info = slots.apply(slot);
        if (info == null) return null;
        f = roll(info.secretSeed(), info.depth(), plans);
        if (floors.size() > 256) floors.clear();
        floors.put(slot, f);
        return f;
    }

    // ---- rolling -------------------------------------------------------------------------------------

    /** The floor at {@code depth} (1 = B1) for a world secret. */
    public static Floor roll(long secretSeed, int depth, Function<String, LevelPlan> plans) {
        long seed = Seeds.combine(Seeds.combine(secretSeed, Seeds.ofString("off_plan")), depth);
        SeededRandom r = new SeededRandom(seed);
        boolean boss = depth % BOSS_EVERY == 0;
        int n = boss || depth < 4 ? 2 : 3;
        List<String> pool = new ArrayList<>(SOURCES);
        List<String> sources = new ArrayList<>();
        for (int i = 0; i < n; i++) sources.add(pool.remove(r.nextInt(pool.size())));
        // Mutations: one more every third floor, up to all of them.
        Set<Mutation> mutations = EnumSet.noneOf(Mutation.class);
        List<Mutation> left = new ArrayList<>(List.of(Mutation.values()));
        for (int i = 0; i < depth / 3 && !left.isEmpty(); i++) mutations.add(left.remove(r.nextInt(left.size())));
        int seam = mutations.contains(Mutation.LONG_HALLS) ? LONG_SEAM : SEAM;
        String bossSource = boss ? (sources.get(0).equals("lobby") ? sources.get(1) : sources.get(0)) : null;
        int rot = r.nextInt(n);
        List<Patch> patches = new ArrayList<>();
        int[] arena = null;
        for (int j = 0; j < SIDE; j++) {
            for (int i = 0; i < SIDE; i++) {
                int idx = j * SIDE + i;
                boolean middle = boss && idx == SIDE * SIDE / 2;
                String src = middle ? bossSource : sources.get((i + j + rot) % n);
                LevelPlan plan = plans.apply(src);
                int span = Math.min(BOX - 1, plan.span());
                int rx = 2000 + r.nextInt(4000), rz = 2000 + r.nextInt(4000), epoch = Epochs.MODERN | (1 + r.nextInt(1 << 20));
                int[] lair = null;
                if (middle) {
                    // A region of the boss's level holding its lair: the level's own arena, drawn as it is.
                    for (int t = 0; t < 20000 && lair == null; t++) {
                        rx = 2000 + r.nextInt(4000);
                        rz = 2000 + r.nextInt(4000);
                        epoch = Epochs.MODERN | (1 + r.nextInt(1 << 20));
                        lair = plan.lairArena(rx, rz, epoch);
                    }
                }
                int bx = seam + i * (BOX + seam), bz = seam + j * (BOX + seam);
                int wx = bx + (BOX - (span + 1)) / 2, wz = bz + (BOX - (span + 1)) / 2;
                int lamp = Tile.LAMP_ON;
                if (!middle && mutations.contains(Mutation.DARK_ROOMS) && r.chance(0.4)) lamp = Tile.LAMP_DEAD;
                else if (mutations.contains(Mutation.FLICKER) && r.chance(0.5)) lamp = Tile.LAMP_FLICKER;
                patches.add(new Patch(idx, src, rx, rz, epoch, wx, wz, span + 1, lamp));
                if (lair != null) {
                    int ox = rx * plan.span(), oz = rz * plan.span();
                    int drop = drop(src);
                    arena = new int[] {lair[0] - ox + wx, lair[1] - drop, lair[2] - oz + wz, lair[3] - ox + wx, Math.min(HEIGHT - 2, lair[4] - drop), lair[5] - oz + wz};
                }
            }
        }
        return new Floor(depth, seed, List.copyOf(sources), List.copyOf(patches), mutations, seam, boss, bossSource, arena);
    }

    // ---- drawing -------------------------------------------------------------------------------------

    @Override
    public void fill(int x0, int z0, int sizeX, int sizeZ, Epochs epochs, Out out) {
        // Column by column outside the windows; each window's part of the box in one go from its own level.
        for (int x = x0; x < x0 + sizeX; x++) {
            for (int z = z0; z < z0 + sizeZ; z++) {
                int slot = slotOf(x, z);
                Floor f = floor(slot);
                if (f == null) {
                    solid(x, z, out);
                    continue;
                }
                int[] o = origin(slot);
                int lx = x - o[0], lz = z - o[1];
                if (f.inWindow(lx, lz) == null) column(f, lx, lz, x, z, out);
            }
        }
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (int x = x0; x < x0 + sizeX; x++) {
            for (int z = z0; z < z0 + sizeZ; z++) {
                int slot = slotOf(x, z);
                Floor f = floor(slot);
                if (f == null) continue;
                int[] o = origin(slot);
                Patch p = f.inWindow(x - o[0], z - o[1]);
                if (p == null || !done.add(Seeds.combine(slot, p.index()))) continue;
                window(f, p, o, Math.max(x0, o[0] + p.wx()), Math.max(z0, o[1] + p.wz()),
                        Math.min(x0 + sizeX, o[0] + p.wx() + p.size()), Math.min(z0 + sizeZ, o[1] + p.wz() + p.size()), out);
            }
        }
    }

    private static void solid(int x, int z, Out out) {
        for (int y = 0; y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
    }

    /** A window's part of a box (world x/z from {@code ax..bx-1}, {@code az..bz-1}), drawn by its own level. */
    private void window(Floor f, Patch p, int[] o, int ax, int az, int bx, int bz, Out out) {
        LevelPlan plan = plans.apply(p.source());
        int span = plan.span();
        int sx = p.rx() * span + (ax - o[0] - p.wx()), sz = p.rz() * span + (az - o[1] - p.wz());
        int dx = ax - sx, dz = az - sz, drop = drop(p.source());
        plan.fill(sx, sz, bx - ax, bz - az, (rx, rz) -> p.epoch(), (x, y, z, t) -> {
            int ly = y - drop;
            if (ly >= 0 && ly < HEIGHT) out.set(x + dx, ly, z + dz, lamp(t, p.lamp()));
        });
        // A level shorter than this one: solid above it.
        for (int x = ax; x < bx; x++)
            for (int z = az; z < bz; z++)
                for (int y = plan.height() - drop; y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
    }

    /** Blocks a level is drawn lower by, so its ground storey's floor is at 0 like the seams' (the Pool Rooms' is at 1). */
    static int drop(String source) {
        return source.equals("pool_rooms") ? 1 : 0;
    }

    /** A column outside every window: seam hall, outer wall or solid. */
    private void column(Floor f, int lx, int lz, int x, int z, Out out) {
        int n = f.size;
        if (lx < 0 || lz < 0 || lx >= n || lz >= n) {
            solid(x, z, out);
            return;
        }
        Patch near = f.nearest(lx, lz);
        Looks look = looks(near.source());
        boolean wall = lx == 0 || lz == 0 || lx == n - 1 || lz == n - 1 || pillar(f, lx, lz);
        out.set(x, 0, z, look.floor);
        for (int y = 1; y < SEAM_TOP; y++) {
            int t = wall ? look.wall : y == 1 && f.mutations.contains(Mutation.FLOODED_SEAMS) ? Tile.WATER : Tile.AIR;
            out.set(x, y, z, t);
        }
        boolean light = !wall && Math.floorMod(lx, 4) == 2 && Math.floorMod(lz, 4) == 2;
        out.set(x, SEAM_TOP, z, wall ? look.wall : light ? lamp(Tile.of(Tile.LIGHT, Tile.DOWN), near.lamp()) : look.ceiling);
        for (int y = SEAM_TOP + 1; y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
    }

    /** A pillar every eight blocks in the open seams, clear of the windows' doorways and the lifts. */
    static boolean pillar(Floor f, int lx, int lz) {
        if (Math.floorMod(lx, 8) != 4 || Math.floorMod(lz, 8) != 4) return false;
        if (lx < 3 || lz < 3 || lx > f.size - 4 || lz > f.size - 4) return false;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) if (f.inWindow(lx + dx, lz + dz) != null) return false;
        return Math.abs(lx - f.arrival[0]) + Math.abs(lz - f.arrival[2]) > 4 && Math.abs(lx - f.exit[0]) + Math.abs(lz - f.exit[2]) > 4;
    }

    /** A seam's floor, wall and ceiling in one level's materials. */
    record Looks(int floor, int wall, int ceiling) {}

    static Looks looks(String source) {
        return switch (source) {
            case "parkade" -> new Looks(Tile.PARKADE_FLOOR, Tile.CONCRETE, Tile.CONCRETE);
            case "boiler_rooms" -> new Looks(Tile.BOILER_FLOOR, Tile.BRICK, Tile.CONCRETE);
            case "pool_rooms" -> new Looks(Tile.POOL_TILE, Tile.POOL_TILE, Tile.POOL_TILE);
            case "mall" -> new Looks(Tile.MALL_TILE, Tile.MALL_WALL, Tile.CEILING);
            case "hotel" -> new Looks(Tile.HOTEL_CARPET, Tile.HOTEL_WALL, Tile.HOTEL_CEILING);
            case "school" -> new Looks(Tile.LINOLEUM, Tile.SCHOOL_WALL, Tile.CEILING);
            case "library" -> new Looks(Tile.LIBRARY_FLOOR, Tile.LIBRARY_WALL, Tile.CEILING);
            default -> new Looks(Tile.CARPET, Tile.WALL, Tile.CEILING);
        };
    }

    /** A light with its lamp set to {@code state} ({@link Tile#LAMP_ON} leaves it as drawn). */
    static int lamp(int t, int state) {
        if (state == Tile.LAMP_ON) return t;
        int k = Tile.kind(t), v = Tile.variant(t);
        return switch (k) {
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> Tile.of(state == Tile.LAMP_DEAD ? Tile.LIGHT_DEAD : Tile.LIGHT_FLICKER, v);
            case Tile.SODIUM_LAMP, Tile.POOL_LIGHT, Tile.MALL_LIGHT, Tile.CHANDELIER, Tile.READING_LAMP, Tile.PENDANT, Tile.HOTEL_LAMP ->
                    Tile.of(k, (v & ~3) | state);
            case Tile.CAGED_LAMP, Tile.SCONCE -> Tile.of(k, (v & ~12) | (state << 2));
            default -> t;
        };
    }

    // ---- the rest --------------------------------------------------------------------------------------

    @Override
    public int[] arrival(long salt, Epochs epochs, Arrivals.Area near) {
        Floor f = floor(0);
        int[] o = origin(0);
        int[] a = f != null ? f.arrival : new int[] {3, 1, 3};
        return new int[] {o[0] + a[0], a[1], o[1] + a[2]};
    }

    @Override
    public String describe(int x, int y, int z, Epochs epochs) {
        int slot = slotOf(x, z);
        Floor f = floor(slot);
        if (f == null) return ID + " (empty slot " + slot + ")";
        int[] o = origin(slot);
        Patch p = f.inWindow(x - o[0], z - o[1]);
        return ID + " slot " + slot + " " + f.describe() + (p == null ? " seam" : " in " + p.source());
    }
}
