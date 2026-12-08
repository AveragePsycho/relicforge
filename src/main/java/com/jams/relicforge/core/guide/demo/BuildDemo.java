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
    public sealed interface Step permits Show, Text, Outline, Success, Wait, Carve, Pour, Hand, Walk, Writ, Groove, Slide, Hang, Power, Spin {}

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

    /**
     * rf790 (Runic Awling scenes): a rune cut into a block face over {@code ticks}, stroke drawn dot to dot as the slate
     * draws it. {@code face} is a direction's 3D index (0 down, 1 up, 2 north, 3 south, 4 west, 5 east); {@code stroke}
     * is {@code core.rune.Stroke.encode()}. The face keeps every rune cut into it.
     */
    public record Carve(int[] at, int face, String stroke, int ticks) implements Step {}

    /** Mana poured into (or drained out of) a carved face's grooves, to {@code to} (0-1 of them full) over {@code ticks}. */
    public record Pour(int[] at, int face, float to, int colour, int ticks) implements Step {}

    /** The hand using {@code item} (an item id, bare for Relicforge's own) on a block face: Ponder's right-click prompt. */
    public record Hand(int[] at, int face, String item, int ticks) implements Step {}

    /** A creature ({@code entity}, a registry id) moving from one point to another over {@code ticks}; {@code name} keeps it between walks. */
    public record Walk(String name, String entity, double[] from, double[] to, int ticks) implements Step {}

    /**
     * rf791: a writ-language writ across the wall round the keystone at {@code at}, face {@code face}, as the world draws it:
     * {@code writ} names it ("first", the Crude Crusher's first writ; "first_wrong", the same cut wrong), as just cut or,
     * {@code ran}, as it reads after a cycle (QuillDemo.machine works it out when the scene plays, once the game's glyphs are
     * loaded). Cells it didn't have before are cut one after another over {@code ticks}; the rest take their new look at once.
     */
    public record Writ(int[] at, int face, String writ, boolean ran, int ticks) implements Step {}

    /**
     * rf792: a groove (Channel, Conduit) cut on a face over {@code ticks}: {@code lines} (u0, v0, u1, v1 on the face) from its
     * middle to each edge where it joins the next face of its run, as the world cuts a joined groove.
     */
    /** rf795: {@code word} is what the groove is (a rune id like channel, or a glyph id like num_1), for Ponder's identify mode. */
    public record Groove(int[] at, int face, double[][] lines, int ticks, String word) implements Step {}

    /** rf792: an item ({@code item}, an item id, bare for Relicforge's own) sliding along {@code points} over {@code ticks}; {@code name} keeps it between slides. */
    public record Slide(String name, String item, double[][] points, int ticks) implements Step {}

    /** rf794: an item frame hung on face {@code face} of the block at {@code at}, holding {@code item} (a Filter's or a Mould's pick). */
    public record Hang(int[] at, int face, String item) implements Step {}

    /** rf801: the redstone blocks at {@code at} switched over: a lever thrown, a lamp lit (or back again). */
    public record Power(List<int[]> at) implements Step {}

    /** Create integration: Create's shafts or cogs at these blocks start turning at {@code rpm} (played only with Create). */
    public record Spin(List<int[]> at, float rpm) implements Step {}

    /** Ticks a line of text stays up, and the pause after it. */
    public static final int READ = 70, GAP = 15;

    private final String id, component, tag;
    private final Say title;
    private final int plate;
    private final List<Block> blocks;
    private final List<Step> steps;

    private BuildDemo(String id, String component, Say title, int plate, List<Block> blocks, List<Step> steps) {
        this(id, component, "workshop", title, plate, blocks, steps);
    }

    BuildDemo(String id, String component, String tag, Say title, int plate, List<Block> blocks, List<Step> steps) {
        this.tag = tag;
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

    /** The Ponder tag the scene is filed under: "workshop", or one of AwlDemo.TOPICS. */
    public String tag() {
        return tag;
    }

    /** rf790: every scene Ponder plays: the workshop's builds ({@link #all}), then Runic Awling's ({@link AwlDemo#all}). */
    public static List<BuildDemo> scenes() {
        List<BuildDemo> out = new ArrayList<>(all());
        out.addAll(AwlDemo.all());
        return out;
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
        for (String also : AwlDemo.alsoOn(id)) if (!out.contains(also)) out.add(also);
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
        out.add(room());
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
        // The core and the body: a station's core first, then its body round it; a kiln's walls first, then the
        // Casting Forge into its gap in them (it sits in a wall, so it would float with no walls yet).
        List<int[]> core = f.line(""), body = f.line("body");
        Say coreSay = new Say(kiln ? "guide.relicforge.demo.kiln_core" : "guide.relicforge.demo.core", "block.relicforge." + station);
        StationBody.Spec spec = StationBody.of(station);
        // A station standing on its body (the Soul Font's dais, the Armourer's Stand's floor) is built body first too.
        boolean bodyFirst = kiln || spec.under();
        Say bodySay = kiln ? new Say("guide.relicforge.demo.kiln_walls", ex.size())
                : new Say(spec.under() ? "guide.relicforge.demo.body_under" : "guide.relicforge.demo.body", "block.relicforge." + spec.body(), spec.maxSize());
        if (!bodyFirst) {
            steps.add(new Show(core));
            steps.add(new Wait(GAP));
            steps.add(text(coreSay, core.get(0), true));
        }
        if (!body.isEmpty()) {
            steps.add(new Show(body));
            steps.add(new Wait(GAP));
            steps.add(text(bodySay, f.centre(body), true));
        }
        if (bodyFirst) {
            steps.add(new Show(core));
            steps.add(new Wait(GAP));
            steps.add(text(coreSay, core.get(0), true));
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
            int[] core = {ox + 1, 1, oz};
            for (int x = 0; x < 3; x++) for (int y = 1; y <= 2; y++) for (int z = 0; z < 3; z++) {
                boolean wall = x == 0 || x == 2 || z == 0 || z == 2 || y == 2;
                if (!wall || (x == 1 && y == 1 && z == 0)) continue;
                int[] at = {ox + x, y, oz + z};
                blocks.add(new Block(ids[k], at[0], at[1], at[2], 0));
                walls.add(at);
            }
            // The Casting Forge in the north wall, facing out of its hollow toward Ponder's camera (north-west).
            blocks.add(new Block("relic_forge", core[0], core[1], core[2], 0));
            steps.add(new Show(walls));
            steps.add(new Show(List.<int[]>of(core)));
            steps.add(new Wait(GAP));
            steps.add(new Outline(walls, ForgeKit.COUNTS, READ));
            steps.add(text(new Say("guide.relicforge.demo.stones.kiln", "workshop.relicforge.kilnstone." + STONES[k],
                    "workshop.relicforge.kilnstone." + STONES[k] + ".does"), core, true));
        }
        steps.add(text(new Say("guide.relicforge.demo.stones.mix"), new int[]{2, 2, 4}, true));
        steps.add(new Success(new int[]{2, 1, 3}));
        steps.add(new Success(new int[]{6, 1, 3}));
        return new BuildDemo("kiln_stones", "relic_forge", new Say("guide.relicforge.demo.stones.title"), plate, blocks, steps);
    }

    /**
     * Workshop rooms (K1-K4 A; workshop review 2026-11-13: the build scenes only ever showed an open floor): an anvil in a
     * closed room. The floor first (all of it is the footing), then the station, two walls and the room parts set well
     * apart, then the last walls and the roof with a doorway left in them, which still counts as closed.
     */
    public static BuildDemo room() {
        List<Block> blocks = new ArrayList<>();
        List<Step> steps = new ArrayList<>();
        int plate = 9, lo = 1, hi = 7, roof = 5;
        List<int[]> floor = new ArrayList<>(), far = new ArrayList<>(), near = new ArrayList<>(), top = new ArrayList<>();
        for (int x = lo; x <= hi; x++) for (int z = lo; z <= hi; z++) {
            blocks.add(new Block("minecraft:nether_bricks", x, 1, z, 0));
            floor.add(new int[]{x, 1, z});
            blocks.add(new Block("minecraft:stone_bricks", x, roof, z, 0));
            top.add(new int[]{x, roof, z});
            boolean wall = x == lo || x == hi || z == lo || z == hi;
            if (!wall) continue;
            for (int y = 2; y < roof; y++) {
                // The doorway: two tall, in the north wall, toward Ponder's camera.
                if (z == lo && x == 4 && y <= 3) continue;
                blocks.add(new Block("minecraft:stone_bricks", x, y, z, 0));
                // Ponder looks from the north-west: the south and east walls stand behind the room, the others in front.
                (z == hi || x == hi ? far : near).add(new int[]{x, y, z});
            }
        }
        int[] core = {3, 2, 4}, bed = {4, 2, 4}, brazier = {6, 2, 6}, tub = {2, 2, 6};
        blocks.add(new Block("forge_anvil", core[0], core[1], core[2], 0));
        blocks.add(new Block("anvil_bed", bed[0], bed[1], bed[2], 0));
        blocks.add(new Block("forge_brazier", brazier[0], brazier[1], brazier[2], 0));
        blocks.add(new Block("slack_tub", tub[0], tub[1], tub[2], 0));
        steps.add(new Show(floor));
        steps.add(new Wait(GAP));
        steps.add(new Outline(floor, ForgeKit.COUNTS, READ));
        steps.add(text(new Say("guide.relicforge.demo.room.floor"), new int[]{4, 1, 4}, true));
        steps.add(new Show(List.of(core, bed)));
        steps.add(new Show(far));
        steps.add(new Wait(GAP));
        steps.add(new Show(List.of(brazier, tub)));
        steps.add(new Outline(List.of(brazier, tub), ForgeKit.COUNTS, READ));
        steps.add(text(new Say("guide.relicforge.demo.room.parts", StationBody.ROOM_REACH), brazier, true));
        steps.add(new Show(near));
        steps.add(new Show(top));
        steps.add(new Wait(GAP));
        steps.add(text(new Say("guide.relicforge.demo.room.closed", com.jams.relicforge.core.workshop.WorkshopRoom.DOOR_WIDE,
                com.jams.relicforge.core.workshop.WorkshopRoom.DOOR_TALL), new int[]{4, 3, 1}, true));
        steps.add(new Success(new int[]{4, 2, 1}));
        return new BuildDemo("workshop_room", "forge_anvil", new Say("guide.relicforge.demo.room.title"), plate, blocks, steps);
    }

    private static Text text(Say say, int[] at, boolean keyframe) {
        return new Text(say, at, READ, keyframe);
    }

    /** An example moved onto a base plate: layer 0 the plate, the footing on layer 1, centred across the plate. */
    private static final class Frame {
        final int plate;
        final String core;
        final List<Block> blocks = new ArrayList<>();
        final Map<String, List<int[]>> lines = new LinkedHashMap<>();

        Frame(StationViewer.Example ex) {
            core = ex.station();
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
            turn(bestTurn());
        }

        // --- facing the camera ---
        // Ponder looks down on the plate from the north-west: it sees blocks' tops, north and west faces. The examples are
        // drawn for the guide's turning view, fronts mostly south, so the build is turned (in quarter turns about the
        // plate's middle) to the way that shows the most Relicforge blocks unhidden and front-on, the core above all.

        /** Toward the camera, in blocks: west, up and north (Ponder's -35 degree pitch, 145 degree yaw). */
        private static final double[] TO_CAMERA = {-0.47, 0.574, -0.67};

        private int bestTurn() {
            int best = 0;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int q = 0; q < 4; q++) {
                double sc = score(q);
                if (sc > bestScore + 1e-9) {
                    bestScore = sc;
                    best = q;
                }
            }
            return best;
        }

        /**
         * How well the build reads turned {@code q} quarter turns: each Relicforge block seen (+1) and how near the camera's
         * side of the plate it stands (up to +1), the core counting x3; a turn that shows the core's front always wins.
         */
        double score(int q) {
            java.util.Set<Long> solid = new java.util.HashSet<>();
            List<int[]> turned = new ArrayList<>();
            for (Block b : blocks) {
                int[] p = turn(q, b.x(), b.z());
                turned.add(new int[]{p[0], b.y(), p[1]});
                if (!b.id().equals("minecraft:glass")) solid.add(key(p[0], b.y(), p[1]));
            }
            double sc = 0, mid = (plate - 1) / 2.0, flat = Math.hypot(TO_CAMERA[0], TO_CAMERA[2]);
            for (int i = 0; i < blocks.size(); i++) {
                Block b = blocks.get(i);
                if (b.id().contains(":")) continue;
                boolean isCore = b.id().equals(core);
                double w = isCore ? 3 : 1;
                int[] p = turned.get(i);
                sc += w * seen(p, solid);
                sc += w * ((p[0] - mid) * TO_CAMERA[0] + (p[2] - mid) * TO_CAMERA[2]) / flat / Math.max(1, mid);
                int facing = (b.facing() + q) & 3;
                if (isCore && (facing == 0 || facing == 3)) sc += 100; // the core's front always shows
            }
            return sc;
        }

        /**
         * How much of the block the camera sees, 0 to 1: of the middles of its three faces that look toward the camera
         * (top, west, north), the share whose straight line toward the camera leaves the build without passing through
         * another block.
         */
        private static double seen(int[] p, java.util.Set<Long> solid) {
            double[][] from = {{p[0] + 0.5, p[1] + 1.01, p[2] + 0.5}, {p[0] - 0.01, p[1] + 0.5, p[2] + 0.5}, {p[0] + 0.5, p[1] + 0.5, p[2] - 0.01}};
            int clear = 0;
            for (double[] f : from) if (clear(f, p, solid)) clear++;
            return clear / 3.0;
        }

        private static boolean clear(double[] f, int[] p, java.util.Set<Long> solid) {
            long self = key(p[0], p[1], p[2]);
            for (double t = 0; t < 12; t += 0.2) {
                long k = key((int) Math.floor(f[0] + TO_CAMERA[0] * t), (int) Math.floor(f[1] + TO_CAMERA[1] * t), (int) Math.floor(f[2] + TO_CAMERA[2] * t));
                if (k != self && solid.contains(k)) return false;
            }
            return true;
        }

        /** {@code (x, z)} turned {@code q} quarter turns clockwise seen from above (north to east) about the plate's middle. */
        private int[] turn(int q, int x, int z) {
            for (int i = 0; i < (q & 3); i++) {
                int nx = plate - 1 - z;
                z = x;
                x = nx;
            }
            return new int[]{x, z};
        }

        /** Turns every block and line point {@code q} quarter turns; facings go round with them. */
        private void turn(int q) {
            if ((q & 3) == 0) return;
            List<Block> was = new ArrayList<>(blocks);
            blocks.clear();
            for (Block b : was) {
                int[] p = turn(q, b.x(), b.z());
                blocks.add(new Block(b.id(), p[0], b.y(), p[1], (b.facing() + q) & 3));
            }
            for (List<int[]> pts : lines.values()) for (int[] at : pts) {
                int[] p = turn(q, at[0], at[2]);
                at[0] = p[0];
                at[2] = p[1];
            }
        }

        private static long key(int x, int y, int z) {
            return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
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
