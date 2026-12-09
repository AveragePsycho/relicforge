package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.guide.visual.ShapeModels;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Side;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * rf800 (Jams 2026-11-10, "explore any other missing ponder scenes"): a Ponder scene per machine frame that had none: the
 * frame built layer by layer from the guide's own example ({@link ShapeModels#plan}, which the works core checks forms),
 * its rune carved on the keystone, and a line each on what the frame is and what the machine does. The Crushing Wheel,
 * Mana Kiln and Cistern have their own scenes in {@link AwlDemo}; the Anchor (a ring of Conduits), the Plenum Tap (a
 * Main) and the grand works are left to their guide pages.
 */
public final class FrameDemo {
    private FrameDemo() {}

    /** A machine with a scene: its kind, its rune's shape (as the rune data has it; BuildDemoTest checks), its topic. */
    public record Machine(ModuleKind kind, String shape, String topic) {
        public String id() {
            return kind.id;
        }
    }

    public static final List<Machine> MACHINES = List.of(
            new Machine(ModuleKind.WASH, "eqeqe", AwlDemo.FRAMES_ORE), new Machine(ModuleKind.SIFT, "wawwa", AwlDemo.FRAMES_ORE),
            new Machine(ModuleKind.MILL, "eweqe", AwlDemo.FRAMES_ORE), new Machine(ModuleKind.PRESS, "ddwdd", AwlDemo.FRAMES_ORE),
            new Machine(ModuleKind.MOULD, "qwwqw", AwlDemo.FRAMES_ORE), new Machine(ModuleKind.CHILL, "eaee", AwlDemo.FRAMES_ORE),
            new Machine(ModuleKind.CAULDRON, "awdwa", AwlDemo.FRAMES_ORE), new Machine(ModuleKind.BORE, "dwdwwd", AwlDemo.FRAMES_ORE),
            new Machine(ModuleKind.STILL, "wqwqw", AwlDemo.FRAMES_CRAFT), new Machine(ModuleKind.ETCHER, "dqwqd", AwlDemo.FRAMES_CRAFT),
            new Machine(ModuleKind.RELIQUARY, "awqwa", AwlDemo.FRAMES_CRAFT), new Machine(ModuleKind.CONCORD, "aqwwqa", AwlDemo.FRAMES_CRAFT),
            new Machine(ModuleKind.REAPER, "eqwqeq", AwlDemo.FRAMES_CRAFT), new Machine(ModuleKind.TENDER, "eqaqe", AwlDemo.FRAMES_CRAFT),
            new Machine(ModuleKind.TICKER, "wqeqw", AwlDemo.FRAMES_CRAFT),
            // Create integration: the Mana Governor, its scene shown only with Create (it turns Create's shaft).
            new Machine(ModuleKind.GOVERNOR, "wweeww", AwlDemo.GEARS));

    public static List<BuildDemo> all() {
        List<BuildDemo> out = new ArrayList<>();
        for (Machine m : MACHINES) out.add(scene(m));
        return out;
    }

    /** The scene ids filed under {@code topic}, in order (a guide page plays them). */
    public static List<String> ids(String topic) {
        List<String> out = new ArrayList<>();
        for (Machine m : MACHINES) if (m.topic().equals(topic)) out.add("frame_" + m.id());
        return out;
    }

    /** The frame stone of each grade, as the scenes build it. */
    static final String[] FRAME = {"minecraft:stone_bricks", "minecraft:deepslate_bricks", "minecraft:obsidian"};

    /** The block a layout mark stands for. */
    public static String block(char mark, int tier) {
        return switch (mark) {
            case '#', 'K' -> FRAME[Math.max(0, Math.min(2, tier))];
            case '~' -> "minecraft:water";
            case 'g' -> "minecraft:oak_trapdoor";
            case 'i' -> "minecraft:ice";
            case 'f' -> "minecraft:campfire";
            case 't' -> "inlay_bench";
            case 'a' -> "minecraft:lodestone";
            case 's' -> "minecraft:iron_ore";
            case 'd' -> "minecraft:farmland";
            case 'c' -> "minecraft:wheat";
            default -> throw new IllegalArgumentException("no block for " + mark);
        };
    }

    /** A frame turned and set on its plate: its blocks (lowest first), its keystone, the face carved, the plate's width. */
    public record Set(List<BuildDemo.Block> blocks, int[] key, Side face, int plate, List<BuildDemo.Block> room) {
        /** The frame and the writ's room together: everything the scene's schematic holds. */
        public List<BuildDemo.Block> all() {
            List<BuildDemo.Block> out = new ArrayList<>(blocks);
            out.addAll(room);
            return out;
        }
    }

    /** The grade a scene's frame is built in: its example's, but a Ticker's Tempered, as its glyphs need. */
    public static int tier(ModuleKind kind) {
        int tier = ShapeModels.plan(kind).tier();
        return kind == ModuleKind.TICKER ? Math.max(1, tier) : tier;
    }

    /** The wall the works would give {@code kind}'s writ on these blocks, or null when they don't form it. */
    private static java.util.Set<com.jams.relicforge.core.rune.works.WritLattice.Spot> wall(ModuleKind kind, List<BuildDemo.Block> blocks, int[] key, Side face) {
        com.jams.relicforge.core.rune.works.Terrain t = terrain(blocks);
        Cell at = new Cell(key[0], key[1], key[2]);
        var shape = com.jams.relicforge.core.rune.works.Shapes.find(kind, t, at, face);
        return shape.ok() ? com.jams.relicforge.core.rune.works.WritLattice.wall(t, at, face, shape.blocks()) : null;
    }

    /**
     * rf803: {@code kind}'s frame as {@link #bare} sets it, and the room its writ needs: where the frame's own wall can't
     * hold the writ (a Mould's one block, an Etcher's), one or two more frame blocks set against the keystone the way the
     * quill starts out, as a player has to.
     */
    public static Set set(ModuleKind kind) {
        Set bare = bare(kind);
        if (com.jams.relicforge.core.guide.visual.QuillDemo.frameRoles(kind) == null) return bare;
        Cell key = new Cell(bare.key()[0], bare.key()[1], bare.key()[2]);
        List<BuildDemo.Block> room = new ArrayList<>();
        for (int more = 0; more <= 2; more++) {
            if (more > 0) {
                Cell c = com.jams.relicforge.core.rune.works.WritLattice.cell(key, bare.face(), new com.jams.relicforge.core.rune.works.WritLattice.Spot(0, -more));
                room.add(new BuildDemo.Block(FRAME[Math.max(0, Math.min(2, tier(kind)))], c.x(), c.y(), c.z(), 0));
            }
            Set with = new Set(bare.blocks(), bare.key(), bare.face(), bare.plate(), List.copyOf(room));
            var wall = wall(kind, with.all(), bare.key(), bare.face());
            if (wall != null && com.jams.relicforge.core.guide.visual.QuillDemo.framePlan(kind, wall) != null) return with;
        }
        return bare;
    }

    /** {@code kind}'s example frame, turned so its keystone's face is one the camera sees (north, west or up). */
    static Set bare(ModuleKind kind) {
        ShapeModels.Plan plan = ShapeModels.plan(kind);
        int turns = switch (plan.face()) {
            case SOUTH, EAST -> 2;
            default -> 0;
        };
        Side face = turns == 2 ? (plan.face() == Side.SOUTH ? Side.NORTH : Side.WEST) : plan.face();
        int maxX = 0, maxZ = 0;
        for (Cell c : plan.cells().keySet()) {
            maxX = Math.max(maxX, c.x());
            maxZ = Math.max(maxZ, c.z());
        }
        int wide = Math.max(maxX, maxZ) + 1, plate = Math.max(5, wide + 2);
        int ox = (plate - (maxX + 1)) / 2, oz = (plate - (maxZ + 1)) / 2;
        List<Map.Entry<Cell, Character>> cells = new ArrayList<>(plan.cells().entrySet());
        cells.sort(Comparator.<Map.Entry<Cell, Character>>comparingInt(e -> e.getKey().y()).thenComparingInt(e -> e.getKey().z()).thenComparingInt(e -> e.getKey().x()));
        List<BuildDemo.Block> blocks = new ArrayList<>();
        for (Map.Entry<Cell, Character> e : cells) {
            int[] p = place(e.getKey(), turns, maxX, maxZ, ox, oz);
            blocks.add(new BuildDemo.Block(block(e.getValue(), tier(kind)), p[0], p[1], p[2], 0));
        }
        return new Set(blocks, place(plan.key(), turns, maxX, maxZ, ox, oz), face, plate, List.of());
    }

    /** A layout cell on the plate: turned half round when {@code turns} is 2, layer 0 standing on the plate. */
    private static int[] place(Cell c, int turns, int maxX, int maxZ, int ox, int oz) {
        int x = turns == 2 ? maxX - c.x() : c.x(), z = turns == 2 ? maxZ - c.z() : c.z();
        return new int[] {ox + x, c.y() + 1, oz + z};
    }

    /** A scene's blocks as the works see them (as rune.WorksTerrain reads the real ones); the plate under them is solid. */
    public static com.jams.relicforge.core.rune.works.Terrain terrain(List<BuildDemo.Block> blocks) {
        Map<Cell, String> at = new java.util.HashMap<>();
        for (BuildDemo.Block b : blocks) at.put(new Cell(b.x(), b.y(), b.z()), b.id());
        return new com.jams.relicforge.core.rune.works.Terrain() {
            public Kind kind(Cell c) {
                String id = at.get(c);
                if (id == null) return c.y() == 0 ? Kind.SOLID : Kind.AIR;
                return switch (id) {
                    case "minecraft:stone_bricks", "minecraft:deepslate_bricks", "minecraft:obsidian" -> Kind.FRAME;
                    case "minecraft:water" -> Kind.WATER;
                    case "minecraft:oak_trapdoor" -> Kind.GRATE;
                    case "minecraft:wheat" -> Kind.AIR;
                    case "minecraft:campfire", "minecraft:farmland" -> Kind.OTHER;
                    default -> Kind.SOLID;
                };
            }

            public int tier(Cell c) {
                String id = at.get(c);
                return FRAME[0].equals(id) ? 0 : FRAME[1].equals(id) ? 1 : FRAME[2].equals(id) ? 2 : -1;
            }

            public boolean heat(Cell c) {
                return "minecraft:campfire".equals(at.get(c));
            }

            public int chill(Cell c) {
                return "minecraft:ice".equals(at.get(c)) ? 2 : "minecraft:water".equals(at.get(c)) ? 1 : 0;
            }

            public boolean table(Cell c) {
                return "inlay_bench".equals(at.get(c));
            }
        };
    }

    /**
     * rf803: {@code kind}'s first writ on its scene's frame, as the world draws it ({cells, path, colour}; {@code ran}: after
     * a cycle), or null for a machine that runs on its seal alone. The wall is the one the works would give it
     * ({@link com.jams.relicforge.core.rune.works.WritLattice#wall}).
     */
    public static String[] writ(ModuleKind kind, boolean ran) {
        Set set = set(kind);
        var wall = wall(kind, set.all(), set.key(), set.face());
        return wall == null ? null : com.jams.relicforge.core.guide.visual.QuillDemo.frame(kind, wall, tier(kind), ran);
    }

    private static final int CARVE = 30, GLYPH = 18;

    static BuildDemo scene(Machine m) {
        Set set = set(m.kind());
        int face = switch (set.face()) {
            case UP -> AwlDemo.UP;
            case WEST -> AwlDemo.WEST;
            default -> AwlDemo.NORTH;
        };
        List<BuildDemo.Step> steps = new ArrayList<>();
        // The frame goes up a layer at a time.
        int top = 0;
        for (BuildDemo.Block b : set.blocks()) top = Math.max(top, b.y());
        for (int y = 1; y <= top; y++) {
            List<int[]> layer = new ArrayList<>();
            for (BuildDemo.Block b : set.blocks()) if (b.y() == y) layer.add(new int[] {b.x(), b.y(), b.z()});
            if (!layer.isEmpty()) steps.add(new BuildDemo.Show(layer));
        }
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(AwlDemo.say("frame." + m.id() + ".shape", set.key(), true));
        steps.add(new BuildDemo.Hand(set.key(), face, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(set.key(), face, AwlDemo.middle(m.shape()).encode(), CARVE));
        if (m.kind() == ModuleKind.MOULD) steps.add(new BuildDemo.Hang(set.key(), AwlDemo.WEST, "minecraft:iron_ingot"));
        if (m.kind() == ModuleKind.STILL) {
            // The coil: a Conduit carved up the column over the keystone, on the keystone's side.
            for (BuildDemo.Block b : set.blocks())
                if (b.y() > set.key()[1]) steps.add(new BuildDemo.Groove(new int[] {b.x(), b.y(), b.z()}, face, new double[][] {{0.5, 1, 0.5, 0}}, 8, "conduit"));
        }
        // rf803: its writ, cut round the seal and run once (a Still and a Concord run on the seal alone).
        List<String> roles = com.jams.relicforge.core.guide.visual.QuillDemo.frameRoles(m.kind());
        var wall = roles == null ? null : wall(m.kind(), set.all(), set.key(), set.face());
        List<String[]> plan = wall == null ? null : com.jams.relicforge.core.guide.visual.QuillDemo.framePlan(m.kind(), wall);
        if (plan != null) {
            if (!set.room().isEmpty()) {
                List<int[]> room = new ArrayList<>();
                for (BuildDemo.Block b : set.room()) room.add(new int[] {b.x(), b.y(), b.z()});
                steps.add(new BuildDemo.Show(room));
                steps.add(AwlDemo.say("frame_room", room.get(0), true));
            }
            steps.add(new BuildDemo.Writ(set.key(), face, "frame_" + m.id(), false, GLYPH * (plan.size() - 1)));
            steps.add(new BuildDemo.Wait(BuildDemo.GAP / 2));
            steps.add(AwlDemo.say(m.kind() == ModuleKind.TENDER ? "frame_writ_tender" : m.kind() == ModuleKind.TICKER ? "frame_writ_ticker" : "frame_writ", set.key(), true));
            boolean turns = plan.stream().anyMatch(g -> g[0].equals("left") || g[0].equals("right"));
            if (turns) steps.add(AwlDemo.say("frame_turns", set.key(), false));
            steps.add(new BuildDemo.Writ(set.key(), face, "frame_" + m.id(), true, 1));
            steps.add(new BuildDemo.Wait(30));
        }
        steps.add(new BuildDemo.Success(set.key()));
        List<BuildDemo.Block> all = new ArrayList<>(set.all());
        if (m.kind() == ModuleKind.GOVERNOR) {
            // A Create shaft set against the keystone (it becomes the Governor Shaft) turns.
            int[] shaft = {set.key()[0], set.key()[1], set.key()[2] - 1};
            all.add(new BuildDemo.Block("create:shaft", shaft[0], shaft[1], shaft[2], 0));
            steps.add(new BuildDemo.Show(List.<int[]>of(shaft)));
            steps.add(new BuildDemo.Wait(10));
            steps.add(new BuildDemo.Spin(List.<int[]>of(shaft), 16));
        }
        steps.add(AwlDemo.say("frame." + m.id() + ".does", set.key(), true));
        if (m.kind() == ModuleKind.GOVERNOR) steps.add(AwlDemo.say("frame.governor.slows", set.key(), true));
        return new BuildDemo("frame_" + m.id(), "artifact_awl", m.topic(), new BuildDemo.Say("guide.relicforge.demo.machine.frame." + m.id() + ".title"), set.plate(),
                all, steps);
    }

    /**
     * Create integration: the Mana Brazier. A frame block with a Conduit carved on top, the Brazier set beside it, and a
     * Create Basin set on the Brazier.
     */
    public static BuildDemo brazier() {
        int[] frame = {1, 1, 2}, fire = {2, 1, 2}, basin = {2, 2, 2};
        List<BuildDemo.Block> blocks = List.of(new BuildDemo.Block(FRAME[0], frame[0], frame[1], frame[2], 0),
                new BuildDemo.Block("relicforge:mana_brazier", fire[0], fire[1], fire[2], 0),
                new BuildDemo.Block("create:basin", basin[0], basin[1], basin[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(List.<int[]>of(frame)));
        steps.add(new BuildDemo.Hand(frame, AwlDemo.UP, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(frame, AwlDemo.UP, AwlDemo.middle("wwww").encode(), CARVE));
        steps.add(new BuildDemo.Groove(frame, AwlDemo.UP, new double[][] {{0.5, 0.5, 1, 0.5}}, 12, "conduit"));
        steps.add(new BuildDemo.Show(List.<int[]>of(fire)));
        steps.add(AwlDemo.say("brazier.feed", fire, true));
        steps.add(new BuildDemo.Show(List.<int[]>of(basin)));
        steps.add(AwlDemo.say("brazier.heat", fire, true));
        steps.add(new BuildDemo.Hand(fire, AwlDemo.NORTH, "minecraft:air", 30));
        steps.add(AwlDemo.say("brazier.seethe", fire, true));
        return new BuildDemo("mana_brazier", "mana_brazier", AwlDemo.GEARS, new BuildDemo.Say("guide.relicforge.demo.machine.brazier.title"), 5, blocks, steps);
    }
}
