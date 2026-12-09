package com.jams.relicforge.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.jams.relicforge.core.guide.demo.BuildDemo;
import com.jams.relicforge.core.guide.demo.Schematic;
import com.jams.relicforge.core.guide.visual.StationViewer;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Ponder scenes (UI/UX design, U1): one per station plus the foundry; their schematics and Ponder lang lines are in
 * step with their steps (run tools/ponder_demos/run.sh when this fails), every block they show is in the schematic, and
 * every block id they use is a real block.
 */
class BuildDemoTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");

    private static Map<String, String> lang() throws Exception {
        return new Gson().fromJson(Files.readString(ASSETS.resolve("lang/en_us.json")), new TypeToken<Map<String, String>>() {}.getType());
    }

    @Test
    void oneScenePerStationTheFoundryAndTheKilnStones() {
        List<BuildDemo> all = BuildDemo.all();
        assertEquals(StationViewer.STATIONS.size() + 3, all.size(), "a scene per station, the foundry, the kiln stones and the room");
        Set<String> ids = new HashSet<>();
        for (BuildDemo d : all) assertTrue(ids.add(d.id()), "two scenes called " + d.id());
    }

    @Test
    void schematicsAreInStep() throws Exception {
        for (BuildDemo d : BuildDemo.scenes()) {
            Path p = ASSETS.resolve("ponder/" + d.id() + ".nbt");
            assertTrue(Files.exists(p), p + " missing: run tools/ponder_demos/run.sh");
            assertArrayEquals(Schematic.of(d), Files.readAllBytes(p), p + " is stale: run tools/ponder_demos/run.sh");
        }
    }

    @Test
    void ponderLangIsInStep() throws Exception {
        Map<String, String> lang = lang();
        for (BuildDemo d : BuildDemo.scenes()) {
            Map<String, String> want = d.ponderLang(k -> {
                String v = lang.get(k);
                assertNotNull(v, "no lang key " + k + " in " + d.id());
                return v;
            });
            for (Map.Entry<String, String> e : want.entrySet())
                assertEquals(e.getValue(), lang.get(e.getKey()), e.getKey() + " is stale: run tools/ponder_demos/run.sh");
            // No leftover line past the last one (Ponder would never show it, but a translator would translate it).
            String next = "relicforge.ponder." + d.id() + ".text_" + (want.size());
            assertFalse(lang.containsKey(next), next + " is left over: run tools/ponder_demos/run.sh");
        }
        assertTrue(lang.containsKey("relicforge.ponder.tag.workshop"));
        // rf798: every Awl topic has its name, its line and its icon.
        for (String topic : com.jams.relicforge.core.guide.demo.AwlDemo.TOPICS) {
            assertTrue(lang.containsKey("relicforge.ponder.tag." + topic), topic);
            assertTrue(lang.containsKey("relicforge.ponder.tag." + topic + ".description"), topic);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/textures/ponder/tag/" + topic + ".png")), topic + "'s icon");
        }
    }

    @Test
    void everyShownBlockIsInTheSchematicAndEveryIdIsABlock() {
        Set<String> blockstates = new HashSet<>();
        for (Path p : listBlockstates()) blockstates.add(p.getFileName().toString().replace(".json", ""));
        for (BuildDemo d : BuildDemo.scenes()) {
            Set<String> placed = new HashSet<>();
            for (BuildDemo.Block b : d.blocks()) {
                placed.add(b.x() + "," + b.y() + "," + b.z());
                assertTrue(b.x() >= 0 && b.z() >= 0 && b.x() < d.plate() && b.z() < d.plate() && b.y() >= 1, d.id() + " block off the plate: " + b);
                if (!b.id().contains(":")) assertTrue(blockstates.contains(b.id()), d.id() + " uses " + b.id() + ", which isn't a block");
            }
            int shown = 0;
            for (BuildDemo.Step s : d.steps()) {
                if (s instanceof BuildDemo.Show show) for (int[] at : show.at()) {
                    assertTrue(placed.contains(at[0] + "," + at[1] + "," + at[2]), d.id() + " shows an empty spot " + Arrays.toString(at));
                    shown++;
                }
            }
            assertEquals(d.blocks().size(), shown, d.id() + ": every block of the build drops in once");
        }
    }

    private static List<Path> listBlockstates() {
        try (var s = Files.list(ASSETS.resolve("blockstates"))) {
            return s.toList();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Ponder looks from the north-west, so every scene is turned to show its core's front (north or west), and a kiln's forge faces out of its wall. */
    @Test
    void everyCoreFacesTheCamera() {
        for (BuildDemo d : BuildDemo.all()) {
            BuildDemo.Block core = d.blocks().stream().filter(b -> b.id().equals(d.id().equals("foundry") ? "relic_forge" : d.component())).findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertTrue(core.facing() == 0 || core.facing() == 3, d.id() + ": core faces " + core.facing());
            if (d.id().equals("build_soul_font")) continue; // the font stands on its dais, seen from above
            int[] ahead = {core.x() + (core.facing() == 3 ? -1 : 0), core.y(), core.z() + (core.facing() == 0 ? -1 : 0)};
            org.junit.jupiter.api.Assertions.assertTrue(d.blocks().stream().noneMatch(b -> b.x() == ahead[0] && b.y() == ahead[1] && b.z() == ahead[2]),
                    d.id() + ": something stands in front of the core");
        }
    }

    /** rf790: the awling scenes carve the shipped runes (their shapes as the rune data has them), each on the slate. */
    @Test
    void awlScenesCarveTheShippedRunes() throws Exception {
        for (int i = 0; i < com.jams.relicforge.core.guide.demo.AwlDemo.ARRAY.length; i++) {
            String[] r = com.jams.relicforge.core.guide.demo.AwlDemo.ARRAY[i];
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + r[0] + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), r[2], r[0] + "'s shape");
            assertTrue(com.jams.relicforge.core.rune.Slate.fits(com.jams.relicforge.core.guide.demo.AwlDemo.stroke(i)), r[0] + " fits the slate");
        }
        List<String> ids = new java.util.ArrayList<>();
        java.util.Set<String> topics = new java.util.HashSet<>();
        for (BuildDemo d : com.jams.relicforge.core.guide.demo.AwlDemo.all()) {
            ids.add(d.id());
            assertTrue(com.jams.relicforge.core.guide.demo.AwlDemo.TOPICS.contains(d.tag()) || d.tag().equals(com.jams.relicforge.core.guide.demo.AwlDemo.GEARS),
                    d.id() + " is filed under a topic");
            topics.add(d.tag());
            for (String also : com.jams.relicforge.core.guide.demo.AwlDemo.alsoOn(d.id()))
                assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/models/item/" + also + ".json")), also + " is an item");
            assertTrue(d.steps().stream().anyMatch(s -> s instanceof BuildDemo.Carve || s instanceof BuildDemo.Writ), d.id() + " carves");
        }
        assertEquals(List.of("awl_carve", "awl_array", "awl_machine", "awl_writ_wrong", "awl_sorter", "awl_counter", "awl_memory", "awl_signal", "awl_coil", "awl_channels", "awl_gather",
                "awl_filter", "awl_split", "awl_conduits", "awl_cistern"), ids.subList(0, 15));
        // rf800: then a scene per machine frame (FrameDemoTest).
        // Create integration: last, the Mana Brazier's scene, under the Create-only topic with the Governor's frame.
        for (String id : ids.subList(15, ids.size() - 1)) assertTrue(id.startsWith("frame_"), id);
        assertEquals("mana_brazier", ids.get(ids.size() - 1));
        assertTrue(topics.remove(com.jams.relicforge.core.guide.demo.AwlDemo.GEARS), "the Create topic has its scenes");
        assertEquals(new java.util.HashSet<>(com.jams.relicforge.core.guide.demo.AwlDemo.TOPICS), topics, "no topic is empty");
    }

    /** rf791: the machine scenes carve the shipped Crush, Intake and Outflow runes, and their writs read as the scenes say. */
    @Test
    void machineScenesReadAsTheySay() throws Exception {
        for (int i = 0; i < com.jams.relicforge.core.guide.demo.AwlDemo.MACHINE.length; i++) {
            String[] r = com.jams.relicforge.core.guide.demo.AwlDemo.MACHINE[i];
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + r[0] + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), r[1], r[0] + "'s shape");
            assertTrue(com.jams.relicforge.core.rune.Slate.fits(com.jams.relicforge.core.guide.demo.AwlDemo.rune(i)), r[0] + " fits the slate");
        }
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> files = new java.util.ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) files.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runes = com.jams.relicforge.core.rune.RuneData.load(files).book();
        var writs = com.jams.relicforge.core.rune.works.WritBook.load(files).book();
        com.jams.relicforge.core.guide.visual.WritDemo.source(() -> runes, () -> writs);
        try {
            String[] cut = com.jams.relicforge.core.guide.demo.AwlDemo.writ("first", false);
            var cells = com.jams.relicforge.core.rune.works.WritScene.cells(cut[0]);
            assertEquals(6, cells.size(), "the first writ's six glyphs");
            assertTrue(cells.stream().allMatch(c -> c.mark() == com.jams.relicforge.core.rune.works.Writs.DIM), "just cut, nothing lit: " + cut[0]);
            assertTrue(cut[1].isEmpty());
            // The seal is the keystone's own rune.
            assertEquals(com.jams.relicforge.core.rune.Stroke.canonical(runes.get("crush").shape()), cells.get(0).stroke().canonical());

            String[] ran = com.jams.relicforge.core.guide.demo.AwlDemo.writ("first", true);
            var lit = com.jams.relicforge.core.rune.works.WritScene.cells(ran[0]);
            assertTrue(lit.stream().allMatch(c -> c.mark() == com.jams.relicforge.core.rune.works.Writs.LIT), "run, every glyph lit: " + ran[0]);
            assertTrue(ran[1].contains("grit"), "grit in the quill's hand: " + ran[1]);

            String[] wrong = com.jams.relicforge.core.guide.demo.AwlDemo.writ("first_wrong", true);
            var bad = com.jams.relicforge.core.rune.works.WritScene.cells(wrong[0]);
            assertEquals(7, bad.size());
            java.util.Map<String, Integer> marks = new java.util.HashMap<>();
            for (var c : bad) marks.put(c.col() + "," + c.row(), c.mark());
            assertEquals(com.jams.relicforge.core.rune.works.Writs.CRACKED, marks.get("0,-1"), "Hush where Deed I goes cracks: " + wrong[0]);
            assertEquals(com.jams.relicforge.core.rune.works.Writs.DARK, marks.get("1,0"), "the scratch stays dark");
            assertEquals(com.jams.relicforge.core.rune.works.Writs.LIT, marks.get("0,0"), "Take, before it, was read");
            assertEquals(com.jams.relicforge.core.rune.works.Writs.LIT, marks.get("1,-2"), "the quill passes the cracked cell and Gives");
            // rf792: the sorter's writ lies on its wheel's own blocks; ore turns right and leaves by Give I, cobblestone runs on.
            var key = new com.jams.relicforge.core.rune.works.Cell(com.jams.relicforge.core.guide.demo.AwlDemo.SORT_KEY[0],
                    com.jams.relicforge.core.guide.demo.AwlDemo.SORT_KEY[1], com.jams.relicforge.core.guide.demo.AwlDemo.SORT_KEY[2]);
            BuildDemo sorter = com.jams.relicforge.core.guide.demo.AwlDemo.sorter();
            java.util.Set<com.jams.relicforge.core.rune.works.Cell> wheel = new java.util.HashSet<>();
            for (BuildDemo.Block b : sorter.blocks()) if (b.id().equals("minecraft:deepslate_bricks")) wheel.add(new com.jams.relicforge.core.rune.works.Cell(b.x(), b.y(), b.z()));
            String[] ore = com.jams.relicforge.core.guide.demo.AwlDemo.writ("sorter", true);
            var sorted = com.jams.relicforge.core.rune.works.WritScene.cells(ore[0]);
            assertEquals(12, sorted.size(), "the sorter's twelve glyphs: " + ore[0]);
            for (var c : sorted) {
                var spot = new com.jams.relicforge.core.rune.works.WritLattice.Spot(Math.floorDiv(c.col(), 2), Math.floorDiv(c.row(), 2));
                var at = com.jams.relicforge.core.rune.works.WritLattice.cell(key, com.jams.relicforge.core.rune.works.Side.NORTH, spot);
                assertTrue(wheel.contains(at), "cell " + c.col() + "," + c.row() + " lies on the wheel, not " + at);
                assertTrue(at.y() > 1, "and above the ports' row");
            }
            assertTrue(ore[1].contains("1:-2:") && ore[1].contains("relicforge:grit") && ore[1].contains("gave"), "ore turns right and gives grit: " + ore[1]);
            // rf798: the counter's writ lies on the same wheel; two stacks waiting End, five turn right at Over and leave as grit.
            String[] few = com.jams.relicforge.core.guide.demo.AwlDemo.writ("counter", true), many = com.jams.relicforge.core.guide.demo.AwlDemo.writ("counter_many", true);
            var counted = com.jams.relicforge.core.rune.works.WritScene.cells(few[0]);
            assertEquals(10, counted.size(), "the counter's ten glyphs: " + few[0]);
            for (var c : counted) {
                double[] mid = c.centre();
                var spot = com.jams.relicforge.core.rune.works.WritLattice.spot(mid[0], mid[1]);
                var on = com.jams.relicforge.core.rune.works.WritLattice.cell(new com.jams.relicforge.core.rune.works.Cell(4, 4, 5), com.jams.relicforge.core.rune.works.Side.NORTH, spot);
                assertTrue(wheel.contains(on), "counter cell " + c.col() + "," + c.row() + " is on the wheel");
            }
            assertFalse(few[1].contains("relicforge:grit") || few[1].contains("iron_ingot"), "two stacks: nothing crushed: " + few[1]);
            assertTrue(many[1].contains("relicforge:grit"), "five stacks: grit: " + many[1]);
            assertEquals("", com.jams.relicforge.core.guide.demo.AwlDemo.writ("counter", false)[1]);
            // rf801: the memory, signal and coil writs lie on the wheel too, and run as their scenes say.
            int[] over = com.jams.relicforge.core.guide.demo.AwlDemo.OVER_WHEEL;
            var topBlock = new com.jams.relicforge.core.rune.works.Cell(over[0], over[1] - 1, over[2]);
            assertTrue(wheel.contains(topBlock), "the lamp and the lever stand on the wheel's top block");
            for (String name : List.of("memory_3", "signal_on", "coil")) {
                String[] w = com.jams.relicforge.core.guide.demo.AwlDemo.writ(name, true);
                boolean top = false;
                for (var c : com.jams.relicforge.core.rune.works.WritScene.cells(w[0])) {
                    double[] mid = c.centre();
                    var on = com.jams.relicforge.core.rune.works.WritLattice.cell(key, com.jams.relicforge.core.rune.works.Side.NORTH,
                            com.jams.relicforge.core.rune.works.WritLattice.spot(mid[0], mid[1]));
                    assertTrue(wheel.contains(on), name + " cell " + c.col() + "," + c.row() + " is on the wheel");
                    assertTrue(c.mark() != com.jams.relicforge.core.rune.works.Writs.DARK, name + " cell " + c.col() + "," + c.row() + " is a glyph the frame reads");
                    // Ring (1,-5) and the Signal mark (0,-5) are cut on the top block, under the lamp and the lever.
                    if (c.row() == -5 && c.col() == (name.equals("memory_3") ? 1 : 0)) top = on.equals(topBlock);
                }
                if (!name.equals("coil")) assertTrue(top, name + ": the cell the lamp or lever serves is on the top block");
            }
            String[] m1 = com.jams.relicforge.core.guide.demo.AwlDemo.writ("memory_1", true), m2 = com.jams.relicforge.core.guide.demo.AwlDemo.writ("memory_2", true),
                    m3 = com.jams.relicforge.core.guide.demo.AwlDemo.writ("memory_3", true);
            assertFalse(m1[1].contains("rang") || m2[1].contains("rang"), "runs one and two don't ring: " + m2[1]);
            assertTrue(m3[1].contains("1:-5:") && m3[1].contains("rang") && m3[1].contains("ended"), "the third run rings and ends: " + m3[1]);
            assertTrue(m1[1].contains("ended") && m2[1].contains("ended"), "and the others end: " + m1[1]);
            String[] off = com.jams.relicforge.core.guide.demo.AwlDemo.writ("signal", true), on = com.jams.relicforge.core.guide.demo.AwlDemo.writ("signal_on", true);
            assertTrue(off[1].contains("ended") && !off[1].contains("took"), "lever off: the quill Ends, nothing taken: " + off[1]);
            assertTrue(on[1].contains("relicforge:grit") && on[1].contains("gave") && on[1].contains("ended"), "lever on: grit given: " + on[1]);
            String[] coil = com.jams.relicforge.core.guide.demo.AwlDemo.writ("coil", true);
            assertEquals(2, coil[1].split("pressed", -1).length - 1, "the coil Presses twice: " + coil[1]);
            assertTrue(!coil[1].contains("burst") && coil[1].contains("worked") && coil[1].contains("gave") && coil[1].contains("ended"), "and Deed III works: " + coil[1]);
            String[] stone = com.jams.relicforge.core.guide.demo.AwlDemo.writ("sorter_stone", true);
            assertTrue(!stone[1].contains("1:-2:") && stone[1].contains("0:-3:") && stone[1].contains("gave"), "stone runs straight on: " + stone[1]);
            String[] cutOnly = com.jams.relicforge.core.guide.demo.AwlDemo.writ("sorter", false);
            assertTrue(com.jams.relicforge.core.rune.works.WritScene.cells(cutOnly[0]).stream().noneMatch(c -> c.mark() == com.jams.relicforge.core.rune.works.Writs.LIT));
            assertTrue(wrong[1].contains(":tier:") && wrong[1].contains("worked") == false, "the frame couldn't read Hush, so nothing was worked: " + wrong[1]);
        } finally {
            com.jams.relicforge.core.guide.visual.WritDemo.source(com.jams.relicforge.core.rune.RuneBook::new, () -> com.jams.relicforge.core.rune.works.WritBook.EMPTY);
        }
    }

    /**
     * rf792: the joining scenes' runes are the shipped ones, each groove run joins face to face as the game joins grooves
     * (Grooves.link over the scene's own blocks and plate), and the Kiln is one the game would form.
     */
    @Test
    void grooveRunsJoinAsTheGameJoinsThem() throws Exception {
        for (String[] r : com.jams.relicforge.core.guide.demo.AwlDemo.GROOVES) {
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + r[0] + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), r[1], r[0] + "'s shape");
        }
        for (int i = 0; i < com.jams.relicforge.core.guide.demo.AwlDemo.GROOVES.length; i++)
            assertTrue(com.jams.relicforge.core.rune.Slate.fits(com.jams.relicforge.core.guide.demo.AwlDemo.groove(i)));
        check(com.jams.relicforge.core.guide.demo.AwlDemo.channels(), com.jams.relicforge.core.guide.demo.AwlDemo.CHANNEL_RUN);
        BuildDemo conduits = com.jams.relicforge.core.guide.demo.AwlDemo.conduits();
        check(conduits, com.jams.relicforge.core.guide.demo.AwlDemo.CONDUIT_RUN);
        var t = terrain(conduits);
        var kiln = com.jams.relicforge.core.rune.works.Shapes.find(com.jams.relicforge.core.rune.works.ModuleKind.KILN, t,
                new com.jams.relicforge.core.rune.works.Cell(4, 2, 4), com.jams.relicforge.core.rune.works.Side.WEST);
        assertTrue(kiln.ok(), "the Kiln forms");
        var wheel = com.jams.relicforge.core.rune.works.Shapes.find(com.jams.relicforge.core.rune.works.ModuleKind.CRUSH, t,
                new com.jams.relicforge.core.rune.works.Cell(1, 2, 3), com.jams.relicforge.core.rune.works.Side.NORTH);
        assertTrue(wheel.ok(), "the wheel forms");
        // The run's ends are on the modules' own blocks.
        int[] first = com.jams.relicforge.core.guide.demo.AwlDemo.CONDUIT_RUN[0], last = com.jams.relicforge.core.guide.demo.AwlDemo.CONDUIT_RUN[com.jams.relicforge.core.guide.demo.AwlDemo.CONDUIT_RUN.length - 1];
        assertTrue(kiln.blocks().contains(new com.jams.relicforge.core.rune.works.Cell(first[0], first[1], first[2])), "the run starts on the Kiln");
        assertTrue(wheel.blocks().contains(new com.jams.relicforge.core.rune.works.Cell(last[0], last[1], last[2])), "the run ends on the wheel");
    }

    /**
     * rf794: the port scenes carve the shipped Gather, Filter and Overflow runes (the twists on dots the Intake leaves
     * free), and the Filter scene's channel network joins where it says, as the game joins grooves.
     */
    @Test
    void portScenesCarveTheShippedRunesAndJoin() throws Exception {
        for (String[] r : com.jams.relicforge.core.guide.demo.AwlDemo.PORT_RUNES) {
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + r[0] + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), r[1], r[0] + "'s shape");
            var port = com.jams.relicforge.core.guide.demo.AwlDemo.rune(1);
            var twist = com.jams.relicforge.core.guide.demo.AwlDemo.beside(r[1], port);
            assertTrue(com.jams.relicforge.core.rune.Slate.fits(twist), r[0] + " fits the slate");
            assertTrue(twist.points().stream().noneMatch(port.points()::contains), r[0] + " keeps clear of the Intake");
        }
        BuildDemo d = com.jams.relicforge.core.guide.demo.AwlDemo.filter();
        var t = terrain(d);
        int[][] net = com.jams.relicforge.core.guide.demo.AwlDemo.FILTER_NET;
        java.util.Set<com.jams.relicforge.core.rune.works.Cell.Face> carved = new java.util.HashSet<>();
        for (int[] f : net) carved.add(com.jams.relicforge.core.guide.demo.AwlDemo.face(f));
        for (int[] j : com.jams.relicforge.core.guide.demo.AwlDemo.FILTER_JOINS) {
            var a = com.jams.relicforge.core.guide.demo.AwlDemo.face(net[j[0]]);
            var b = com.jams.relicforge.core.guide.demo.AwlDemo.face(net[j[1]]);
            assertTrue(com.jams.relicforge.core.rune.works.Grooves.links(a, carved::contains, t).contains(b), "filter: " + a + " joins " + b);
        }
    }

    /** rf796: the Split and Cistern runes are the shipped ones, the Cistern and Mana Kiln form, and the run joins them. */
    @Test
    void storeScenesFormAsTheGameFormsThem() throws Exception {
        for (String[] r : com.jams.relicforge.core.guide.demo.AwlDemo.STORE_RUNES) {
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + r[0] + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), r[1], r[0] + "'s shape");
        }
        var split = com.jams.relicforge.core.guide.demo.AwlDemo.beside(com.jams.relicforge.core.guide.demo.AwlDemo.STORE_RUNES[0][1], com.jams.relicforge.core.guide.demo.AwlDemo.rune(2));
        assertTrue(com.jams.relicforge.core.rune.Slate.fits(split));
        assertTrue(split.points().stream().noneMatch(com.jams.relicforge.core.guide.demo.AwlDemo.rune(2).points()::contains), "Split keeps clear of the Outflow");
        BuildDemo d = com.jams.relicforge.core.guide.demo.AwlDemo.cistern();
        check(d, com.jams.relicforge.core.guide.demo.AwlDemo.CISTERN_RUN);
        var t = terrain(d);
        int[] k = com.jams.relicforge.core.guide.demo.AwlDemo.CISTERN_KEY;
        var cistern = com.jams.relicforge.core.rune.works.Shapes.find(com.jams.relicforge.core.rune.works.ModuleKind.CISTERN, t,
                new com.jams.relicforge.core.rune.works.Cell(k[0], k[1], k[2]), com.jams.relicforge.core.rune.works.Side.NORTH);
        assertTrue(cistern.ok(), "the Cistern forms");
        assertEquals(2, cistern.size(), "two blocks of hollow");
        var kiln = com.jams.relicforge.core.rune.works.Shapes.find(com.jams.relicforge.core.rune.works.ModuleKind.KILN, t,
                new com.jams.relicforge.core.rune.works.Cell(4, 2, 4), com.jams.relicforge.core.rune.works.Side.WEST);
        assertTrue(kiln.ok(), "the Mana Kiln forms");
        int[][] run = com.jams.relicforge.core.guide.demo.AwlDemo.CISTERN_RUN;
        assertTrue(kiln.blocks().contains(new com.jams.relicforge.core.rune.works.Cell(run[0][0], run[0][1], run[0][2])), "the run starts on the Mana Kiln");
        int[] last = run[run.length - 1];
        assertTrue(cistern.blocks().contains(new com.jams.relicforge.core.rune.works.Cell(last[0], last[1], last[2])), "the run ends on the Cistern");
    }

    private static void check(BuildDemo d, int[][] run) {
        var t = terrain(d);
        java.util.Set<com.jams.relicforge.core.rune.works.Cell.Face> carved = new java.util.HashSet<>();
        for (int[] f : run) carved.add(com.jams.relicforge.core.guide.demo.AwlDemo.face(f));
        for (int i = 0; i + 1 < run.length; i++) {
            var a = com.jams.relicforge.core.guide.demo.AwlDemo.face(run[i]);
            var b = com.jams.relicforge.core.guide.demo.AwlDemo.face(run[i + 1]);
            assertTrue(com.jams.relicforge.core.rune.works.Grooves.links(a, carved::contains, t).contains(b), d.id() + ": " + a + " joins " + b);
        }
    }

    /** The scene's blocks and plate as the works see them: stone bricks and the plate's stone are frame, barrels solid. */
    private static com.jams.relicforge.core.rune.works.Terrain terrain(BuildDemo d) {
        Map<String, String> at = new java.util.HashMap<>();
        for (BuildDemo.Block b : d.blocks()) at.put(b.x() + "," + b.y() + "," + b.z(), b.id());
        return new com.jams.relicforge.core.rune.works.Terrain() {
            public Kind kind(com.jams.relicforge.core.rune.works.Cell c) {
                if (c.y() == 0 && c.x() >= 0 && c.z() >= 0 && c.x() < d.plate() && c.z() < d.plate()) return Kind.FRAME;
                String id = at.get(c.x() + "," + c.y() + "," + c.z());
                if (id == null) return Kind.AIR;
                return id.equals("minecraft:stone_bricks") ? Kind.FRAME : Kind.SOLID;
            }

            public int tier(com.jams.relicforge.core.rune.works.Cell c) {
                return kind(c) == Kind.FRAME ? 0 : -1;
            }
        };
    }
}
