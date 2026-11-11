package com.jams.relicforge.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.jams.relicforge.core.guide.demo.BuildDemo;
import com.jams.relicforge.core.guide.demo.FrameDemo;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf800: every machine-frame Ponder scene carves the shipped rune on a frame the works core would form, facing the camera. */
class FrameDemoTest {
    @org.junit.jupiter.api.BeforeAll
    static void load() throws Exception {
        PonderInspectTest.load();
    }

    @org.junit.jupiter.api.AfterAll
    static void reset() {
        PonderInspectTest.reset();
    }

    private static Terrain terrain(BuildDemo d) {
        return FrameDemo.terrain(d.blocks());
    }

    @Test
    void everyFrameSceneFormsAndFacesTheCamera() throws Exception {
        Map<String, String> lang = new Gson().fromJson(Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json")),
                new TypeToken<Map<String, String>>() {}.getType());
        assertEquals(FrameDemo.MACHINES.size(), FrameDemo.all().size());
        for (int i = 0; i < FrameDemo.MACHINES.size(); i++) {
            FrameDemo.Machine m = FrameDemo.MACHINES.get(i);
            BuildDemo d = FrameDemo.all().get(i);
            Map<String, Object> data = new Gson().fromJson(Files.readString(Path.of("src/main/resources/data/relicforge/relicforge/rune/" + m.id() + ".json")),
                    new TypeToken<Map<String, Object>>() {}.getType());
            assertEquals(data.get("shape"), m.shape(), m.id() + "'s shape");
            FrameDemo.Set set = FrameDemo.set(m.kind());
            assertTrue(set.face() == Side.NORTH || set.face() == Side.WEST || set.face() == Side.UP, m.id() + "'s keystone faces the camera: " + set.face());
            var shape = Shapes.find(m.kind(), terrain(d), new Cell(set.key()[0], set.key()[1], set.key()[2]), set.face());
            assertTrue(shape.ok(), m.id() + " forms: " + shape.problem());
            for (BuildDemo.Block b : d.blocks())
                assertTrue(b.x() >= 0 && b.z() >= 0 && b.x() < d.plate() && b.z() < d.plate() && b.y() >= 1, m.id() + " stands on its plate");
            for (String line : new String[] {"title", "shape", "does"})
                assertTrue(lang.containsKey("guide.relicforge.demo.machine.frame." + m.id() + "." + line), m.id() + "." + line);
            // rf802: its writ is cut on its own wall (with room added where the frame is one block) and runs clean.
            java.util.List<String> roles = com.jams.relicforge.core.guide.visual.QuillDemo.frameRoles(m.kind());
            boolean writes = d.steps().stream().anyMatch(s -> s instanceof BuildDemo.Writ);
            assertEquals(roles != null, writes, m.id() + " cuts a writ");
            if (roles != null) {
                String[] cut = FrameDemo.writ(m.kind(), false), ran = FrameDemo.writ(m.kind(), true);
                assertNotNull(ran, m.id() + " has a writ");
                var wall = com.jams.relicforge.core.rune.works.WritLattice.wall(terrain(d), new Cell(set.key()[0], set.key()[1], set.key()[2]), set.face(), shape.blocks());
                var cells = com.jams.relicforge.core.rune.works.WritScene.cells(ran[0]);
                assertTrue(cells.size() > roles.size() - 1, m.id() + "'s glyphs: " + ran[0]);
                for (var c : cells) {
                    assertTrue(wall.contains(new com.jams.relicforge.core.rune.works.WritLattice.Spot(Math.floorDiv(c.col(), 2), Math.floorDiv(c.row(), 2))), m.id() + " cell " + c.col() + "," + c.row() + " is on its wall");
                    assertEquals(com.jams.relicforge.core.rune.works.Writs.LIT, c.mark(), m.id() + " cell " + c.col() + "," + c.row() + " is read");
                }
                assertEquals("", cut[1], m.id() + ": no path before it runs");
                String last = roles.get(roles.size() - 1).equals("end") && ran[1].contains("ended") ? "ended" : roles.contains("give") ? "gave" : "worked";
                assertTrue(ran[1].contains(last) && !ran[1].contains(":tier:") && !ran[1].contains("empty_hand"), m.id() + " runs: " + ran[1]);
                assertTrue(set.room().size() <= 1, m.id() + " needs at most one block of room");
            }
            assertEquals("frame_" + m.id(), d.id());
            assertEquals(m.topic(), d.tag());
        }
    }
}
