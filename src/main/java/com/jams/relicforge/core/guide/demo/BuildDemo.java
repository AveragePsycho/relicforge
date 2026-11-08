package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.visual.FoundryBuild;
import com.jams.relicforge.core.guide.visual.StationViewer;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.StationBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * UI/UX design (2026-11-07, U1: Create's Ponder library): a Ponder scene that builds a workshop station block by block,
 * from the same example the guide's Example builds page shows ({@link StationViewer#example}), so the scene, the page
 * and the station's own rules ({@link StationBody#assemble}) never disagree. One per station, plus the kiln and a whole
 * foundry ({@link FoundryBuild}).
 *
 * <p>Pure data: the steps say what to show and what to say, in lang keys. {@code compat.PonderScenes} plays them through
 * Ponder; {@code tools/ponder_demos} writes each scene's schematic ({@code assets/relicforge/ponder/<id>.nbt}) and its
 * Ponder lang lines from them. The test {@code BuildDemoTest} checks those files are in step with the steps.
 */
public final class BuildDemo {
    /** A block of the scene's schematic: its id ({@code minecraft:...} or a Relicforge path), where, which way it faces (0 N, 1 E, 2 S, 3 W). */
    public record Block(String id, int x, int y, int z, int facing) {}

    /** A line of text: a lang key with its arguments (each another lang key, or a number). */
    public record Say(String key, List<Object> args) {
        public Say(String key, Object... args) {
            this(key, List.of(args));
        }
    }

    /** One beat of the scene. */
    public sealed interface Step permits Show, Text, Outline, Success, Wait {}

    /** Blocks drop in from above. */
    public record Show(List<int[]> at) implements Step {}

    /** A line of text pointing at a block (the top of it), held {@code ticks}; {@code key} marks a keyframe. */
    public record Text(Say say, int[] at, int ticks, boolean keyframe) implements Step {}

    /** A lens outline round blocks ({@link ForgeKit#COUNTS} and friends), held {@code ticks}. */
    public record Outline(List<int[]> at, int colour, int ticks) implements Step {}

    /** The little success sparkle on a block. */
    public record Success(int[] at) implements Step {}

    /** A pause. */
    public record Wait(int ticks) implements Step {}

    /** Ticks a line of text stays up, and the pause after it. */
    public static final int READ = 70, GAP = 15;

    private final String id, component;
    private final Say title;
    private final int plate;
    private final List<Block> blocks;
    private final List<Step> steps;

    private BuildDemo(String id, String component, Say title, int plate, List<Block> blocks, List<Step> steps) {
        this.id = id;
        this.component = component;
        this.title = title;
        this.plate = plate;
        this.blocks = List.copyOf(blocks);
        this.steps = List.copyOf(steps);
    }

    /** The scene's id (its schematic's name and its lang keys' middle): {@code build_<station>}, or {@code foundry}. */
    public String id() {
        return id;
    }

    /** The block whose tooltip opens this scene first (the station's core). */
    public String component() {
        return component;
    }

    public Say title() {
        return title;
    }

    /** The base plate's side, in blocks (the schematic's layer 0). */
    public int plate() {
        return plate;
    }

    /** Every block of the schematic above the plate, already moved into the plate's frame. */
    public List<Block> blocks() {
        return blocks;
    }

    public List<Step> steps() {
        return steps;
    }

    /** The schematic's size: the plate's side across, and up to one above the tallest block. */
    public int[] size() {
        int top = 1;
        for (Block b : blocks) top = Math.max(top, b.y + 1);
        return new int[]{plate, top, plate};
    }

    /** The blocks a player can pick in game that this scene teaches: the core, its body block and its parts (Relicforge's own, no vanilla stand-ins). */
    public List<String> components() {
        List<String> out = new ArrayList<>();
        out.add(component);
        for (Block b : blocks) if (!b.id.contains(":") && !out.contains(b.id)) out.add(b.id);
        return out;
    }

    // --- the scenes -------------------------------------------------------------------------------

    /** The footing each demo stands on: Tempered (four parts), enough to show a few parts without crowding the plate. */
    public static final int GRADE = 1;

    /** Every scene: one per station in the order the workshop chapter meets them, then the foundry. */
    public static List<BuildDemo> all() {
        List<BuildDemo> out = new ArrayList<>();
        for (String s : StationViewer.STATIONS) out.add(station(s));
        out.add(foundry());
        out.add(stones());
        return out;
    }

    /** The scene that builds {@code station} on a Tempered footing. */
    public static BuildDemo station(String station) {
        StationViewer.Example ex = StationViewer.example(station, GRADE);
        boolean kiln = station.equals("relic_forge");
        Frame f = new Frame(ex);
        List<Step> steps = new ArrayList<>();
        // The floor, its footing (workshop rooms, K1 A), with a rug on it.
        List<int[]> footing = new ArrayList<>(f.line("footing"));
        steps.add(new Show(footing));
        if (!f.line("rug").isEmpty()) steps.add(new Show(f.line("rug")));
        steps.add(new Wait(GAP));
        steps.add(text(new Say(kiln ? "guide.relicforge.demo.footing" : "guide.relicforge.demo.floor", "guide.relicforge.ui.build.grade.tempered"),
                f.centre(footing), true));
        // The core.
        List<int[]> core = f.line("");
        steps.add(new Show(core));
        steps.add(new Wait(GAP));
        steps.add(text(new Say(kiln ? "guide.relicforge.demo.kiln_core" : "guide.relicforge.demo.core", "block.relicforge." + station), core.get(0), true));
        // The body.
        List<int[]> body = f.line("body");
        if (!body.isEmpty()) {
            steps.add(new Show(body));
            steps.add(new Wait(GAP));
            Say say = kiln ? new Say("guide.relicforge.demo.kiln_walls", ex.size())
                    : new Say("guide.relicforge.demo.body", "block.relicforge." + StationBody.of(station).body(), StationBody.of(station).maxSize());
            steps.add(text(say, f.centre(body), true));
        }
        // The parts, in the order the example set them.
        for (String part : ex.parts().keySet()) {
            List<int[]> at = f.line(part);
            if (at.isEmpty()) continue;
            steps.add(new Show(at));
            steps.add(new Wait(GAP / 2));
            steps.add(new Outline(at, ForgeKit.COUNTS, READ));
            // Workshop rooms (K4 A): a room part says it stands anywhere in the room.
            boolean room = StationBody.of(station).part(part) != null && StationBody.of(station).part(part).room();
            steps.add(text(new Say(room ? "guide.relicforge.demo.room_part" : "guide.relicforge.demo.part", "guide.relicforge.part." + part,
                    "guide.relicforge.part." + part + ".does"), at.get(0), false));
        }
        // What it all adds up to.
        steps.add(new Success(core.get(0)));
        steps.add(text(new Say("guide.relicforge.demo.level", ex.rig().level()), core.get(0), true));
        return new BuildDemo("build_" + station, station, new Say("guide.relicforge.demo.title", "block.relicforge." + station), f.plate, f.blocks, steps);
    }

    /** The whole foundry: the kiln, then each of its pour's blocks with what it does. */
    public static BuildDemo foundry() {
        StationViewer.Example ex = FoundryBuild.build();
        Frame f = new Frame(ex);
        List<Step> steps = new ArrayList<>();
        steps.add(new Show(f.line("footing")));
        List<int[]> core = f.line(""), walls = f.line("body");
        steps.add(new Show(core));
        steps.add(new Show(walls));
        steps.add(new Wait(GAP));
        steps.add(text(new Say("guide.relicforge.foundry.core"), core.get(0), true));
        steps.add(text(new Say("guide.relicforge.foundry.body"), f.centre(walls), false));
        for (String[] line : FoundryBuild.LINES) {
            String part = line[0];
            if (part.isEmpty() || part.equals("body")) continue;
            List<int[]> at = f.line(part);
            if (at.isEmpty()) continue;
            steps.add(new Show(at));
            steps.add(new Wait(GAP / 2));
            steps.add(new Outline(at, ForgeKit.COUNTS, READ));
            steps.add(text(new Say("guide.relicforge.foundry." + part), at.get(0), true));
        }
        steps.add(new Success(core.get(0)));
        return new BuildDemo("foundry", "kiln_drain", new Say("guide.relicforge.demo.foundry_title"), f.plate, f.blocks, steps);
    }

    /** Kiln stones (K5 A): the two stones the scene builds its kilns of, side by side. */
    public static final String[] STONES = {"granite", "bricks"};

    /**
     * Kiln stones (Jams 2026-11-07, K5 A): two small kilns side by side, one granite and one firebrick, each with what its
     * stone does, then how mixed walls count.
     */
    public static BuildDemo stones() {
        List<Block> blocks = new ArrayList<>();
        List<Step> steps = new ArrayList<>();
        int plate = 9;
        int[][] origin = {{1, 3}, {5, 3}};
        String[] ids = {"minecraft:granite", "minecraft:bricks"};
        for (int k = 0; k < 2; k++) {
            List<int[]> walls = new ArrayList<>();
            int ox = origin[k][0], oz = origin[k][1];
            int[] core = {ox + 1, 1, oz + 2};
            for (int x = 0; x < 3; x++) for (int y = 1; y <= 2; y++) for (int z = 0; z < 3; z++) {
                boolean wall = x == 0 || x == 2 || z == 0 || z == 2 || y == 2;
                if (!wall || (x == 1 && y == 1 && z == 2)) continue;
                int[] at = {ox + x, y, oz + z};
                blocks.add(new Block(ids[k], at[0], at[1], at[2], 0));
                walls.add(at);
            }
            // The Casting Forge in the front wall, facing out of its hollow (south).
            blocks.add(new Block("relic_forge", core[0], core[1], core[2], 2));
            steps.add(new Show(walls));
            steps.add(new Show(List.<int[]>of(core)));
            steps.add(new Wait(GAP));
            steps.add(new Outline(walls, ForgeKit.COUNTS, READ));
            steps.add(text(new Say("guide.relicforge.demo.stones.kiln", "workshop.relicforge.kilnstone." + STONES[k],
                    "workshop.relicforge.kilnstone." + STONES[k] + ".does"), core, true));
        }
        steps.add(text(new Say("guide.relicforge.demo.stones.mix"), new int[]{2, 2, 4}, true));
        steps.add(new Success(new int[]{2, 1, 5}));
        steps.add(new Success(new int[]{6, 1, 5}));
        return new BuildDemo("kiln_stones", "relic_forge", new Say("guide.relicforge.demo.stones.title"), plate, blocks, steps);
    }

    private static Text text(Say say, int[] at, boolean keyframe) {
        return new Text(say, at, READ, keyframe);
    }

    /** An example moved onto a base plate: layer 0 the plate, the footing on layer 1, centred across the plate. */
    private static final class Frame {
        final int plate;
        final List<Block> blocks = new ArrayList<>();
        final Map<String, List<int[]>> lines = new LinkedHashMap<>();

        Frame(StationViewer.Example ex) {
            List<Canvas.Placed> placed = StationViewer.placed(ex, null, 0, 0, 0, 0);
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (StationViewer.Block b : ex.blocks()) {
                minX = Math.min(minX, b.x());
                maxX = Math.max(maxX, b.x());
                minZ = Math.min(minZ, b.z());
                maxZ = Math.max(maxZ, b.z());
            }
            int spanX = maxX - minX + 1, spanZ = maxZ - minZ + 1;
            plate = Math.max(5, Math.max(spanX, spanZ) + 2);
            int dx = (plate - spanX) / 2 - minX, dz = (plate - spanZ) / 2 - minZ;
            // placed() keeps the example's order and skips blocks it has no id for; walk both together.
            int pi = 0;
            for (StationViewer.Block b : ex.blocks()) {
                if (pi >= placed.size()) break;
                Canvas.Placed p = placed.get(pi);
                if ((int) Math.round(p.x()) != b.x() || (int) Math.round(p.y()) != b.y() || (int) Math.round(p.z()) != b.z()) continue;
                pi++;
                int[] at = {b.x() + dx, b.y() + 1, b.z() + dz};
                blocks.add(new Block(p.block(), at[0], at[1], at[2], p.facing()));
                lines.computeIfAbsent(b.line(), k -> new ArrayList<>()).add(at);
            }
        }

        List<int[]> line(String id) {
            return lines.getOrDefault(id, List.of());
        }

        /** The block of {@code at} nearest their middle (where a line of text points). */
        int[] centre(List<int[]> at) {
            double x = 0, y = 0, z = 0;
            for (int[] p : at) {
                x += p[0];
                y += p[1];
                z += p[2];
            }
            x /= at.size();
            y /= at.size();
            z /= at.size();
            int[] best = at.get(0);
            double bd = Double.MAX_VALUE;
            for (int[] p : at) {
                double d = (p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z);
                if (d < bd) {
                    bd = d;
                    best = p;
                }
            }
            return best;
        }
    }

    // --- text ---------------------------------------------------------------------------------------

    /** A line's text, given a way to read a lang key: its arguments read the same way (numbers as they are). */
    public static String render(Say say, java.util.function.Function<String, String> lang) {
        Object[] args = new Object[say.args().size()];
        for (int i = 0; i < args.length; i++) {
            Object a = say.args().get(i);
            args[i] = a instanceof String s ? lang.apply(s) : String.valueOf(a);
        }
        String format = lang.apply(say.key());
        return args.length == 0 ? format : String.format(format, args);
    }

    /**
     * The scene's Ponder lang lines: Ponder reads {@code relicforge.ponder.<id>.header} for the title and
     * {@code .text_1}, {@code .text_2}... for its lines in the order they're shown, so they're written from the steps.
     */
    public Map<String, String> ponderLang(java.util.function.Function<String, String> lang) {
        Map<String, String> out = new LinkedHashMap<>();
        String prefix = "relicforge.ponder." + id + ".";
        out.put(prefix + "header", render(title, lang));
        int n = 1;
        for (Step s : steps) if (s instanceof Text t) out.put(prefix + "text_" + n++, render(t.say(), lang));
        return out;
    }
}
