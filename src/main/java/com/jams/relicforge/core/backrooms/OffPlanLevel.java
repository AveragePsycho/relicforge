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
    /**
     * Strange side: the slot version new trips are made at. Version 1 slots (made before the warps) roll exactly as they
     * always did, so a floor nobody has left yet never changes under them.
     */
    public static final int VERSION = 3;
    /**
     * Withheld Index V8: the Off-Plan floor the Unfiled Drawer is on this roll (-1 none). Set by the server
     * (withheld.extrude.UnfiledDrawer); that floor draws one black bar fewer.
     */
    public static volatile int UNFILED = -1;
    /** Strange side GW9-GW13: the first slot version whose Redacted pieces carry the odd overlays. */
    public static final int ODD_FROM = 3;
    /** How many Redacted pieces carry one. */
    static final double ODD_CHANCE = 0.35;
    /** Strange side OP1: the first Misfiled floor, where pieces start to warp ({@link Warps}). */
    public static final int MISFILED = 10;
    /** Strange side OP1: the first Unfinished floor (and SB1, SB4-SB7's shallowest). */
    public static final int UNFINISHED_FROM = 20;
    /** Chance a Misfiled piece is warped. */
    static final double WARPED = 0.75;

    /** What stacks on a floor as it goes down. */
    public enum Mutation {
        /** The seam halls between pieces stretch to twice their width and more. */
        LONG_HALLS,
        /** Knee-deep water through the seam halls. */
        FLOODED_SEAMS,
        /** Some pieces with every light dead. */
        DARK_ROOMS,
        /** Some pieces with every light flickering. */
        FLICKER,
        // ---- strange side (OP2), version 2 slots from B10 on, rolled from their own stream ----
        /** The outer wall is gone but round the lifts: walk off one edge and come in from the opposite one. */
        WRAP,
        /** As WRAP, but the far side is one piece over: off the north edge, in from the south a piece to the east. */
        ESCHER,
        /** Two or three pieces built ceiling-down ({@link Warps.Kind#FLIP}). */
        UPSIDE_DOWN,
        /** Every piece's storeys above the ground are another level's ({@link Warps.Kind#INTERLEAVE}). */
        STACKED,
        /** Every sound but footsteps muffled (the client's QuietFloor). */
        QUIET,
        /** The far lift doesn't always go down: one ride in three lands on an earlier floor. */
        WRONG_LIFT,
        /** OP2e: every {@link #CLOCK_TICKS} one piece is redrawn as another of its level's regions, in a visible shift. */
        CLOCKWORK
    }

    /** OP2e: how often a Clockwork floor shifts a piece, ticks; how many Misfiled-or-deeper floors are Clockwork. */
    public static final int CLOCK_TICKS = 1800;
    static final double CLOCKWORK_CHANCE = 0.3;

    /**
     * OP2e: how many times piece {@code index} of the floor in {@code slot} has shifted (the runtime's count, kept with
     * the slot; 0 until it shifts). Set by the server; a piece's region epoch is moved on by it.
     */
    public static volatile java.util.function.IntBinaryOperator SHIFTS = (slot, index) -> 0;

    /** The mutations a floor rolled before the strange side, in their old order (old floors roll from this list). */
    static final List<Mutation> ORIGINAL = List.of(Mutation.LONG_HALLS, Mutation.FLOODED_SEAMS, Mutation.DARK_ROOMS, Mutation.FLICKER);
    /** The strange side's mutations. */
    static final List<Mutation> STRANGE = List.of(Mutation.WRAP, Mutation.ESCHER, Mutation.UPSIDE_DOWN, Mutation.STACKED, Mutation.QUIET,
            Mutation.WRONG_LIFT);

    /** Strange side OP1: what kind of wrongness a depth has. */
    public enum Stratum {
        /** B1-B9: stitched levels, as they always were. */
        ANNEXED,
        /** B10-B19: pieces warp ({@link Warps}). */
        MISFILED,
        /** B20-B29: warped, and half built ({@link Warps.Piece#unfinished}). */
        UNFINISHED,
        /** B30 on: House Rules (strange side step 5); drawn as Unfinished until then. */
        REDACTED;

        public static Stratum of(int depth, int version) {
            if (version < 2 || depth < OffPlanLevel.MISFILED) return ANNEXED;
            return depth < 20 ? MISFILED : depth < 30 ? UNFINISHED : REDACTED;
        }
    }

    /** One piece: which level, which of its regions at which epoch, where its window sits (local), its lights. */
    public record Patch(int index, String source, int rx, int rz, int epoch, int wx, int wz, int size, int lamp, List<Warps.Warp> warps) {
        public Patch(int index, String source, int rx, int rz, int epoch, int wx, int wz, int size, int lamp) {
            this(index, source, rx, rz, epoch, wx, wz, size, lamp, List.of());
        }
    }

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
        /**
         * Where the floor's own square starts in the slot, on both axes: 0, or {@link #size} on a wrapping floor, whose
         * copies lie all round it. Every local position above already has it added; {@link Patch} windows do not.
         */
        public final int base;
        /** How far east the far side lies on an Escher floor (0 on a plain WRAP). */
        public final int shear;
        public final Stratum stratum;

        Floor(int depth, long seed, List<String> sources, List<Patch> patches, Set<Mutation> mutations, int seam, boolean boss,
              @Nullable String bossSource, @Nullable int[] arena) {
            this(depth, seed, sources, patches, mutations, seam, boss, bossSource, arena, Stratum.ANNEXED);
        }

        Floor(int depth, long seed, List<String> sources, List<Patch> patches, Set<Mutation> mutations, int seam, boolean boss,
              @Nullable String bossSource, @Nullable int[] arena, Stratum stratum) {
            this.depth = depth;
            this.seed = seed;
            this.sources = sources;
            this.patches = patches;
            this.mutations = mutations;
            this.seam = seam;
            this.size = SIDE * BOX + (SIDE + 1) * seam;
            this.boss = boss;
            this.bossSource = bossSource;
            this.stratum = stratum;
            boolean wraps = mutations.contains(Mutation.WRAP) || mutations.contains(Mutation.ESCHER);
            this.base = wraps ? size : 0;
            this.shear = mutations.contains(Mutation.ESCHER) ? BOX + seam : 0;
            this.arena = arena == null ? null
                    : new int[] {arena[0] + base, arena[1], arena[2] + base, arena[3] + base, arena[4], arena[5] + base};
            this.entry = new int[] {base + 3, 1, base + size - 1};
            this.exit = new int[] {base + size - 4, 1, base};
            this.arrival = new int[] {base + 3, 1, base + size - 3};
        }

        public boolean wraps() {
            return base > 0;
        }

        /** Strange side step 5: how many of a Redacted floor's pieces have a black bar across them. */
        public static final double BARRED = 0.4;

        /**
         * Piece {@code p}'s black bar, or null: a band across the piece's window (window-local), {axis (0: across x, a
         * run of z; 1: across z, a run of x), from, to (exclusive)}. Only Redacted floors, never a boss floor.
         */
        @Nullable
        public int[] bar(Patch p) {
            int[] b = rolledBar(p);
            if (b == null || depth != UNFILED) return b;
            // Withheld Index V8's tell: on the Unfiled Drawer's floor the first bar is missing (the floor is one short).
            for (Patch q : patches) {
                if (q.index() == p.index()) return null;
                if (rolledBar(q) != null) return b;
            }
            return b;
        }

        @Nullable
        private int[] rolledBar(Patch p) {
            if (stratum != Stratum.REDACTED || boss || p.size() < 12) return null;
            SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, p.index()), Seeds.ofString("black_bar")));
            if (!r.chance(BARRED)) return null;
            int thick = 4 + r.nextInt(4), from = 2 + r.nextInt(Math.max(1, p.size() - 4 - thick));
            int[] bar = {r.nextInt(2), from, from + thick};
            // Never over where anyone steps out of a lift, or the lifts themselves.
            for (int[] at : new int[][] {arrival, entry, exit}) {
                int x = at[0] - base - p.wx(), z = at[2] - base - p.wz();
                if (x < -2 || z < -2 || x > p.size() + 2 || z > p.size() + 2) continue;
                int v = bar[0] == 0 ? z : x;
                if (v >= bar[1] - 2 && v < bar[2] + 2) return null;
            }
            return bar;
        }

        /** Whether window-local column (x, z) is under {@code bar}. */
        public static boolean barred(int[] bar, int x, int z) {
            int v = bar[0] == 0 ? z : x;
            return v >= bar[1] && v < bar[2];
        }

        /**
         * Slot-local column (x, z) to the floor's own (from its square's corner): itself, or on a wrapping floor the
         * column it copies. Null when it's outside the floor and its copies.
         */
        @Nullable
        public int[] canonical(int x, int z) {
            int lx = x - base, lz = z - base;
            if (!wraps()) return new int[] {lx, lz};
            if (lx < -size || lz < -size || lx >= 2 * size || lz >= 2 * size) return null;
            int kz = Math.floorDiv(lz, size);
            lz -= kz * size;
            lx -= kz * shear;
            lx = Math.floorMod(lx, size);
            return new int[] {lx, lz};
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
            if (stratum != Stratum.ANNEXED) b.append(" ").append(stratum.name().toLowerCase());
            if (!mutations.isEmpty()) b.append(" ").append(mutations);
            if (boss) b.append(" boss ").append(bossSource);
            for (Patch p : patches) {
                if (p.warps().isEmpty()) continue;
                b.append(" ").append(p.index()).append(":");
                for (Warps.Warp w : p.warps()) b.append(w.describe()).append(p.warps().indexOf(w) < p.warps().size() - 1 ? "+" : "");
            }
            return b.toString();
        }
    }

    /** The two numbers a slot is rolled from: its depth and the world secret's seed when it was made. */
    public record SlotInfo(int depth, long secretSeed, int version) {
        /** A slot made before the strange side (version 1). */
        public SlotInfo(int depth, long secretSeed) {
            this(depth, secretSeed, 1);
        }
    }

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
        f = roll(info.secretSeed(), info.depth(), info.version(), plans);
        if (floors.size() > 256) floors.clear();
        floors.put(slot, f);
        return f;
    }

    // ---- rolling -------------------------------------------------------------------------------------

    /** The floor at {@code depth} (1 = B1) for a world secret. */
    public static Floor roll(long secretSeed, int depth, Function<String, LevelPlan> plans) {
        return roll(secretSeed, depth, 1, plans);
    }

    /** The floor at {@code depth} for a world secret, as a slot of {@code version} rolls it. */
    public static Floor roll(long secretSeed, int depth, int version, Function<String, LevelPlan> plans) {
        long seed = Seeds.combine(Seeds.combine(secretSeed, Seeds.ofString("off_plan")), depth);
        SeededRandom r = new SeededRandom(seed);
        boolean boss = depth % BOSS_EVERY == 0;
        int n = boss || depth < 4 ? 2 : 3;
        List<String> pool = new ArrayList<>(SOURCES);
        List<String> sources = new ArrayList<>();
        for (int i = 0; i < n; i++) sources.add(pool.remove(r.nextInt(pool.size())));
        // Mutations: one more every third floor, up to all of them.
        Set<Mutation> mutations = EnumSet.noneOf(Mutation.class);
        List<Mutation> left = new ArrayList<>(ORIGINAL);
        for (int i = 0; i < depth / 3 && !left.isEmpty(); i++) mutations.add(left.remove(r.nextInt(left.size())));
        Stratum stratum = Stratum.of(depth, version);
        // Strange side: its mutations from their own stream (one from B10, one more every fourth floor), never both wraps.
        SeededRandom sr = new SeededRandom(Seeds.combine(seed, Seeds.ofString("strange_mutations")));
        if (stratum != Stratum.ANNEXED) {
            List<Mutation> strange = new ArrayList<>(STRANGE);
            for (int i = 0; i < 1 + (depth - MISFILED) / 4 && !strange.isEmpty(); i++) {
                Mutation m = strange.remove(sr.nextInt(strange.size()));
                mutations.add(m);
                if (m == Mutation.WRAP) strange.remove(Mutation.ESCHER);
                if (m == Mutation.ESCHER) strange.remove(Mutation.WRAP);
            }
        }
        // OP2e: Clockwork from a stream of its own, so no floor's other rolls change (and it changes nothing until it shifts).
        // (Never on a wrapping floor: its far copies would fall out of step.)
        if (stratum != Stratum.ANNEXED && !mutations.contains(Mutation.WRAP) && !mutations.contains(Mutation.ESCHER) && new SeededRandom(Seeds.combine(seed, Seeds.ofString("clockwork"))).chance(CLOCKWORK_CHANCE))
            mutations.add(Mutation.CLOCKWORK);
        int seam = mutations.contains(Mutation.LONG_HALLS) ? LONG_SEAM : SEAM;
        String bossSource = boss ? (sources.get(0).equals("lobby") ? sources.get(1) : sources.get(0)) : null;
        int rot = r.nextInt(n);
        List<Patch> patches = new ArrayList<>();
        int[] arena = null;
        // Strange side: warps roll from their own stream, so everything above rolls as it always has.
        SeededRandom wr = new SeededRandom(Seeds.combine(seed, Seeds.ofString("warps")));
        boolean misfiled = stratum != Stratum.ANNEXED;
        // Upside down: two or three pieces (never the arena) flipped.
        Set<Integer> flipped = new java.util.HashSet<>();
        // GW9-GW13 from a stream of their own (version 3 slots), so a version 2 floor still rolls as it did.
        SeededRandom or = new SeededRandom(Seeds.combine(seed, Seeds.ofString("odd_warps")));
        boolean odds = version >= ODD_FROM && stratum == Stratum.REDACTED, modelled = false;
        if (mutations.contains(Mutation.UPSIDE_DOWN)) {
            int want = 2 + sr.nextInt(2);
            while (flipped.size() < want) {
                int i = sr.nextInt(SIDE * SIDE);
                if (!(boss && i == SIDE * SIDE / 2)) flipped.add(i);
            }
        }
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
                List<Warps.Warp> warps = List.of();
                if (misfiled && !middle && wr.chance(WARPED)) warps = Warps.roll(wr, src, SOURCES);
                if (!middle && (flipped.contains(idx) || mutations.contains(Mutation.STACKED))) {
                    List<Warps.Warp> w = new ArrayList<>(warps);
                    if (flipped.contains(idx)) {
                        w.removeIf(x -> x.kind().space);
                        w.add(new Warps.Warp(Warps.Kind.FLIP, "", 0, 0, 0, 0, 0, sr.nextLong()));
                    }
                    if (mutations.contains(Mutation.STACKED) && w.stream().noneMatch(x -> x.kind() == Warps.Kind.INTERLEAVE)) {
                        w.removeIf(x -> !x.kind().space);
                        List<String> others = new ArrayList<>(sources);
                        others.remove(src);
                        if (others.isEmpty()) others.addAll(SOURCES);
                        others.remove(src);
                        String o = others.get(sr.nextInt(others.size()));
                        w.add(new Warps.Warp(Warps.Kind.INTERLEAVE, o, 2000 + sr.nextInt(4000), 2000 + sr.nextInt(4000),
                                Epochs.MODERN | (1 + sr.nextInt(1 << 20)), 0, 0, sr.nextLong()));
                    }
                    warps = List.copyOf(w);
                }
                if (stratum.compareTo(Stratum.UNFINISHED) >= 0 && !middle) {
                    List<Warps.Warp> w = new ArrayList<>(warps);
                    w.add(new Warps.Warp(Warps.Kind.UNFINISHED, "", 0, 0, 0, 0, 0, sr.nextLong()));
                    if (odds && or.chance(ODD_CHANCE)) {
                        List<Warps.Kind> ks = new ArrayList<>(Warps.ODD);
                        if (modelled) ks.remove(Warps.Kind.RECURSION); // one model a floor
                        Warps.Kind k = ks.get(or.nextInt(ks.size()));
                        modelled |= k == Warps.Kind.RECURSION;
                        w.add(new Warps.Warp(k, "", 0, 0, 0, or.nextInt(2), 0, or.nextLong()));
                    }
                    warps = List.copyOf(w);
                }
                patches.add(new Patch(idx, src, rx, rz, epoch, wx, wz, span + 1, lamp, warps));
                if (lair != null) {
                    int ox = rx * plan.span(), oz = rz * plan.span();
                    int drop = drop(src);
                    arena = new int[] {lair[0] - ox + wx, lair[1] - drop, lair[2] - oz + wz, lair[3] - ox + wx, Math.min(HEIGHT - 2, lair[4] - drop), lair[5] - oz + wz};
                }
            }
        }
        return new Floor(depth, seed, List.copyOf(sources), List.copyOf(patches), mutations, seam, boss, bossSource, arena, stratum);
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
                int[] c = f.canonical(x - o[0], z - o[1]);
                if (c == null) solid(x, z, out);
                else if (f.inWindow(c[0], c[1]) == null) column(f, c[0], c[1], x, z, out);
            }
        }
        // Each window (or, on a wrapping floor, each copy of one) in one go from its own level.
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (int x = x0; x < x0 + sizeX; x++) {
            for (int z = z0; z < z0 + sizeZ; z++) {
                int slot = slotOf(x, z);
                Floor f = floor(slot);
                if (f == null) continue;
                int[] o = origin(slot);
                int[] c = f.canonical(x - o[0], z - o[1]);
                Patch p = c == null ? null : f.inWindow(c[0], c[1]);
                if (p == null) continue;
                // Where this copy's corner sits: the slot's, plus the floor's base, plus the copy's shift.
                int[] at = {x - c[0], z - c[1]};
                if (!done.add(Seeds.combine(Seeds.combine(slot, p.index()), Seeds.combine(at[0], at[1])))) continue;
                window(slot, f, p, at, Math.max(x0, at[0] + p.wx()), Math.max(z0, at[1] + p.wz()),
                        Math.min(x0 + sizeX, at[0] + p.wx() + p.size()), Math.min(z0 + sizeZ, at[1] + p.wz() + p.size()), out);
            }
        }
    }

    private static void solid(int x, int z, Out out) {
        for (int y = 0; y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
    }

    /** A window's part of a box (world x/z from {@code ax..bx-1}, {@code az..bz-1}), drawn by its own level. */
    private void window(int slot, Floor f, Patch p, int[] o, int ax, int az, int bx, int bz, Out drawn) {
        // OP2e: a Clockwork floor's shifted piece is drawn from a later region of its level.
        int epoch = p.epoch() + (f.mutations.contains(Mutation.CLOCKWORK) ? SHIFTS.applyAsInt(slot, p.index()) : 0);
        // Strange side step 5: a Redacted piece's black bar, drawn solid black over whatever is there.
        int[] bar = UNBARRED.get() ? null : f.bar(p);
        int bx0 = o[0] + p.wx(), bz0 = o[1] + p.wz();
        Out out = bar == null ? drawn : (x, y, z, t) -> drawn.set(x, y, z, Floor.barred(bar, x - bx0, z - bz0) ? Tile.REDACTED : t);
        LevelPlan plan = plans.apply(p.source());
        if (!p.warps().isEmpty()) {
            int wx = o[0] + p.wx(), wz = o[1] + p.wz();
            piece(f, p, epoch).draw(ax - wx, az - wz, bx - wx, bz - wz,
                    (x, y, z, t) -> out.set(x + wx, y, z + wz, lamp(t, p.lamp())));
            if (!MODELLING.get() && p.warps().stream().anyMatch(w -> w.kind() == Warps.Kind.RECURSION)) model(slot, f, p, o, ax, az, bx, bz, out);
            return;
        }
        int span = plan.span();
        int sx = p.rx() * span + (ax - o[0] - p.wx()), sz = p.rz() * span + (az - o[1] - p.wz());
        int dx = ax - sx, dz = az - sz, drop = drop(p.source());
        plan.fill(sx, sz, bx - ax, bz - az, (rx, rz) -> epoch, (x, y, z, t) -> {
            int ly = y - drop;
            if (ly >= 0 && ly < HEIGHT) out.set(x + dx, ly, z + dz, lamp(t, p.lamp()));
        });
        // A level shorter than this one: solid above it.
        for (int x = ax; x < bx; x++)
            for (int z = az; z < bz; z++)
                for (int y = plan.height() - drop; y < HEIGHT; y++) out.set(x, y, z, Tile.FILLER);
    }

    // ---- GW11, the floor's model ----------------------------------------------------------------------

    /** Set while the model samples the floor it stands on (so a model never holds a model). */
    private static final ThreadLocal<Boolean> MODELLING = ThreadLocal.withInitial(() -> false);

    /**
     * Piece {@code p}'s model box, window-local: {x0, z0, side}. Each piece is three cells of it (the seams one): a cell is
     * the piece's own floor where it's open and its wall where it isn't, read at head height, as the floor is drawn now
     * (a Clockwork shift included).
     */
    public static int[] modelBox(Patch p) {
        int c = p.size() / 2, m = Warps.MODEL / 2;
        return new int[] {c - m, c - m, Warps.MODEL};
    }

    private void model(int slot, Floor f, Patch p, int[] o, int ax, int az, int bx, int bz, Out out) {
        int[] mb = modelBox(p);
        int mx0 = o[0] + p.wx() + mb[0], mz0 = o[1] + p.wz() + mb[1];
        if (bx <= mx0 || ax >= mx0 + mb[2] || bz <= mz0 || az >= mz0 + mb[2]) return;
        MODELLING.set(true);
        try {
            for (int x = Math.max(ax, mx0); x < Math.min(bx, mx0 + mb[2]); x++) {
                for (int z = Math.max(az, mz0); z < Math.min(bz, mz0 + mb[2]); z++) {
                    int i = x - mx0, k = z - mz0;
                    int pi = (i - 1) / 4, pk = (k - 1) / 4, ci = (i - 1) % 4, ck = (k - 1) % 4;
                    // The seam halls: the table's own top.
                    if (i == 0 || k == 0 || ci == 3 || ck == 3 || pi >= SIDE || pk >= SIDE) continue;
                    Patch q = f.patches.get(pk * SIDE + pi);
                    int lx = q.size() * (ci * 2 + 1) / 6, lz = q.size() * (ck * 2 + 1) / 6;
                    int at = sample(slot, f, q, o, lx, lz, 2);
                    Looks look = looks(q.source());
                    out.set(x, 1, z, look.floor());
                    if (!Tile.open(at)) out.set(x, 2, z, look.wall());
                }
            }
        } finally {
            MODELLING.set(false);
        }
    }

    /** What piece {@code q} holds at window-local (lx, lz), height y, as drawn now. */
    private int sample(int slot, Floor f, Patch q, int[] o, int lx, int lz, int y) {
        int[] got = {Tile.FILLER};
        int x = o[0] + q.wx() + lx, z = o[1] + q.wz() + lz;
        window(slot, f, q, o, x, z, x + 1, z + 1, (gx, gy, gz, t) -> {
            if (gy == y) got[0] = t;
        });
        return got[0];
    }

    /** Set while a black bar is drawn back in (strange.BlackBars): what's under it, without it. */
    public static final ThreadLocal<Boolean> UNBARRED = ThreadLocal.withInitial(() -> false);

    /** Warped pieces by floor seed and index, so each one's passages are worked out once. */
    private final Map<Long, Warps.Piece> pieces = new ConcurrentHashMap<>();

    /** A warped patch's piece. */
    public Warps.Piece piece(Floor f, Patch p) {
        return piece(f, p, p.epoch());
    }

    /** As {@link #piece(Floor, Patch)}, drawn from region epoch {@code epoch} (a Clockwork shift). */
    public Warps.Piece piece(Floor f, Patch p, int epoch) {
        long key = Seeds.combine(Seeds.combine(f.seed, p.index()), epoch);
        Warps.Piece w = pieces.get(key);
        if (w != null) return w;
        if (pieces.size() > 64) pieces.clear();
        w = new Warps.Piece(plans.apply(p.source()), p.rx(), p.rz(), epoch, drop(p.source()), p.size(), HEIGHT, p.warps(), plans);
        pieces.put(key, w);
        return w;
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
        boolean edge = lx == 0 || lz == 0 || lx == n - 1 || lz == n - 1;
        // A wrapping floor keeps its outer wall only round the lifts.
        boolean wall = edge && (!f.wraps() || liftWall(f, lx, lz)) || pillar(f, lx, lz);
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
        int b = f.base;
        return Math.abs(lx + b - f.arrival[0]) + Math.abs(lz + b - f.arrival[2]) > 4 && Math.abs(lx + b - f.exit[0]) + Math.abs(lz + b - f.exit[2]) > 4;
    }

    /** On a wrapping floor, the stretch of outer wall the lifts are set in (floor-local). */
    static boolean liftWall(Floor f, int lx, int lz) {
        int b = f.base;
        return lz == f.size - 1 && Math.abs(lx + b - f.entry[0]) <= 3 || lz == 0 && Math.abs(lx + b - f.exit[0]) <= 3;
    }

    // ---- wrapping (strange side OP2a, OP2b) ----------------------------------------------------------

    /** How far past an edge you step before you're moved (the copies beyond look just like what you come to). */
    static final int WRAP_STEP = 2;

    @Override
    public boolean hasFolds() {
        return true;
    }

    /** On a wrapping floor, past an edge into the copy beyond: moved by one floor (and on an Escher floor, its shear). */
    @Override
    public Piece.Fold foldAt(double x, double y, double z, Epochs epochs) {
        int slot = slotOf((int) Math.floor(x), (int) Math.floor(z));
        Floor f = floor(slot);
        if (f == null || !f.wraps()) return null;
        int[] o = origin(slot);
        double lx = x - o[0] - f.base, lz = z - o[1] - f.base;
        int n = f.size;
        double big = 1e7;
        if (lz < -WRAP_STEP) return new Piece.Fold(-big, -big, -big, big, big, o[1] + f.base - WRAP_STEP, f.shear, 0, n);
        if (lz >= n + WRAP_STEP) return new Piece.Fold(-big, -big, o[1] + f.base + n + WRAP_STEP, big, big, big, -f.shear, 0, -n);
        if (lx < -WRAP_STEP) return new Piece.Fold(-big, -big, -big, o[0] + f.base - WRAP_STEP, big, big, n, 0, 0);
        if (lx >= n + WRAP_STEP) return new Piece.Fold(o[0] + f.base + n + WRAP_STEP, -big, -big, big, big, big, -n, 0, 0);
        return null;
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
        int[] c = f.canonical(x - o[0], z - o[1]);
        Patch p = c == null ? null : f.inWindow(c[0], c[1]);
        return ID + " slot " + slot + " " + f.describe() + (p == null ? " seam" : " in " + p.source() + (p.warps().isEmpty() ? "" : " " + p.warps()));
    }
}
