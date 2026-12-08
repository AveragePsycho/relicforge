package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * rf790 (Jams 2026-11-09: Runic Awling in Ponder): Runic Awling's Ponder scenes, as data like {@link BuildDemo}'s. Runes
 * aren't blocks, so the scene's stone is a schematic and its runes are steps ({@link BuildDemo.Carve}, {@link BuildDemo.Pour})
 * that {@code compat.PonderScenes} draws over it with the game's own groove drawing. The runes are the shipped ones
 * (their shapes as {@code data/relicforge/relicforge/rune/<id>.json} has them; {@code BuildDemoTest} checks), placed on the
 * slate as the guide's slate page places them.
 */
public final class AwlDemo {
    private AwlDemo() {}

    /** Rune, the lang key of its clause line, and shape: the array the guide's slate page carves (When ward, Who enemies, What emit). */
    public static final String[][] ARRAY = {
            {"ward", "guide.relicforge.demo.awl.when", "qaq"},
            {"enemies", "guide.relicforge.demo.awl.who", "dad"},
            {"emit", "guide.relicforge.demo.awl.what", "qwq"}};
    private static final Hex[] STARTS = {new Hex(-3, -2), new Hex(-1, 1), new Hex(2, -3)};
    /** The carved block, and the face (north: Ponder's camera sees north and west faces). */
    static final int[] CARVED = {2, 2, 2};
    static final int NORTH = 2;
    private static final int PLATE = 5, CARVE = 30;

    public static List<BuildDemo> all() {
        List<BuildDemo> out = new ArrayList<>(List.of(carve(), array(), machine(), wrong(), sorter(), counter(), memory(), signal(), coil(), channels(), gather(), filter(), split(), conduits(), cistern()));
        out.addAll(FrameDemo.all());
        out.add(FrameDemo.brazier()); // Create integration
        return out;
    }

    /**
     * rf798 (Jams 2026-11-10: split the Ponder categories so topics are easier to find): the topics the Awl's scenes are
     * filed under, each a Ponder tag with its own rune icon (tools/ponder_tag_icons.py), in the order the index lists them.
     */
    public static final String ARRAYS = "rune_arrays", MACHINES = "rune_machines", ITEMS = "rune_items", MANA = "rune_mana";
    /** rf800: the machine frames (FrameDemo), in two topics: those that work ore and metal, and the rest. */
    public static final String FRAMES_ORE = "rune_frames_ore", FRAMES_CRAFT = "rune_frames_craft";
    public static final List<String> TOPICS = List.of(ARRAYS, MACHINES, ITEMS, MANA, FRAMES_ORE, FRAMES_CRAFT);
    /**
     * Create integration: the Mana Governor and Mana Brazier, filed under their own topic, which Ponder lists only when Create
     * is installed (its scenes hold Create's blocks). Not one of {@link #TOPICS}.
     */
    public static final String GEARS = "gears_and_mana";

    /**
     * Items besides the Awl a scene is filed on, so its topic lists them and pondering them opens it: grit (what a first
     * machine makes, and what Channels carry) and Relic Shards (what a Mana Kiln burns).
     */
    public static List<String> alsoOn(String scene) {
        return switch (scene) {
            case "awl_machine", "awl_channels" -> List.of("grit");
            case "awl_conduits", "awl_cistern" -> List.of("relic_shard");
            default -> List.of();
        };
    }

    // --- rf791: a first machine ---------------------------------------------------------------------------

    /** The machine's keystone rune and its two ports (their shapes as the rune data has them; BuildDemoTest checks). */
    public static final String[][] MACHINE = {{"crush", "dwdwd"}, {"intake", "wwaa"}, {"outflow", "wwdd"}};
    /** The wheel's keystone, the middle of a 3 by 3 wall; the Intake and Outflow on the wall's west end, a chest before each. */
    static final int[] KEY = {2, 2, 2}, IN = {1, 1, 2}, OUT = {1, 2, 2}, IN_CHEST = {0, 1, 2}, OUT_CHEST = {0, 2, 2};
    static final int WEST = 4;
    /** Ticks a glyph takes to cut, and the first writ's glyphs past its seal. */
    private static final int GLYPH = 18, GLYPHS = 6;

    /** A first machine: a Crude Crushing Wheel built, carved, written, fed and run, ore in and grit out. */
    public static BuildDemo machine() {
        List<BuildDemo.Block> wall = square();
        List<BuildDemo.Block> blocks = new ArrayList<>(wall);
        blocks.addAll(chests());
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(wall)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("frame", KEY, true));
        steps.add(new BuildDemo.Hand(KEY, NORTH, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(KEY, NORTH, rune(0).encode(), CARVE));
        steps.add(new BuildDemo.Success(KEY));
        steps.add(say("keystone", KEY, true));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first", false, GLYPH * (GLYPHS - 1)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP / 2));
        steps.add(say("writ", KEY, true));
        steps.add(say("glyphs", KEY, false));
        // The ports carved on the wall's west end, then a chest set before each (the chest hides its port).
        steps.add(new BuildDemo.Carve(IN, WEST, rune(1).encode(), CARVE));
        steps.add(new BuildDemo.Carve(OUT, WEST, rune(2).encode(), CARVE));
        steps.add(say("ports", IN, true));
        steps.add(new BuildDemo.Show(at(chests())));
        steps.add(say("chests", IN_CHEST, false));
        steps.add(new BuildDemo.Hand(KEY, NORTH, "artifact_awl", 30));
        steps.add(say("mana", KEY, true));
        steps.add(new BuildDemo.Hand(IN_CHEST, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first", true, 1));
        steps.add(new BuildDemo.Wait(20));
        steps.add(new BuildDemo.Success(OUT_CHEST));
        steps.add(say("run", KEY, true));
        return new BuildDemo("awl_machine", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.title"), PLATE, blocks, steps);
    }

    /** When a writ goes wrong: a glyph above the frame's tier cracks, a scratch stays dark; scraped and cut again, it runs. */
    public static BuildDemo wrong() {
        List<BuildDemo.Block> blocks = new ArrayList<>(square());
        blocks.addAll(chests());
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        steps.add(new BuildDemo.Carve(IN, WEST, rune(1).encode(), 1));
        steps.add(new BuildDemo.Carve(OUT, WEST, rune(2).encode(), 1));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first_wrong", false, 1));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("wrong_cut", KEY, true));
        steps.add(new BuildDemo.Hand(IN_CHEST, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first_wrong", true, 1));
        steps.add(new BuildDemo.Wait(20));
        steps.add(say("cracked", KEY, true));
        steps.add(say("scratch", KEY, false));
        steps.add(new BuildDemo.Hand(KEY, NORTH, "artifact_awl", 30));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first", false, GLYPH));
        steps.add(say("scrape", KEY, true));
        steps.add(new BuildDemo.Writ(KEY, NORTH, "first", true, 1));
        steps.add(new BuildDemo.Wait(20));
        steps.add(new BuildDemo.Success(OUT_CHEST));
        steps.add(say("fixed", KEY, true));
        return new BuildDemo("awl_writ_wrong", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.wrong_title"), PLATE, blocks, steps);
    }

    /**
     * A {@link BuildDemo.Writ}'s writ as the world draws it, run by the real quill: {cells, path, colour}. "first" and
     * "first_wrong" (QuillDemo.machine); "sorter" (QuillDemo's Tempered sorter), run with ore waiting, or with
     * "sorter_stone" cobblestone. Not {@code ran}: as just cut, nothing lit and no path.
     */
    public static String[] writ(String name, boolean ran) {
        if (name.startsWith("frame_")) {
            // rf803: a machine frame's own first writ (FrameDemo.writ); nothing where it has none.
            String[] w = FrameDemo.writ(com.jams.relicforge.core.rune.works.ModuleKind.byId(name.substring(6)), ran);
            return w == null ? new String[] {"", "", "0"} : w;
        }
        if (name.startsWith("first")) return com.jams.relicforge.core.guide.visual.QuillDemo.machine(name.endsWith("_wrong"), ran);
        // rf798: "counter" with FEW stacks waiting, "counter_many" with MANY. rf801: "coil"; "memory_1" to "memory_3", its
        // first three runs; "signal" with the lever off, "signal_on" with it on.
        String[] w = name.equals("coil") ? com.jams.relicforge.core.guide.visual.QuillDemo.scene("wheel_coil", 0)
                : name.startsWith("memory") ? com.jams.relicforge.core.guide.visual.QuillDemo.scene("memory", name.charAt(name.length() - 1) - '0')
                : name.startsWith("signal") ? com.jams.relicforge.core.guide.visual.QuillDemo.scene("signal", name.equals("signal_on") ? 15 : 0)
                : name.startsWith("counter") ? com.jams.relicforge.core.guide.visual.QuillDemo.scene("counter", name.equals("counter_many") ? MANY : FEW)
                : com.jams.relicforge.core.guide.visual.QuillDemo.scene("sorter", name.equals("sorter_stone") ? 1 : 0);
        // The mill's grit is drawn as iron on the page; in the world the bead carries the grit itself.
        String path = w[1].replace(":minecraft:iron_ingot", ":relicforge:grit");
        if (ran) return new String[] {w[0], path, w[2]};
        List<String> cells = new ArrayList<>();
        for (String c : w[0].split("\\|")) {
            String[] q = c.split(":", 5);
            if (q.length == 5 && q[2].equals(String.valueOf(com.jams.relicforge.core.rune.works.Writs.LIT)))
                q[2] = String.valueOf(com.jams.relicforge.core.rune.works.Writs.DIM);
            cells.add(String.join(":", q));
        }
        return new String[] {String.join("|", cells), "", w[2]};
    }

    // --- rf792: a sorting writ ------------------------------------------------------------------------------

    /** The sorter's keystone, the hub of a 7-wide Tempered wheel; its ports along the wheel's foot, a chest before each. */
    public static final int[] SORT_KEY = {4, 4, 5};
    static final int[] SORT_IN = {3, 1, 5}, SORT_ONE = {4, 1, 5}, SORT_TWO = {5, 1, 5};
    private static final int PLATE_BIG = 9;

    /** A sorting writ: a Tempered wheel whose writ reads the stack in hand, ore to Outflow I, anything else to Outflow II. */
    public static BuildDemo sorter() {
        List<BuildDemo.Block> wheel = disc(SORT_KEY, 3, "minecraft:deepslate_bricks");
        List<BuildDemo.Block> chests = new ArrayList<>();
        for (int[] p : new int[][] {SORT_IN, SORT_ONE, SORT_TWO}) chests.add(new BuildDemo.Block("minecraft:chest", p[0], p[1], p[2] - 1, 0));
        List<BuildDemo.Block> blocks = new ArrayList<>(wheel);
        blocks.addAll(chests);
        int[] inChest = {SORT_IN[0], 1, SORT_IN[2] - 1}, oneChest = {SORT_ONE[0], 1, SORT_ONE[2] - 1}, twoChest = {SORT_TWO[0], 1, SORT_TWO[2] - 1};
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(wheel)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("sorter_frame", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "sorter", false, 8 * 11));
        steps.add(say("sorter_writ", SORT_KEY, true));
        steps.add(new BuildDemo.Carve(SORT_IN, NORTH, rune(1).encode(), 12));
        steps.add(new BuildDemo.Carve(SORT_ONE, NORTH, rune(2).encode(), 12));
        steps.add(new BuildDemo.Groove(SORT_ONE, NORTH, numeral(1), 1, "num_1"));
        steps.add(new BuildDemo.Carve(SORT_TWO, NORTH, rune(2).encode(), 12));
        steps.add(new BuildDemo.Groove(SORT_TWO, NORTH, numeral(2), 1, "num_2"));
        steps.add(say("sorter_ports", SORT_ONE, true));
        steps.add(new BuildDemo.Show(at(chests)));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "sorter", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(new BuildDemo.Success(oneChest));
        steps.add(say("sorter_ore", SORT_KEY, true));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:cobblestone", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "sorter_stone", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(new BuildDemo.Success(twoChest));
        steps.add(say("sorter_stone", SORT_KEY, true));
        return new BuildDemo("awl_sorter", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.sorter_title"), PLATE_BIG, blocks, steps);
    }

    // --- rf798: a writ that counts -------------------------------------------------------------------------

    /** Stacks waiting in {@link #counter}'s two runs: too few to start (Over III), then enough. */
    public static final int FEW = 2, MANY = 5;

    /** A counting writ: the sorter's Tempered wheel, its writ counting the stacks that wait and working only on more than 3. */
    public static BuildDemo counter() {
        List<BuildDemo.Block> wheel = disc(SORT_KEY, 3, "minecraft:deepslate_bricks");
        int[] inChest = {SORT_IN[0], 1, SORT_IN[2] - 1}, outChest = {SORT_TWO[0], 1, SORT_TWO[2] - 1};
        List<BuildDemo.Block> chests = List.of(new BuildDemo.Block("minecraft:chest", inChest[0], inChest[1], inChest[2], 0),
                new BuildDemo.Block("minecraft:chest", outChest[0], outChest[1], outChest[2], 0));
        List<BuildDemo.Block> blocks = new ArrayList<>(wheel);
        blocks.addAll(chests);
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(wheel)));
        steps.add(new BuildDemo.Carve(SORT_IN, NORTH, rune(1).encode(), 1));
        steps.add(new BuildDemo.Carve(SORT_TWO, NORTH, rune(2).encode(), 1));
        steps.add(new BuildDemo.Show(at(chests)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("counter_rule", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "counter", false, 8 * 9));
        steps.add(say("counter_writ", SORT_KEY, true));
        steps.add(say("counter_ring", SORT_KEY, false));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "counter", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(say("counter_few", SORT_KEY, true));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "counter_many", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(new BuildDemo.Success(outChest));
        steps.add(say("counter_many", SORT_KEY, true));
        return new BuildDemo("awl_counter", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.counter_title"), PLATE_BIG, blocks, steps);
    }

    // --- rf801: memory, signals and condensing ---------------------------------------------------------------

    /** The block over the wheel's top, where the memory scene's lamp and the signal scene's lever stand. */
    public static final int[] OVER_WHEEL = {SORT_KEY[0], SORT_KEY[1] + 4, SORT_KEY[2]};

    /** The sorter's wheel with an Intake and an Outflow and a chest before each: {the wheel, the chests}, the ports cut. */
    private static List<List<BuildDemo.Block>> fedWheel(List<BuildDemo.Step> steps) {
        List<BuildDemo.Block> wheel = disc(SORT_KEY, 3, "minecraft:deepslate_bricks");
        List<BuildDemo.Block> chests = List.of(new BuildDemo.Block("minecraft:chest", SORT_IN[0], 1, SORT_IN[2] - 1, 0),
                new BuildDemo.Block("minecraft:chest", SORT_TWO[0], 1, SORT_TWO[2] - 1, 0));
        steps.add(new BuildDemo.Show(at(wheel)));
        steps.add(new BuildDemo.Carve(SORT_IN, NORTH, rune(1).encode(), 1));
        steps.add(new BuildDemo.Carve(SORT_TWO, NORTH, rune(2).encode(), 1));
        steps.add(new BuildDemo.Show(at(chests)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        return List.of(wheel, chests);
    }

    /** A writ with a memory: a Vessel keeps count of its runs, and on the third the quill reaches Ring and a lamp lights. */
    public static BuildDemo memory() {
        List<BuildDemo.Block> wheel = disc(SORT_KEY, 3, "minecraft:deepslate_bricks");
        List<BuildDemo.Block> lamp = List.of(new BuildDemo.Block("minecraft:redstone_lamp", OVER_WHEEL[0], OVER_WHEEL[1], OVER_WHEEL[2], 0));
        List<BuildDemo.Block> blocks = new ArrayList<>(wheel);
        blocks.addAll(lamp);
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(wheel)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("memory_rule", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "memory_1", false, 8 * 13));
        steps.add(say("memory_writ", SORT_KEY, true));
        steps.add(new BuildDemo.Show(at(lamp)));
        steps.add(say("memory_lamp", OVER_WHEEL, false));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "memory_1", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(say("memory_first", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "memory_2", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(say("memory_second", SORT_KEY, false));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "memory_3", true, 1));
        steps.add(new BuildDemo.Wait(20));
        steps.add(new BuildDemo.Power(at(lamp)));
        steps.add(new BuildDemo.Success(OVER_WHEEL));
        steps.add(say("memory_third", OVER_WHEEL, true));
        return new BuildDemo("awl_memory", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.memory_title"), PLATE_BIG, blocks, steps);
    }

    /** A writ that reads redstone: a lever on the wheel's top block, the Signal mark cut under it, and the wheel works only while it's on. */
    public static BuildDemo signal() {
        List<BuildDemo.Step> steps = new ArrayList<>();
        List<List<BuildDemo.Block>> fed = fedWheel(steps);
        List<BuildDemo.Block> lever = List.of(new BuildDemo.Block("minecraft:lever", OVER_WHEEL[0], OVER_WHEEL[1], OVER_WHEEL[2], 0));
        List<BuildDemo.Block> blocks = new ArrayList<>(fed.get(0));
        blocks.addAll(fed.get(1));
        blocks.addAll(lever);
        int[] inChest = {SORT_IN[0], 1, SORT_IN[2] - 1}, outChest = {SORT_TWO[0], 1, SORT_TWO[2] - 1};
        steps.add(say("signal_rule", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "signal", false, 8 * 9));
        steps.add(new BuildDemo.Show(at(lever)));
        steps.add(say("signal_writ", OVER_WHEEL, true));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "signal", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(say("signal_off", SORT_KEY, true));
        steps.add(new BuildDemo.Power(at(lever)));
        steps.add(new BuildDemo.Wait(10));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "signal_on", true, 1));
        steps.add(new BuildDemo.Wait(30));
        steps.add(new BuildDemo.Success(outChest));
        steps.add(say("signal_on", SORT_KEY, true));
        steps.add(say("signal_bell", SORT_KEY, false));
        return new BuildDemo("awl_signal", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.signal_title"), PLATE_BIG, blocks, steps);
    }

    /** A condensing writ: Draw, a coil that cools the flask for two Presses, and Deed III paid from the Rich flask. */
    public static BuildDemo coil() {
        List<BuildDemo.Step> steps = new ArrayList<>();
        List<List<BuildDemo.Block>> fed = fedWheel(steps);
        List<BuildDemo.Block> blocks = new ArrayList<>(fed.get(0));
        blocks.addAll(fed.get(1));
        int[] inChest = {SORT_IN[0], 1, SORT_IN[2] - 1}, outChest = {SORT_TWO[0], 1, SORT_TWO[2] - 1};
        steps.add(say("coil_rule", SORT_KEY, true));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "coil", false, 8 * 11));
        steps.add(say("coil_press", SORT_KEY, true));
        steps.add(say("coil_turns", SORT_KEY, false));
        steps.add(new BuildDemo.Hand(inChest, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(SORT_KEY, NORTH, "coil", true, 1));
        steps.add(new BuildDemo.Wait(40));
        steps.add(say("coil_thread", SORT_KEY, true));
        steps.add(new BuildDemo.Success(outChest));
        steps.add(say("coil_rich", SORT_KEY, true));
        return new BuildDemo("awl_coil", "artifact_awl", MACHINES, new BuildDemo.Say("guide.relicforge.demo.machine.coil_title"), PLATE_BIG, blocks, steps);
    }

    /** A Crushing Wheel's disc of radius {@code r} standing round {@code hub}, facing north (Shapes.inDisc). */
    private static List<BuildDemo.Block> disc(int[] hub, int r, String id) {
        List<BuildDemo.Block> out = new ArrayList<>();
        for (int v = r; v >= -r; v--)
            for (int u = -r; u <= r; u++)
                if (com.jams.relicforge.core.rune.works.Shapes.inDisc(u, v, r)) out.add(new BuildDemo.Block(id, hub[0] + u, hub[1] + v, hub[2], 0));
        return out;
    }

    /** A port's numeral as the world cuts it (ClientInscriptions.numeral): a square cartouche in the face's lower corner round 1 to 4 strokes. */
    static double[][] numeral(int n) {
        double u0 = 0.72, v0 = 0.72, u1 = 0.92, v1 = 0.92;
        List<double[]> out = new ArrayList<>(List.of(new double[] {u0, v0, u1, v0}, new double[] {u1, v0, u1, v1}, new double[] {u1, v1, u0, v1},
                new double[] {u0, v1, u0, v0}));
        double step = (u1 - u0) / (n + 1);
        for (int i = 1; i <= n; i++) out.add(new double[] {u0 + i * step, v0 + 0.04, u0 + i * step, v1 - 0.04});
        return out.toArray(new double[0][]);
    }

    // --- rf792: machines joined ---------------------------------------------------------------------------

    /** Groove runes (shapes as the rune data has them; BuildDemoTest checks): Channel, Conduit, and the Kiln's keystone. */
    public static final String[][] GROOVES = {{"channel", "www"}, {"conduit", "wwww"}, {"kiln", "qwqwq"}};
    static final int UP = 1, SOUTH = 3, EAST = 5;
    private static final int PLATE_WIDE = 7, PER_FACE = 8;

    /**
     * The channel run in {@link #channels}: the crusher's Outflow, three floor faces, the barrel's Intake; each {x, y, z,
     * face}. Public so BuildDemoTest can check each face joins the next as the game joins grooves.
     */
    public static final int[][] CHANNEL_RUN = {{3, 1, 3, NORTH}, {3, 0, 2, UP}, {4, 0, 2, UP}, {5, 0, 2, UP}, {6, 1, 2, WEST}};
    /** The conduit run in {@link #conduits}: the Kiln's north wall, the plinth under it, the floor, the crusher's corner block. */
    public static final int[][] CONDUIT_RUN = {{5, 2, 3, NORTH}, {5, 1, 3, NORTH}, {5, 0, 2, UP}, {4, 0, 2, UP}, {3, 0, 2, UP}, {2, 0, 2, UP}, {2, 1, 3, NORTH}};

    /** Linking machines: the crusher's Outflow runs along Channels to an Intake on a barrel across the floor. */
    public static BuildDemo channels() {
        List<BuildDemo.Block> blocks = new ArrayList<>(wallAt(1, 3));
        int[] key = {2, 2, 3}, in = {1, 1, 3}, inBarrel = {0, 1, 3}, out = {3, 1, 3}, barrel = {6, 1, 2};
        blocks.add(new BuildDemo.Block("minecraft:barrel", inBarrel[0], inBarrel[1], inBarrel[2], 0));
        blocks.add(new BuildDemo.Block("minecraft:barrel", barrel[0], barrel[1], barrel[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        steps.add(new BuildDemo.Writ(key, NORTH, "first", false, 1));
        steps.add(new BuildDemo.Carve(in, WEST, rune(1).encode(), 1));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("channels_start", key, true));
        steps.add(new BuildDemo.Carve(out, NORTH, rune(2).encode(), CARVE));
        steps.add(new BuildDemo.Carve(barrel, WEST, rune(1).encode(), CARVE));
        steps.add(say("channels_ports", barrel, false));
        run(steps, CHANNEL_RUN, "channel");
        steps.add(say("channels_run", new int[] {4, 0, 2}, true));
        steps.add(new BuildDemo.Hand(inBarrel, NORTH, "minecraft:raw_iron", 30));
        steps.add(new BuildDemo.Writ(key, NORTH, "first", true, 1));
        double[][] slide = {{3.5, 1.25, 2.85}, {3.5, 1.08, 2.45}, {5.5, 1.08, 2.45}, {5.9, 1.25, 2.45}, {6.5, 1.4, 2.5}};
        steps.add(new BuildDemo.Slide("grit", "grit", slide, 50));
        steps.add(new BuildDemo.Success(barrel));
        steps.add(say("channels_done", barrel, true));
        return new BuildDemo("awl_channels", "artifact_awl", ITEMS, new BuildDemo.Say("guide.relicforge.demo.machine.channels_title"), PLATE_WIDE, blocks, steps);
    }

    /** Feeding Mana: a Kiln burns shards, Conduits carry its Mana along the floor to the crusher. */
    public static BuildDemo conduits() {
        List<BuildDemo.Block> wheel = wallAt(0, 3), kiln = kiln();
        List<BuildDemo.Block> blocks = new ArrayList<>(wheel);
        blocks.addAll(kiln);
        int[] key = {1, 2, 3}, kilnKey = {4, 2, 4}, feed = {4, 4, 4}, barrel = {4, 5, 4};
        blocks.add(new BuildDemo.Block("minecraft:barrel", barrel[0], barrel[1], barrel[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(wheel)));
        steps.add(new BuildDemo.Writ(key, NORTH, "first", false, 1));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("conduit_need", key, true));
        steps.add(new BuildDemo.Show(at(kiln)));
        steps.add(new BuildDemo.Hand(kilnKey, WEST, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(kilnKey, WEST, groove(2).encode(), CARVE));
        steps.add(new BuildDemo.Success(kilnKey));
        steps.add(say("kiln", kilnKey, true));
        steps.add(new BuildDemo.Carve(feed, UP, rune(1).encode(), CARVE));
        steps.add(new BuildDemo.Show(List.of(barrel)));
        steps.add(new BuildDemo.Hand(barrel, NORTH, "relic_shard", 30));
        steps.add(say("fuel", barrel, false));
        run(steps, CONDUIT_RUN, "conduit");
        steps.add(say("conduits", new int[] {3, 0, 2}, true));
        // Mana runs down the run from the Kiln, face by face.
        for (int[] f : CONDUIT_RUN) steps.add(new BuildDemo.Pour(new int[] {f[0], f[1], f[2]}, f[3], 1f, com.jams.relicforge.core.guide.Draw.MANA, 5));
        steps.add(new BuildDemo.Success(key));
        steps.add(say("conduit_run", key, true));
        return new BuildDemo("awl_conduits", "artifact_awl", MANA, new BuildDemo.Say("guide.relicforge.demo.machine.conduits_title"), PLATE_WIDE, blocks, steps);
    }

    // --- rf794: Gather, Filter and Overflow ---------------------------------------------------------------

    /** Port runes (shapes as the rune data has them; BuildDemoTest checks): Gather, Filter (a Who), Overflow (a How). */
    public static final String[][] PORT_RUNES = {{"gather", "wwee"}, {"filter", "dwqwd"}, {"overflow", "qwqe"}};
    /** The Gather barrel, and where the drops lie round it (within 4 blocks of its top). */
    static final int[] GATHER_BARREL = {2, 1, 2};
    private static final double[][] DROPS = {{0.6, 1.05, 0.7}, {4.3, 1.05, 1.2}, {1.2, 1.05, 4.2}, {3.8, 1.05, 4.0}};
    private static final String[] DROPPED = {"minecraft:rotten_flesh", "minecraft:bone", "minecraft:arrow", "minecraft:string"};

    /** Picking up drops: a barrel with Gather carved on top takes in what lies round it. */
    public static BuildDemo gather() {
        List<BuildDemo.Block> blocks = List.of(new BuildDemo.Block("minecraft:barrel", GATHER_BARREL[0], GATHER_BARREL[1], GATHER_BARREL[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        for (int i = 0; i < DROPS.length; i++) steps.add(new BuildDemo.Slide("drop" + i, DROPPED[i], new double[][] {DROPS[i], DROPS[i]}, 1));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(new BuildDemo.Hand(GATHER_BARREL, UP, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(GATHER_BARREL, UP, middle(PORT_RUNES[0][1]).encode(), CARVE));
        steps.add(say("gather_rule", GATHER_BARREL, true));
        // Each drop drifts to the barrel's top and in.
        double[] over = {GATHER_BARREL[0] + 0.5, GATHER_BARREL[1] + 1.4, GATHER_BARREL[2] + 0.5}, in = {GATHER_BARREL[0] + 0.5, GATHER_BARREL[1] + 0.5, GATHER_BARREL[2] + 0.5};
        for (int i = 0; i < DROPS.length; i++) steps.add(new BuildDemo.Slide("drop" + i, DROPPED[i], new double[][] {DROPS[i], over, in}, 16));
        steps.add(new BuildDemo.Success(GATHER_BARREL));
        steps.add(say("gather_shows", GATHER_BARREL, true));
        steps.add(say("gather_channels", GATHER_BARREL, false));
        return new BuildDemo("awl_gather", "artifact_awl", ITEMS, new BuildDemo.Say("guide.relicforge.demo.machine.gather_title"), PLATE, blocks, steps);
    }

    /** The barrels in {@link #filter}: the source, the Filter barrel, the Overflow barrel, in a row along the plate's middle. */
    public static final int[] SOURCE = {1, 1, 3}, FILTERED = {3, 1, 3}, OVERFLOWED = {5, 1, 3};
    /** The channel network in {@link #filter}: the source's Outflow, the floor in front of the row, the two Intakes. */
    public static final int[][] FILTER_NET = {{1, 1, 3, NORTH}, {1, 0, 2, UP}, {2, 0, 2, UP}, {3, 0, 2, UP}, {4, 0, 2, UP}, {5, 0, 2, UP},
            {3, 1, 3, NORTH}, {5, 1, 3, NORTH}};
    /** Which faces of {@link #FILTER_NET} join (index pairs), the source first. */
    public static final int[][] FILTER_JOINS = {{0, 1}, {1, 2}, {2, 3}, {3, 4}, {4, 5}, {3, 6}, {5, 7}};

    /** Sorting with Filters: an Outflow's Channels pass a Filter Intake (raw iron framed on its barrel) and end at an Overflow Intake. */
    public static BuildDemo filter() {
        List<BuildDemo.Block> blocks = new ArrayList<>();
        for (int[] b : new int[][] {SOURCE, FILTERED, OVERFLOWED}) blocks.add(new BuildDemo.Block("minecraft:barrel", b[0], b[1], b[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        steps.add(new BuildDemo.Carve(SOURCE, NORTH, rune(2).encode(), 1));
        steps.add(new BuildDemo.Carve(FILTERED, NORTH, rune(1).encode(), 1));
        steps.add(new BuildDemo.Carve(OVERFLOWED, NORTH, rune(1).encode(), 1));
        net(steps, FILTER_NET, FILTER_JOINS, 1);
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("filter_rule", new int[] {3, 0, 2}, true));
        steps.add(new BuildDemo.Carve(FILTERED, NORTH, beside(PORT_RUNES[1][1], rune(1)).encode(), CARVE));
        steps.add(new BuildDemo.Hang(FILTERED, WEST, "minecraft:raw_iron"));
        steps.add(say("filter_frame", FILTERED, true));
        steps.add(new BuildDemo.Carve(OVERFLOWED, NORTH, beside(PORT_RUNES[2][1], rune(1)).encode(), CARVE));
        steps.add(say("overflow", OVERFLOWED, true));
        steps.add(new BuildDemo.Hand(SOURCE, NORTH, "minecraft:raw_iron", 25));
        steps.add(new BuildDemo.Slide("iron", "minecraft:raw_iron", new double[][] {{1.5, 1.4, 2.85}, {1.5, 1.1, 2.45}, {3.5, 1.1, 2.45}, {3.5, 1.4, 2.85}, {3.5, 1.5, 3.5}}, 36));
        steps.add(new BuildDemo.Success(FILTERED));
        steps.add(new BuildDemo.Hand(SOURCE, NORTH, "minecraft:cobblestone", 25));
        steps.add(new BuildDemo.Slide("stone", "minecraft:cobblestone", new double[][] {{1.5, 1.4, 2.85}, {1.5, 1.1, 2.45}, {5.5, 1.1, 2.45}, {5.5, 1.4, 2.85}, {5.5, 1.5, 3.5}}, 48));
        steps.add(new BuildDemo.Success(OVERFLOWED));
        steps.add(say("filter_run", FILTERED, true));
        return new BuildDemo("awl_filter", "artifact_awl", ITEMS, new BuildDemo.Say("guide.relicforge.demo.machine.filter_title"), PLATE_WIDE, blocks, steps);
    }

    // --- rf796: Split and Cisterns -------------------------------------------------------------------------

    /** The twist and the store (shapes as the rune data has them; BuildDemoTest checks): Split (a How), Cistern. */
    public static final String[][] STORE_RUNES = {{"split", "wdaw"}, {"cistern", "awwwa"}};
    /** The two Intake barrels {@link #split} shares between: where {@link #filter} has its Filter and Overflow barrels. */
    public static final int[] LEFT_IN = FILTERED, RIGHT_IN = OVERFLOWED;

    /** Sharing items: an Outflow with Split beside it sends to its two Intakes in turn. */
    public static BuildDemo split() {
        List<BuildDemo.Block> blocks = new ArrayList<>();
        for (int[] b : new int[][] {SOURCE, LEFT_IN, RIGHT_IN}) blocks.add(new BuildDemo.Block("minecraft:barrel", b[0], b[1], b[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        steps.add(new BuildDemo.Carve(SOURCE, NORTH, rune(2).encode(), 1));
        steps.add(new BuildDemo.Carve(LEFT_IN, NORTH, rune(1).encode(), 1));
        steps.add(new BuildDemo.Carve(RIGHT_IN, NORTH, rune(1).encode(), 1));
        net(steps, FILTER_NET, FILTER_JOINS, 1);
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(say("split_without", new int[] {3, 0, 2}, true));
        steps.add(new BuildDemo.Hand(SOURCE, NORTH, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(SOURCE, NORTH, beside(STORE_RUNES[0][1], rune(2)).encode(), CARVE));
        steps.add(say("split_rule", SOURCE, true));
        steps.add(new BuildDemo.Hand(SOURCE, NORTH, "minecraft:raw_iron", 25));
        // Four ores, one after another, each to the other barrel from the last.
        for (int i = 0; i < 4; i++) {
            double x = (i % 2 == 0 ? LEFT_IN : RIGHT_IN)[0] + 0.5;
            steps.add(new BuildDemo.Slide("ore" + i, "minecraft:raw_iron",
                    new double[][] {{1.5, 1.4, 2.85}, {1.5, 1.1, 2.45}, {x, 1.1, 2.45}, {x, 1.4, 2.85}, {x, 1.5, 3.5}}, i % 2 == 0 ? 30 : 42));
        }
        steps.add(new BuildDemo.Success(LEFT_IN));
        steps.add(new BuildDemo.Success(RIGHT_IN));
        steps.add(say("split_run", new int[] {4, 1, 3}, true));
        return new BuildDemo("awl_split", "artifact_awl", ITEMS, new BuildDemo.Say("guide.relicforge.demo.machine.split_title"), PLATE_WIDE, blocks, steps);
    }

    /**
     * The Cistern in {@link #cistern}: a block of stone bricks 3 wide, 3 deep and 4 tall, hollow 2 blocks up its middle,
     * keystone on its north face by the upper hollow block.
     */
    public static final int[] CISTERN_KEY = {1, 3, 3};
    static final int[][] CISTERN_HOLLOW = {{1, 2, 4}, {1, 3, 4}};
    /** The conduit run from the Mana Kiln's front wall, down its plinth, along the plate's front row, up onto the Cistern's front. */
    public static final int[][] CISTERN_RUN = {{5, 2, 3, NORTH}, {5, 1, 3, NORTH}, {5, 0, 2, UP}, {4, 0, 2, UP}, {3, 0, 2, UP}, {2, 0, 2, UP}, {1, 0, 2, UP}, {1, 1, 3, NORTH}, {1, 2, 3, NORTH}};

    /** Storing Mana: a Mana Kiln's Conduits run to a Cistern, which keeps what no machine uses. */
    public static BuildDemo cistern() {
        List<BuildDemo.Block> cube = new ArrayList<>();
        for (int y = 1; y <= 4; y++)
            for (int z = 3; z <= 5; z++)
                for (int x = 0; x <= 2; x++)
                    if (x != 1 || z != 4 || (y != CISTERN_HOLLOW[0][1] && y != CISTERN_HOLLOW[1][1])) cube.add(new BuildDemo.Block("minecraft:stone_bricks", x, y, z, 0));
        List<BuildDemo.Block> kiln = kiln();
        List<BuildDemo.Block> blocks = new ArrayList<>(cube);
        blocks.addAll(kiln);
        int[] kilnKey = {4, 2, 4}, feed = {4, 4, 4}, barrel = {4, 5, 4};
        blocks.add(new BuildDemo.Block("minecraft:barrel", barrel[0], barrel[1], barrel[2], 0));
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(kiln)));
        steps.add(new BuildDemo.Carve(kilnKey, WEST, groove(2).encode(), 1));
        steps.add(new BuildDemo.Carve(feed, UP, rune(1).encode(), 1));
        steps.add(new BuildDemo.Show(List.of(barrel)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(new BuildDemo.Show(at(cube)));
        steps.add(say("cistern_shape", CISTERN_KEY, true));
        steps.add(new BuildDemo.Hand(CISTERN_KEY, NORTH, "artifact_awl", 30));
        steps.add(new BuildDemo.Carve(CISTERN_KEY, NORTH, middle(STORE_RUNES[1][1]).encode(), CARVE));
        steps.add(new BuildDemo.Success(CISTERN_KEY));
        steps.add(say("cistern_size", CISTERN_KEY, false));
        run(steps, CISTERN_RUN, "conduit");
        steps.add(new BuildDemo.Hand(barrel, NORTH, "relic_shard", 30));
        steps.add(say("cistern_link", new int[] {3, 0, 2}, true));
        // The Mana Kiln's Mana runs down the Conduits and fills the Cistern.
        for (int[] f : CISTERN_RUN) steps.add(new BuildDemo.Pour(new int[] {f[0], f[1], f[2]}, f[3], 1f, com.jams.relicforge.core.guide.Draw.MANA, 5));
        steps.add(new BuildDemo.Pour(CISTERN_KEY, NORTH, 1f, com.jams.relicforge.core.guide.Draw.MANA, 40));
        steps.add(new BuildDemo.Success(CISTERN_KEY));
        steps.add(say("cistern_back", CISTERN_KEY, true));
        return new BuildDemo("awl_cistern", "artifact_awl", MANA, new BuildDemo.Say("guide.relicforge.demo.machine.cistern_title"), PLATE_WIDE, blocks, steps);
    }

    /**
     * A branching groove network cut outward from its first face: each face in from the edge toward the face it was
     * reached from, to the middle, then out to each face it leads on to.
     */
    private static void net(List<BuildDemo.Step> steps, int[][] faces, int[][] joins, int ticks) {
        List<List<Integer>> next = new ArrayList<>();
        for (int i = 0; i < faces.length; i++) next.add(new ArrayList<>());
        for (int[] j : joins) {
            next.get(j[0]).add(j[1]);
            next.get(j[1]).add(j[0]);
        }
        int[] from = new int[faces.length];
        java.util.Arrays.fill(from, -2);
        java.util.ArrayDeque<Integer> todo = new java.util.ArrayDeque<>(List.of(0));
        from[0] = -1;
        while (!todo.isEmpty()) {
            int i = todo.poll();
            List<double[]> lines = new ArrayList<>();
            if (from[i] >= 0) lines.add(edgeLine(faces[i], faces[from[i]], true));
            for (int j : next.get(i)) {
                if (from[j] != -2) continue;
                from[j] = i;
                todo.add(j);
                lines.add(edgeLine(faces[i], faces[j], false));
            }
            lines.removeIf(java.util.Objects::isNull);
            steps.add(new BuildDemo.Groove(new int[] {faces[i][0], faces[i][1], faces[i][2]}, faces[i][3], lines.toArray(new double[0][]), ticks, "channel"));
        }
    }

    /** The line on face {@code f} between its middle and its edge toward {@code to}: in from the edge, or out to it. */
    private static double[] edgeLine(int[] f, int[] to, boolean in) {
        com.jams.relicforge.core.rune.works.Side edge = com.jams.relicforge.core.rune.works.Grooves.edgeTo(face(f), face(to));
        if (edge == null) return null;
        double[] e = edgeUv(f[3], edge);
        return in ? new double[] {e[0], e[1], 0.5, 0.5} : new double[] {0.5, 0.5, e[0], e[1]};
    }

    /** A groove run cut face by face, each face's lines joining it to the faces before and after it. */
    private static void run(List<BuildDemo.Step> steps, int[][] faces, String word) {
        for (int i = 0; i < faces.length; i++) {
            // Cut the way the run goes: in from the edge the last face ended at, to the middle, then out to the next.
            List<double[]> lines = new ArrayList<>();
            for (int j : new int[] {i - 1, i + 1}) {
                if (j < 0 || j >= faces.length) continue;
                com.jams.relicforge.core.rune.works.Side edge = com.jams.relicforge.core.rune.works.Grooves.edgeTo(face(faces[i]), face(faces[j]));
                if (edge == null) continue;
                double[] e = edgeUv(faces[i][3], edge);
                lines.add(j < i ? new double[] {e[0], e[1], 0.5, 0.5} : new double[] {0.5, 0.5, e[0], e[1]});
            }
            steps.add(new BuildDemo.Groove(new int[] {faces[i][0], faces[i][1], faces[i][2]}, faces[i][3], lines.toArray(new double[0][]), PER_FACE, word));
        }
    }

    public static com.jams.relicforge.core.rune.works.Cell.Face face(int[] f) {
        return new com.jams.relicforge.core.rune.works.Cell.Face(new com.jams.relicforge.core.rune.works.Cell(f[0], f[1], f[2]),
                com.jams.relicforge.core.rune.works.Side.values()[f[3]]);
    }

    /** Where on face {@code face} (0 down to 5 east) the middle of its edge toward {@code edge} lies, as (u, v): as the world cuts it. */
    static double[] edgeUv(int face, com.jams.relicforge.core.rune.works.Side edge) {
        String name = com.jams.relicforge.core.rune.works.Side.values()[face].name().toLowerCase(java.util.Locale.ROOT);
        double[] c = Slate.point(name, 0.5, 0.5);
        double[] want = {c[0] + edge.dx * 0.5, c[1] + edge.dy * 0.5, c[2] + edge.dz * 0.5};
        double[] best = null;
        double bestD = Double.MAX_VALUE;
        for (double[] uv : new double[][] {{0.5, 0}, {0.5, 1}, {0, 0.5}, {1, 0.5}}) {
            double[] p = Slate.point(name, uv[0], uv[1]);
            double d = (p[0] - want[0]) * (p[0] - want[0]) + (p[1] - want[1]) * (p[1] - want[1]) + (p[2] - want[2]) * (p[2] - want[2]);
            if (d < bestD) {
                bestD = d;
                best = uv;
            }
        }
        return best;
    }

    /** {@link #GROOVES}' {@code i}th rune, in the middle of the slate. */
    public static Stroke groove(int i) {
        return middle(GROOVES[i][1]);
    }

    /** A 3 by 3 stone-brick wall from x {@code x0}, standing at z {@code z}: a Crude Crushing Wheel's frame. */
    private static List<BuildDemo.Block> wallAt(int x0, int z) {
        List<BuildDemo.Block> out = new ArrayList<>();
        for (int y = 1; y <= 3; y++) for (int x = x0; x < x0 + 3; x++) out.add(new BuildDemo.Block("minecraft:stone_bricks", x, y, z, 0));
        return out;
    }

    /** A Kiln: a 3 by 3 plinth, on it a flue three high at (5, 2..4, 4) walled on its four sides. */
    private static List<BuildDemo.Block> kiln() {
        List<BuildDemo.Block> out = new ArrayList<>();
        for (int z = 3; z <= 5; z++) for (int x = 4; x <= 6; x++) out.add(new BuildDemo.Block("minecraft:stone_bricks", x, 1, z, 0));
        for (int y = 2; y <= 4; y++)
            for (int[] w : new int[][] {{4, 4}, {6, 4}, {5, 3}, {5, 5}}) out.add(new BuildDemo.Block("minecraft:stone_bricks", w[0], y, w[1], 0));
        return out;
    }

    /** {@link #MACHINE}'s {@code i}th rune, in the middle of the slate. */
    public static Stroke rune(int i) {
        return middle(MACHINE[i][1]);
    }

    /** rf794: a rune of {@code shape} on the slate's dots that {@code next} leaves free, as a twist carved beside its port rune. */
    public static Stroke beside(String shape, Stroke next) {
        java.util.Set<Hex> used = new java.util.HashSet<>(next.points());
        for (Hex h : Slate.dots())
            for (int d = 0; d < 6; d++) {
                Stroke s = Stroke.draw(shape, h, d);
                if (Slate.fits(s) && s.points().stream().noneMatch(used::contains)) return s;
            }
        return middle(shape);
    }

    /** A rune of {@code shape} near the middle of the slate. */
    static Stroke middle(String shape) {
        for (int d = 0; d < 6; d++) {
            Stroke s = Stroke.draw(shape, new Hex(-1, 0), d);
            if (Slate.fits(s)) return s;
        }
        for (Hex h : Slate.dots()) {
            Stroke s = Stroke.draw(shape, h, 0);
            if (Slate.fits(s)) return s;
        }
        return Stroke.draw(shape, new Hex(0, 0), 0);
    }

    /** A 3 by 3 stone-brick wall standing across the plate's middle: a Crude Crushing Wheel's frame. */
    private static List<BuildDemo.Block> square() {
        List<BuildDemo.Block> out = new ArrayList<>();
        for (int y = 1; y <= 3; y++) for (int x = 1; x <= 3; x++) out.add(new BuildDemo.Block("minecraft:stone_bricks", x, y, 2, 0));
        return out;
    }

    private static List<BuildDemo.Block> chests() {
        return List.of(new BuildDemo.Block("minecraft:chest", IN_CHEST[0], IN_CHEST[1], IN_CHEST[2], 0),
                new BuildDemo.Block("minecraft:chest", OUT_CHEST[0], OUT_CHEST[1], OUT_CHEST[2], 0));
    }

    static BuildDemo.Text say(String line, int[] at, boolean keyframe) {
        return new BuildDemo.Text(new BuildDemo.Say("guide.relicforge.demo.machine." + line), at, BuildDemo.READ, keyframe);
    }

    /** Carving: an awl on a stone face opens the slate, three runes are drawn and cut, and they read as one array. */
    public static BuildDemo carve() {
        List<BuildDemo.Block> blocks = wall();
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.slate"), true));
        steps.add(new BuildDemo.Hand(CARVED, NORTH, "artifact_awl", 40));
        steps.add(new BuildDemo.Wait(20));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.draw"), false));
        for (int i = 0; i < ARRAY.length; i++) {
            steps.add(new BuildDemo.Carve(CARVED, NORTH, stroke(i).encode(), CARVE));
            steps.add(new BuildDemo.Wait(BuildDemo.GAP / 2));
            steps.add(text(new BuildDemo.Say(ARRAY[i][1], "rune.relicforge.name." + ARRAY[i][0]), true));
        }
        steps.add(new BuildDemo.Success(CARVED));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.order"), true));
        return new BuildDemo("awl_carve", "artifact_awl", ARRAYS, new BuildDemo.Say("guide.relicforge.demo.awl.carve_title"), PLATE, blocks, steps);
    }

    /** At work: the carved array takes a relic as its focus and Mana, then casts at a creature that walks into it. */
    public static BuildDemo array() {
        List<BuildDemo.Block> blocks = wall();
        List<BuildDemo.Step> steps = new ArrayList<>();
        steps.add(new BuildDemo.Show(at(blocks)));
        for (int i = 0; i < ARRAY.length; i++) steps.add(new BuildDemo.Carve(CARVED, NORTH, stroke(i).encode(), 1));
        steps.add(new BuildDemo.Wait(BuildDemo.GAP));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.carved"), true));
        steps.add(new BuildDemo.Hand(CARVED, NORTH, "relic", 40));
        steps.add(new BuildDemo.Wait(20));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.focus"), true));
        steps.add(new BuildDemo.Pour(CARVED, NORTH, 1f, Draw.MANA, 50));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.mana"), true));
        // A zombie walks in along the wall's face, the array wakes, casts, and throws it back.
        double[] from = {PLATE - 0.3, 1, 0.6}, near = {CARVED[0] + 0.9, 1, 0.6}, back = {PLATE - 0.6, 1, 0.3};
        steps.add(new BuildDemo.Walk("foe", "minecraft:zombie", from, near, 50));
        steps.add(new BuildDemo.Success(CARVED));
        steps.add(new BuildDemo.Pour(CARVED, NORTH, 0.7f, Draw.MANA, 6));
        steps.add(new BuildDemo.Walk("foe", "minecraft:zombie", near, back, 8));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.cast"), true));
        steps.add(text(new BuildDemo.Say("guide.relicforge.demo.awl.turret"), false));
        return new BuildDemo("awl_array", "artifact_awl", ARRAYS, new BuildDemo.Say("guide.relicforge.demo.awl.array_title"), PLATE, blocks, steps);
    }

    /** The array's {@code i}th rune, on the slate where the guide's slate page draws it. */
    public static Stroke stroke(int i) {
        String shape = ARRAY[i][2];
        Hex near = STARTS[i];
        for (int d = 0; d < 6; d++) {
            Stroke s = Stroke.draw(shape, near, d);
            if (Slate.fits(s)) return s;
        }
        for (Hex h : Slate.dots()) {
            Stroke s = Stroke.draw(shape, h, 0);
            if (Slate.fits(s)) return s;
        }
        return Stroke.draw(shape, new Hex(0, 0), 0);
    }

    /** A stone-brick wall three wide and two high across the plate's middle; the carved block in its top row. */
    private static List<BuildDemo.Block> wall() {
        List<BuildDemo.Block> out = new ArrayList<>();
        for (int y = 1; y <= 2; y++) for (int x = 1; x <= 3; x++) out.add(new BuildDemo.Block("minecraft:stone_bricks", x, y, 2, 0));
        return out;
    }

    private static List<int[]> at(List<BuildDemo.Block> blocks) {
        List<int[]> out = new ArrayList<>();
        for (BuildDemo.Block b : blocks) out.add(new int[]{b.x(), b.y(), b.z()});
        return out;
    }

    private static BuildDemo.Text text(BuildDemo.Say say, boolean keyframe) {
        return new BuildDemo.Text(say, CARVED, BuildDemo.READ, keyframe);
    }
}
