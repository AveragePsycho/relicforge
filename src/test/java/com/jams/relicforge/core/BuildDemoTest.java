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
        assertEquals(StationViewer.STATIONS.size() + 2, all.size(), "a scene per station, the foundry and the kiln stones");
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
        assertTrue(lang.containsKey("relicforge.ponder.tag.runic_awling"));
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
        for (BuildDemo d : com.jams.relicforge.core.guide.demo.AwlDemo.all()) {
            ids.add(d.id());
            assertEquals("runic_awling", d.tag());
            assertTrue(d.steps().stream().anyMatch(s -> s instanceof BuildDemo.Carve), d.id() + " carves");
        }
        assertEquals(List.of("awl_carve", "awl_array", "awl_machine", "awl_writ_wrong"), ids);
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
            assertTrue(wrong[1].contains(":tier:") && wrong[1].contains("worked") == false, "the frame couldn't read Hush, so nothing was worked: " + wrong[1]);
        } finally {
            com.jams.relicforge.core.guide.visual.WritDemo.source(com.jams.relicforge.core.rune.RuneBook::new, () -> com.jams.relicforge.core.rune.works.WritBook.EMPTY);
        }
    }
}
