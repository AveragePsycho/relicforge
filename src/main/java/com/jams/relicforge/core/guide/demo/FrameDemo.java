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
            new Machine(ModuleKind.TICKER, "wqeqw", AwlDemo.FRAMES_CRAFT));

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
    public record Set(List<BuildDemo.Block> blocks, int[] key, Side face, int plate) {}

    /** {@code kind}'s example frame, turned so its keystone's face is one the camera sees (north, west or up). */
    public static Set set(ModuleKind kind) {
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
            blocks.add(new BuildDemo.Block(block(e.getValue(), plan.tier()), p[0], p[1], p[2], 0));
        }
        return new Set(blocks, place(plan.key(), turns, maxX, maxZ, ox, oz), face, plate);
    }

    /** A layout cell on the plate: turned half round when {@code turns} is 2, layer 0 standing on the plate. */
    private static int[] place(Cell c, int turns, int maxX, int maxZ, int ox, int oz) {
        int x = turns == 2 ? maxX - c.x() : c.x(), z = turns == 2 ? maxZ - c.z() : c.z();
        return new int[] {ox + x, c.y() + 1, oz + z};
    }

    private static final int CARVE = 30;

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
        steps.add(new BuildDemo.Success(set.key()));
        steps.add(AwlDemo.say("frame." + m.id() + ".does", set.key(), true));
        return new BuildDemo("frame_" + m.id(), "artifact_awl", m.topic(), new BuildDemo.Say("guide.relicforge.demo.machine.frame." + m.id() + ".title"), set.plate(),
                set.blocks(), steps);
    }
}
