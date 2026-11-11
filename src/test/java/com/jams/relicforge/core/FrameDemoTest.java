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
    /** The scene's blocks as the works see them (as rune.WorksTerrain reads the real ones). */
    private static Terrain terrain(BuildDemo d) {
        Map<Cell, String> at = new HashMap<>();
        for (BuildDemo.Block b : d.blocks()) at.put(new Cell(b.x(), b.y(), b.z()), b.id());
        return new Terrain() {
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
                return "minecraft:stone_bricks".equals(id) ? 0 : "minecraft:deepslate_bricks".equals(id) ? 1 : "minecraft:obsidian".equals(id) ? 2 : -1;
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
            assertEquals("frame_" + m.id(), d.id());
            assertEquals(m.topic(), d.tag());
        }
    }
}
