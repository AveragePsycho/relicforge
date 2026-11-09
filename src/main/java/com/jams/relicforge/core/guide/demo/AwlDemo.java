package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * rf789 (Jams 2026-11-09: Runic Awling in Ponder): Runic Awling's Ponder scenes, as data like {@link BuildDemo}'s. Runes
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
        return List.of(carve(), array());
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
