package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.facsimile.Disguise.Form;
import com.jams.relicforge.core.facsimile.Surroundings;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DisguiseTest {

    /** A little voxel scene: anything not set is air, or {@code fill} below {@code fillTop}. */
    static final class Scene implements Surroundings {
        final Map<Long, String> blocks = new HashMap<>();
        String fill = "minecraft:air";
        int fillTop = Integer.MIN_VALUE;

        static long key(int x, int y, int z) {
            return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
        }

        Scene set(int x, int y, int z, String id) {
            blocks.put(key(x, y, z), id.contains(":") ? id : "minecraft:" + id);
            return this;
        }

        Scene box(int x0, int y0, int z0, int x1, int y1, int z1, String id) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, id);
            return this;
        }

        @Override
        public String block(int x, int y, int z) {
            String b = blocks.get(key(x, y, z));
            if (b != null) return b;
            return y <= fillTop ? fill : "minecraft:air";
        }

        @Override
        public boolean solid(int x, int y, int z) {
            String b = block(x, y, z);
            return !b.equals("minecraft:air") && !b.endsWith("_door") && !b.endsWith("_stairs");
        }

        @Override
        public boolean empty(int x, int y, int z) {
            return block(x, y, z).equals("minecraft:air");
        }

        @Override
        public boolean is(int x, int y, int z, String kind) {
            String b = block(x, y, z);
            return switch (kind) {
                case "stone" -> b.equals("minecraft:stone") || b.equals("minecraft:deepslate") || b.equals("minecraft:tuff");
                case "soil" -> b.equals("minecraft:grass_block") || b.equals("minecraft:dirt");
                case "log" -> b.endsWith("_log");
                case "leaves" -> b.endsWith("_leaves");
                case "door" -> b.endsWith("_door");
                case "stairs" -> b.endsWith("_stairs");
                case "station" -> b.equals("minecraft:crafting_table") || b.startsWith("minecraft:furnace");
                default -> false;
            };
        }

        @Override
        public boolean sky(int x, int y, int z) {
            for (int h = y + 1; h <= y + 24; h++) if (solid(x, h, z)) return false;
            return true;
        }
    }

    /** Deep rock with a tunnel running east-west and a one-block nook off its south side. */
    static Scene cave() {
        Scene s = new Scene();
        s.fill = "minecraft:deepslate";
        s.fillTop = 64;
        s.box(-8, 0, -1, 8, 2, 1, "air");
        s.set(2, 0, 2, "air");
        return s;
    }

    /** The Backrooms' open plan: carpet, a tiled ceiling 3 up, wallpapered pillars every four blocks. */
    static Scene openPlan() {
        Scene s = new Scene();
        s.box(-10, -1, -10, 10, -1, 10, "relicforge:damp_carpet");
        s.box(-10, 3, -10, 10, 3, 10, "relicforge:ceiling_tile");
        for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) if (x != 0 || z != 0) s.box(x, 0, z, x, 2, z, "relicforge:wallpaper");
        return s;
    }

    /** Grass under open sky, with birches about. */
    static Scene forest() {
        Scene s = new Scene();
        s.box(-12, -1, -12, 12, -1, 12, "grass_block");
        int[][] trees = {{-5, -4}, {4, -5}, {5, 4}, {-4, 5}, {-8, 0}};
        for (int[] t : trees) {
            s.box(t[0] - 2, 3, t[1] - 2, t[0] + 2, 4, t[1] + 2, "birch_leaves");
            s.box(t[0] - 1, 5, t[1] - 1, t[0] + 1, 5, t[1] + 1, "birch_leaves");
            s.box(t[0], 0, t[1], t[0], 4, t[1], "birch_log");
        }
        return s;
    }

    /** A spruce room (floor 0, ceiling 3) with a doorway in its north wall and stairs for seats. */
    static Scene room() {
        Scene s = new Scene();
        s.box(-4, -1, -4, 4, 3, 4, "spruce_planks");
        s.box(-3, 0, -3, 3, 2, 3, "air");
        s.box(0, 0, -4, 0, 1, -4, "air");
        s.box(-2, 0, -6, 2, 2, -5, "air");
        s.box(-2, -1, -6, 2, -1, -5, "spruce_planks");
        s.set(3, 0, 1, "spruce_stairs");
        return s;
    }

    static final List<Scene> SCENES = List.of(cave(), openPlan(), forest(), room());

    @Test
    void aNookInDeepslateBecomesDeepslateOre() {
        List<Disguise> all = Disguise.candidates(cave(), 1);
        Disguise vein = all.stream().filter(d -> d.form() == Form.ORE_VEIN).findFirst().orElseThrow();
        assertEquals(List.of(2, 0, 2), List.of(vein.x(), vein.y(), vein.z()), "the nook");
        assertEquals("north", vein.facing(), "faces out into the tunnel");
        assertEquals(Form.ORE_VEIN, all.stream().max(java.util.Comparator.comparingDouble(Disguise::score)).orElseThrow().form(),
                "the nook fits best");
        assertTrue(tally(cave()).getOrDefault(Form.ORE_VEIN, 0) >= 40, tally(cave()).toString());
        for (long seed = 0; seed < 64; seed++) {
            Disguise d = Disguise.pick(cave(), seed).orElseThrow();
            String ore = d.blocks().get(0).state();
            assertTrue(ore.endsWith("_ore"), ore);
            assertEquals(d.flaw() != Disguise.Flaw.MISMATCH, ore.startsWith("minecraft:deepslate_"), "ore in its own rock unless that's the flaw: " + ore);
        }
    }

    @Test
    void amongPillarsItBecomesAPillarOfTheirWallpaper() {
        Map<Form, Integer> n = tally(openPlan());
        assertTrue(n.getOrDefault(Form.PILLAR, 0) >= 60, "pillars among pillars: " + n);
        Disguise d = Disguise.pick(openPlan(), 5).orElseThrow();
        assertEquals(3, d.blocks().size(), "floor to ceiling");
        long wallpaper = d.blocks().stream().filter(b -> b.state().equals("relicforge:wallpaper")).count();
        assertTrue(wallpaper >= 2, "made of what the others are made of: " + d.blocks());
    }

    @Test
    void amongBirchesItBecomesABirch() {
        Map<Form, Integer> n = tally(forest());
        assertEquals(64, n.getOrDefault(Form.TREE, 0), "a tree among trees: " + n);
        for (long seed = 0; seed < 16; seed++) {
            Disguise d = Disguise.pick(forest(), seed).orElseThrow();
            assertTrue(d.blocks().get(0).state().startsWith("minecraft:birch_log"), d.blocks().get(0).state());
            assertTrue(d.blocks().stream().anyMatch(b -> b.state().startsWith("minecraft:birch_leaves")));
            assertTrue(d.body().stream().allMatch(b -> b.x() == 0 && b.z() == 0), "only the trunk is solid to the touch");
        }
    }

    @Test
    void inABuiltRoomItIsADoorOrASeatOfTheRoomsOwnWood() {
        List<Disguise> all = Disguise.candidates(room(), 3);
        Disguise door = all.stream().filter(d -> d.form() == Form.DOOR).findFirst().orElseThrow();
        assertEquals(List.of(0, 0, -4), List.of(door.x(), door.y(), door.z()), "the doorway");
        assertTrue(door.blocks().get(0).state().startsWith("minecraft:spruce_door["), door.blocks().get(0).state());
        Disguise chair = all.stream().filter(d -> d.form() == Form.CHAIR).findFirst().orElseThrow();
        assertTrue(chair.blocks().get(0).state().startsWith("minecraft:spruce_stairs["), chair.blocks().get(0).state());
        assertTrue(all.stream().noneMatch(d -> d.form() == Form.ORE_VEIN || d.form() == Form.TREE), "no ore in planks, no trees indoors");
        Map<Form, Integer> n = tally(room());
        assertTrue(n.getOrDefault(Form.DOOR, 0) + n.getOrDefault(Form.CHAIR, 0) + n.getOrDefault(Form.WALL, 0) >= 40, n.toString());
    }

    @Test
    void everyDisguiseStandsOnSomethingAndFitsInOpenSpace() {
        for (Scene s : SCENES) {
            for (long seed = 0; seed < 32; seed++) {
                for (Disguise d : Disguise.candidates(s, seed)) {
                    assertTrue(s.solid(d.x(), d.y() - 1, d.z()), "stands on something: " + d);
                    for (Disguise.Shown b : d.blocks()) {
                        assertTrue(s.empty(d.x() + b.x(), d.y() + b.y(), d.z() + b.z()), "only fills open space: " + d.form() + " " + b);
                    }
                    assertTrue(d.score() > 0);
                }
            }
        }
    }

    @Test
    void theSameSurroundingsAndSeedGiveTheSameDisguise() {
        for (Scene s : SCENES) {
            for (long seed = 0; seed < 16; seed++) {
                Optional<Disguise> a = Disguise.pick(s, seed), b = Disguise.pick(s, seed);
                assertEquals(a, b);
            }
        }
    }

    @Test
    void openSkyOverBareGroundHasNothingToBe() {
        Scene s = new Scene();
        s.box(-10, -1, -10, 10, -1, 10, "sand");
        assertTrue(Disguise.pick(s, 1).isEmpty());
    }

    @Test
    void camoTakesTheBlockItIsPressedAgainst() {
        assertEquals("minecraft:deepslate", Disguise.camo(cave()));
        assertEquals("minecraft:spruce_planks", Disguise.camo(room()));
    }

    @Test
    void onlyTheFormsAskedFor() {
        java.util.Set<Form> four = java.util.EnumSet.of(Form.ORE_VEIN, Form.DOOR, Form.PILLAR, Form.WALL);
        for (long seed = 0; seed < 32; seed++) {
            Disguise d = Disguise.pick(room(), seed, four, x -> true).orElseThrow();
            assertTrue(four.contains(d.form()), d.toString());
            assertTrue(Disguise.pick(forest(), seed, four, x -> true).isEmpty(), "no tree to be");
        }
        assertTrue(Disguise.pick(cave(), 1, four, d -> false).isEmpty(), "nothing it isn't allowed");
    }

    @Test
    void itKeepsAcrossJsonAndTurns() {
        Disguise door = Disguise.candidates(room(), 3).stream().filter(d -> d.form() == Form.DOOR).findFirst().orElseThrow();
        Disguise back = Disguise.fromJson(door.toJson()).orElseThrow();
        assertEquals(door.blocks(), back.blocks());
        assertEquals(door.flaw(), back.flaw());
        assertEquals(2, back.height());
        String other = door.facing().equals("north") ? "south" : "north";
        Disguise turned = door.facing(other);
        assertTrue(turned.blocks().stream().allMatch(b -> b.state().contains("facing=" + other)), turned.toString());
        assertTrue(Disguise.fromJson("nonsense").isEmpty());
    }

    @Test
    void aSeatTurnsAnyWayWithItsStairsAndABarrelFlipsOntoItsLid() {
        List<Disguise> all = Disguise.candidates(room(), 3);
        Disguise chair = all.stream().filter(d -> d.form() == Form.CHAIR).findFirst().orElseThrow();
        String back = chair.blocks().get(0).state().replaceAll(".*facing=(\\w+).*", "$1");
        assertNotEquals(chair.facing(), back, "a seat's stairs face its back");
        // Turned a quarter, the stairs turn a quarter too (they don't keep their old facing).
        String[] dirs = {"north", "east", "south", "west"};
        int at = List.of(dirs).indexOf(chair.facing());
        Disguise turned = chair.facing(dirs[(at + 1) % 4]);
        String turnedBack = turned.blocks().get(0).state().replaceAll(".*facing=(\\w+).*", "$1");
        assertEquals(dirs[(List.of(dirs).indexOf(back) + 1) % 4], turnedBack, turned.toString());
        // A seat turns to face you any way; a door only along its doorway.
        assertEquals("east", chair.towards(5, 1));
        assertEquals("north", chair.towards(0.5, -3));
        Disguise door = all.stream().filter(d -> d.form() == Form.DOOR).findFirst().orElseThrow();
        boolean alongZ = door.facing().equals("north") || door.facing().equals("south");
        String d = door.towards(5, 1);
        assertEquals(alongZ, d.equals("north") || d.equals("south"), d);
        for (long seed = 0; seed < 64; seed++) {
            for (Disguise b : Disguise.candidates(room(), seed)) {
                if (b.form() != Form.STORAGE) continue;
                assertNotEquals(Disguise.Flaw.TURNS, b.flaw(), "a barrel has no front to turn");
                assertEquals(b.flaw() == Disguise.Flaw.FLIPPED, b.blocks().get(0).state().contains("facing=down"), b.toString());
            }
        }
    }

    static Map<Form, Integer> tally(Scene s) {
        Map<Form, Integer> n = new EnumMap<>(Form.class);
        for (long seed = 0; seed < 64; seed++) Disguise.pick(s, seed).ifPresent(d -> n.merge(d.form(), 1, Integer::sum));
        return n;
    }

    @Test
    void itOnlyPassesForAWorkstationWhereItSawOne() {
        for (Scene sc : SCENES) {
            assertTrue(Disguise.candidates(sc, 4).stream().noneMatch(d -> d.form() == Form.WORKSTATION), "none seen, none made up");
        }
        Scene r = room();
        r.set(-3, 0, 0, "furnace[facing=east,lit=true]");
        List<Disguise> st = Disguise.candidates(r, 4).stream().filter(d -> d.form() == Form.WORKSTATION).toList();
        assertFalse(st.isEmpty(), "a furnace by the wall: it can be another");
        for (Disguise d : st) {
            String state = d.blocks().get(0).state();
            assertTrue(state.startsWith("minecraft:furnace") || state.startsWith("minecraft:crafting_table"), state);
            assertFalse(state.contains("lit=true"), "never lit: " + state);
            if (state.contains("facing=")) assertTrue(state.contains("facing=" + d.facing()), "faces the room: " + state);
        }
    }
}
