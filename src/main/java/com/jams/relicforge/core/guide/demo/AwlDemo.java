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
        return List.of(carve(), array(), machine(), wrong());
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
        return new BuildDemo("awl_machine", "artifact_awl", "runic_awling", new BuildDemo.Say("guide.relicforge.demo.machine.title"), PLATE, blocks, steps);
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
        return new BuildDemo("awl_writ_wrong", "artifact_awl", "runic_awling", new BuildDemo.Say("guide.relicforge.demo.machine.wrong_title"), PLATE, blocks, steps);
    }

    /** A {@link BuildDemo.Writ}'s writ as the world draws it (QuillDemo's first, run by the real quill): {cells, path, colour}. */
    public static String[] writ(String name, boolean ran) {
        return com.jams.relicforge.core.guide.visual.QuillDemo.machine(name.endsWith("_wrong"), ran);
    }

    /** {@link #MACHINE}'s {@code i}th rune, in the middle of the slate. */
    public static Stroke rune(int i) {
        String shape = MACHINE[i][1];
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

    private static BuildDemo.Text say(String line, int[] at, boolean keyframe) {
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
        return new BuildDemo("awl_carve", "artifact_awl", "runic_awling", new BuildDemo.Say("guide.relicforge.demo.awl.carve_title"), PLATE, blocks, steps);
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
        return new BuildDemo("awl_array", "artifact_awl", "runic_awling", new BuildDemo.Say("guide.relicforge.demo.awl.array_title"), PLATE, blocks, steps);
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
