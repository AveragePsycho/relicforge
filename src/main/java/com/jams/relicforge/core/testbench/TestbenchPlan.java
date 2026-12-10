package com.jams.relicforge.core.testbench;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.visual.FoundryBuild;
import com.jams.relicforge.core.guide.visual.StationViewer;
import com.jams.relicforge.core.workshop.StationBody;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The testbench (Jams 2026-12-10: "a testing scene that allows for a complete testing workflow"): one plaza with every
 * workshop station built out to its top level, a whole foundry, the alchemy lab, a store of chests and a roofed mob yard
 * for gore and limb tests. {@code /relicforge testbench} lays it down beside the player ({@code testbench.Testbench}).
 *
 * <p>It is built from the guide's own example builds ({@link StationViewer#example} on a Resonant footing, and
 * {@link FoundryBuild}), which the tests already hold to the stations' rules, so the bench follows the stations as they
 * change: a new station or part shows up here without anyone editing this file. Pure: block ids and properties only.
 *
 * <p>Frame: x across, z away from the store, y up; layer 0 is the floor (obsidian, a Resonant footing everywhere, lit by
 * crying obsidian), everything stands on layer 1 and up.
 */
public final class TestbenchPlan {
    private TestbenchPlan() {}

    /** A block: its id ({@code ns:path}), where, and its properties (a property the block lacks is skipped when placed). */
    public record Block(String id, int x, int y, int z, Map<String, String> props) {}

    /** A station's core, the level it should read once built, and where it is. */
    public record Core(String station, int x, int y, int z, int level) {}

    /** A chest of the store: where, and whether it is the left half of a double (its partner is one block west). */
    public record Chest(int x, int y, int z) {}

    /** Where mobs go: a pen's inside ({@code x0..x1, z0..z1}) of a kind ("hostile", "passive"), or a dummy's pad ("dummy"). */
    public record Pen(String kind, int x0, int z0, int x1, int z1) {}

    /** The whole bench. {@code createOnly} blocks are placed only with Create installed. */
    public record Plan(int sx, int sy, int sz, List<Block> blocks, List<Block> createOnly, List<Core> cores, List<Chest> chests,
                       List<Pen> pens, int[] entrance) {}

    /** The largest the bench may grow: the GameTest plot (structures/testbench_empty.nbt) is this size. */
    public static final int MAX_X = 64, MAX_Y = 16, MAX_Z = 72;
    /** How high the plaza is cleared above the floor. */
    public static final int CLEAR = 12;
    /** Blocks between pieces, so no station's bolted parts touch another's body. */
    static final int GAP = 3;
    /** The store: double chests along a row, two high. */
    public static final int CHEST_PAIRS = 12, CHEST_ROWS = 2;
    /** The mob yard's depth and its roof's height. */
    static final int YARD_DEPTH = 15, ROOF = 6;

    public static final String FLOOR = "minecraft:obsidian", LIGHT = "minecraft:crying_obsidian";

    /** Lab blocks round the Athanor, all within its reach (workshop.Workshop.RADIUS). */
    static final String[] LAB = {"mortar", "crucible", "alembic", "sealing_bench"};

    /** A piece of the plaza before it is set in place: its blocks in its own frame, and its cores. */
    private static final class Piece {
        final String name;
        final List<Block> blocks = new ArrayList<>();
        final List<Core> cores = new ArrayList<>();
        final boolean create;

        Piece(String name, boolean create) {
            this.name = name;
            this.create = create;
        }

        int minX() {
            return blocks.stream().mapToInt(Block::x).min().orElse(0) - 1;
        }

        int maxX() {
            return blocks.stream().mapToInt(Block::x).max().orElse(0) + 1;
        }

        int minZ() {
            return blocks.stream().mapToInt(Block::z).min().orElse(0) - 1;
        }

        int maxZ() {
            return blocks.stream().mapToInt(Block::z).max().orElse(0) + 1;
        }
    }

    private static Map<String, String> props(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static final String[] FACING = {"north", "east", "south", "west"};

    private static String id(String raw) {
        return raw.contains(":") ? raw : "relicforge:" + raw;
    }

    /** A guide example as blocks, its footing left to the plaza's floor. */
    private static void example(Piece p, StationViewer.Example ex, String station, int level) {
        List<Canvas.Placed> placed = StationViewer.placed(ex, null, 0, 0, 0, 0);
        for (Canvas.Placed b : placed) {
            int x = (int) Math.round(b.x()), y = (int) Math.round(b.y()), z = (int) Math.round(b.z());
            if (y <= 0) continue; // the footing: the plaza's floor is the same Resonant stone
            String id = id(b.block());
            Map<String, String> pr = props("facing", FACING[b.facing() & 3]);
            p.blocks.add(new Block(id, x, y, z, pr));
            if (id.equals(id(station)) && p.cores.stream().noneMatch(c -> c.station().equals(station)))
                p.cores.add(new Core(station, x, y, z, level));
        }
    }

    /** Every station but the kiln, built as the guide's Resonant example. */
    private static List<Piece> stations() {
        List<Piece> out = new ArrayList<>();
        for (String s : StationViewer.STATIONS) {
            if (s.equals("relic_forge")) continue; // the foundry is the kiln, with its pour
            StationViewer.Example ex = onTheDais(StationViewer.example(s, 2));
            Piece p = new Piece(s, false);
            example(p, ex, s, ex.rig().level());
            if (s.equals("resonance_altar")) standingStones(p);
            out.add(p);
        }
        return out;
    }

    /**
     * A station that stands on a tall body (the Soul Font on its three-step dais) keeps its room parts on the floor two
     * blocks off in the guide's example. In the open a room part only counts within {@link StationBody#OPEN_RISE} of the
     * core's layer, so there they don't count: here they stand on the dais's steps instead, touching it.
     */
    static StationViewer.Example onTheDais(StationViewer.Example ex) {
        StationBody.Spec spec = StationBody.of(ex.station());
        if (spec == null || !spec.under()) return ex;
        StationViewer.Block core = null;
        Set<Long> taken = new java.util.HashSet<>();
        List<StationViewer.Block> body = new ArrayList<>();
        for (StationViewer.Block b : ex.blocks()) {
            taken.add(pos(b.x(), b.y(), b.z()));
            if (b.line().isEmpty()) core = b;
            if (b.line().equals("body")) body.add(b);
        }
        if (core == null) return ex;
        final StationViewer.Block c = core;
        // Spots on the steps: on top of a body block, free, nearest the core first and highest first.
        List<int[]> spots = new ArrayList<>();
        for (StationViewer.Block b : body) if (!taken.contains(pos(b.x(), b.y() + 1, b.z()))) spots.add(new int[]{b.x(), b.y() + 1, b.z()});
        spots.sort(java.util.Comparator.<int[]>comparingInt(q -> -q[1]).thenComparingInt(q -> Math.abs(q[0] - c.x()) + Math.abs(q[2] - c.z())));
        List<StationViewer.Block> out = new ArrayList<>();
        int next = 0;
        for (StationViewer.Block b : ex.blocks()) {
            StationBody.Part part = spec.part(b.line());
            boolean low = part != null && part.room() && Math.abs(b.y() - c.y()) > StationBody.OPEN_RISE;
            if (low && next < spots.size()) {
                int[] q = spots.get(next++);
                out.add(new StationViewer.Block(q[0], q[1], q[2], b.colour(), b.height(), b.line()));
            } else out.add(b);
        }
        return new StationViewer.Example(ex.station(), ex.grade(), ex.size(), out, ex.parts());
    }

    /** The Attunement Circle's standing stones: a ring four out from the altar, where nothing else stands. */
    private static void standingStones(Piece p) {
        Core c = p.cores.get(0);
        int[][] ring = {{4, 0}, {-4, 0}, {0, 4}, {0, -4}, {3, 3}, {-3, 3}, {3, -3}, {-3, -3}};
        for (int[] d : ring) {
            int x = c.x() + d[0], z = c.z() + d[1];
            boolean free = p.blocks.stream().noneMatch(b -> b.x() == x && b.z() == z);
            if (free) for (int y = 1; y <= 2; y++) p.blocks.add(new Block("minecraft:chiseled_polished_blackstone", x, y, z, Map.of()));
        }
    }

    /**
     * The foundry (rf773, {@link FoundryBuild}) on Resonant walls, with the parts that take its kiln to the top: two Kiln
     * Bellows against its wall and a chimney four high on its roof.
     */
    private static Piece foundry() {
        StationViewer.Example base = FoundryBuild.build();
        List<StationViewer.Block> blocks = new ArrayList<>(base.blocks());
        Map<String, Integer> parts = new LinkedHashMap<>(base.parts());
        // The kiln's walls run x 0-3, z 0-2, y 1-5 round a hollow x 1-2, z 1, y 1-4; the Casting Forge sits in the east
        // wall. A part counts where it touches a wall block beside the hollow: the bellows against the north wall, the
        // chimney up from the roof over the hollow.
        add(blocks, parts, 1, 1, -1, "bellows");
        add(blocks, parts, 2, 1, -1, "bellows");
        for (int y = 6; y <= 9; y++) add(blocks, parts, 2, y, 1, "chimney");
        StationViewer.Example ex = new StationViewer.Example("relic_forge", 5, base.size(), blocks, parts);
        Piece p = new Piece("foundry", false);
        example(p, ex, "relic_forge", foundryLevel(base.size()));
        return p;
    }

    private static void add(List<StationViewer.Block> blocks, Map<String, Integer> parts, int x, int y, int z, String line) {
        blocks.add(new StationViewer.Block(x, y, z, 0, 1, line));
        parts.merge(line, 1, Integer::sum);
    }

    /** What the foundry's kiln reads as: a Resonant hollow with its bellows and chimney. */
    static int foundryLevel(int hollow) {
        StationBody.Spec spec = StationBody.of("relic_forge");
        List<String> found = List.of("bellows", "bellows", "chimney", "chimney", "chimney", "chimney");
        return StationBody.assemble(spec, hollow, 5, found).level();
    }

    /** The alchemy lab: the Athanor with its four stations round it, Resonant. */
    private static Piece lab() {
        Piece p = new Piece("lab", false);
        Map<String, String> pr = props("facing", "south", "tier", "resonant");
        p.blocks.add(new Block("relicforge:athanor", 2, 1, 2, pr));
        int[][] at = {{0, 0}, {4, 0}, {0, 4}, {4, 4}};
        for (int i = 0; i < LAB.length; i++) p.blocks.add(new Block("relicforge:" + LAB[i], at[i][0], 1, at[i][1], pr));
        return p;
    }

    /** The odd stations and vanilla's own tables: Reheating Forge, Pattern Bench, and the blocks a smith reaches for. */
    private static Piece corner() {
        Piece p = new Piece("corner", false);
        p.blocks.add(new Block("relicforge:bellows_furnace", 0, 1, 0, props("facing", "south")));
        p.blocks.add(new Block("relicforge:pattern_bench", 2, 1, 0, props("facing", "south")));
        p.blocks.add(new Block("minecraft:crafting_table", 4, 1, 0, Map.of()));
        p.blocks.add(new Block("minecraft:smithing_table", 6, 1, 0, Map.of()));
        p.blocks.add(new Block("minecraft:anvil", 0, 1, 2, props("facing", "east")));
        p.blocks.add(new Block("minecraft:grindstone", 2, 1, 2, props("face", "floor", "facing", "south")));
        p.blocks.add(new Block("minecraft:water_cauldron", 4, 1, 2, props("level", "3")));
        p.blocks.add(new Block("minecraft:brewing_stand", 6, 1, 2, Map.of()));
        p.blocks.add(new Block("minecraft:enchanting_table", 3, 1, 5, Map.of()));
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 2; y++) p.blocks.add(new Block("minecraft:bookshelf", x, y, 7, Map.of()));
        return p;
    }

    /** Create integration: a Mana Brazier heating a Basin. Placed only with Create installed. */
    private static Piece create() {
        Piece p = new Piece("create", true);
        p.blocks.add(new Block("relicforge:mana_brazier", 0, 1, 0, props("blaze", "kindled", "fierce", "false")));
        p.blocks.add(new Block("create:basin", 0, 2, 0, Map.of()));
        return p;
    }

    /** The bench. */
    public static Plan build() {
        List<Piece> pieces = new ArrayList<>(stations());
        pieces.add(foundry());
        pieces.add(lab());
        pieces.add(corner());
        pieces.add(create());

        List<Block> out = new ArrayList<>(), createOnly = new ArrayList<>();
        List<Core> cores = new ArrayList<>();
        int sx = MAX_X;
        // The store: a row of double chests, two high, along the front.
        List<Chest> chests = new ArrayList<>();
        int storeW = CHEST_PAIRS * 2, storeX = (sx - storeW) / 2;
        for (int row = 0; row < CHEST_ROWS; row++)
            for (int i = 0; i < CHEST_PAIRS * 2; i++) chests.add(new Chest(storeX + i, 1 + row, 1));
        int[] entrance = {sx / 2, 1, 4};

        // The pieces, packed in rows from the store back.
        int z = 7, x = 2, rowDepth = 0;
        for (Piece p : pieces) {
            int w = p.maxX() - p.minX() + 1, d = p.maxZ() - p.minZ() + 1;
            if (x + w > sx - 2) {
                x = 2;
                z += rowDepth + GAP;
                rowDepth = 0;
            }
            int ox = x - p.minX(), oz = z - p.minZ();
            for (Block b : p.blocks) (p.create ? createOnly : out).add(new Block(b.id(), b.x() + ox, b.y(), b.z() + oz, b.props()));
            for (Core c : p.cores) cores.add(new Core(c.station(), c.x() + ox, c.y(), c.z() + oz, c.level()));
            x += w + GAP;
            rowDepth = Math.max(rowDepth, d);
        }
        z += rowDepth + GAP;

        // The mob yard: a roofed hall across the back, a hostile pen, a passive pen, and a line of dummies.
        List<Pen> pens = new ArrayList<>();
        int y0 = z, y1 = z + YARD_DEPTH - 1;
        for (int xx = 1; xx < sx - 1; xx++) for (int zz = y0; zz <= y1; zz++)
            out.add(new Block("minecraft:smooth_stone_slab", xx, ROOF, zz, props("type", "bottom")));
        int penZ0 = y0 + 2, penZ1 = y0 + 8;
        pen(out, pens, "hostile", 3, penZ0, 18, penZ1);
        pen(out, pens, "passive", 22, penZ0, 37, penZ1);
        // Dummies: a pad each, in a row, for aiming at limbs without being hit back.
        for (int i = 0, dx = 41; dx <= sx - 4; dx += 3, i++) {
            out.add(new Block("minecraft:polished_andesite", dx, 0, penZ0 + 3, Map.of()));
            pens.add(new Pen("dummy", dx, penZ0 + 3, dx, penZ0 + 3));
        }
        for (int dx = 4; dx <= sx - 4; dx += 3) {
            out.add(new Block("minecraft:polished_andesite", dx, 0, y1 - 2, Map.of()));
            pens.add(new Pen("dummy", dx, y1 - 2, dx, y1 - 2));
        }
        int sz = y1 + 2;

        // The floor under everything, lit on a grid.
        List<Block> floor = new ArrayList<>();
        Set<Long> set = new java.util.HashSet<>();
        for (Block b : out) if (b.y() == 0) set.add(key(b.x(), b.z()));
        for (int xx = 0; xx < sx; xx++) for (int zz = 0; zz < sz; zz++) {
            if (set.contains(key(xx, zz))) continue;
            boolean lit = xx % 6 == 3 && zz % 6 == 3;
            floor.add(new Block(lit ? LIGHT : FLOOR, xx, 0, zz, Map.of()));
        }
        floor.addAll(out);
        return new Plan(sx, CLEAR + 1, sz, floor, createOnly, cores, chests, pens, entrance);
    }

    /** A pen: an oak fence round {@code x0..x1, z0..z1} with a gate in the front. */
    private static void pen(List<Block> out, List<Pen> pens, String kind, int x0, int z0, int x1, int z1) {
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean edge = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
            if (!edge) continue;
            if (z == z0 - 1 && x == (x0 + x1) / 2) out.add(new Block("minecraft:oak_fence_gate", x, 1, z, props("facing", "south")));
            else out.add(new Block("minecraft:oak_fence", x, 1, z, Map.of()));
        }
        pens.add(new Pen(kind, x0, z0, x1, z1));
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    /** The bench's blocks by position (the last set wins), for the tests and the placer. */
    public static Map<Long, Block> byPos(List<Block> blocks) {
        Map<Long, Block> m = new HashMap<>();
        for (Block b : blocks) m.put(pos(b.x(), b.y(), b.z()), b);
        return m;
    }

    public static long pos(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }
}
