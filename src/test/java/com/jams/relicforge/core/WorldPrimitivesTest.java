package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.BlockShapes;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf204: summon, set_block, attribute, teleport and recall. */
class WorldPrimitivesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static Set<String> keys(List<int[]> offsets) {
        Set<String> out = new HashSet<>();
        for (int[] o : offsets) out.add(o[0] + "," + o[1] + "," + o[2]);
        return out;
    }

    @Test
    void wallsStandAcrossTheAim() {
        // Aiming north (-z): the wall runs east-west, 5 wide, 3 tall, centred.
        List<int[]> wall = BlockShapes.offsets("wall", 2, 5, 3, 0, -1);
        assertEquals(15, wall.size());
        for (int[] o : wall) {
            assertEquals(0, o[2], "a wall across a northward aim has no depth");
            assertTrue(Math.abs(o[0]) <= 2 && o[1] >= 0 && o[1] < 3);
        }
        assertArrayEquals(new int[]{0, 0, 0}, wall.get(0), "the middle comes first");
        // Aimed on the diagonal, the wall stays closed: every step touches the last on an edge or a corner.
        List<int[]> diagonal = BlockShapes.offsets("wall", 2, 7, 1, 1, 1);
        for (int[] a : diagonal) {
            boolean touches = diagonal.stream().anyMatch(b -> b != a && Math.abs(a[0] - b[0]) <= 1 && Math.abs(a[2] - b[2]) <= 1);
            assertTrue(touches);
        }
    }

    @Test
    void ringsDomesFloorsAndPillars() {
        Set<String> ring = keys(BlockShapes.offsets("ring", 2, 1, 1, 0, 1));
        assertFalse(ring.contains("0,0,0"), "a ring leaves its middle open (that's where the cage holds you)");
        assertTrue(ring.contains("2,0,0") && ring.contains("-2,0,0") && ring.contains("0,0,2") && ring.contains("0,0,-2"));

        Set<String> dome = keys(BlockShapes.offsets("dome", 3, 1, 1, 0, 1));
        assertTrue(dome.contains("0,3,0"), "a dome has a roof");
        assertFalse(dome.contains("0,0,0") || dome.contains("0,1,0"), "and a hollow inside");

        List<int[]> floor = BlockShapes.offsets("floor", 3, 1, 1, 0, 1);
        assertArrayEquals(new int[]{0, 0, 0}, floor.get(0), "floors grow from the middle out");
        assertTrue(floor.stream().allMatch(o -> o[1] == 0));
        assertTrue(BlockShapes.follows("floor") && !BlockShapes.follows("wall"));

        assertEquals(4, BlockShapes.offsets("pillar", 1, 1, 4, 0, 1).size());
        assertEquals(1, BlockShapes.offsets("spot", 9, 9, 9, 0, 1).size());
    }

    @Test
    void shapesAreCapped() {
        assertTrue(BlockShapes.offsets("dome", 99, 1, 1, 0, 1).size() <= BlockShapes.MAX_BLOCKS);
        assertTrue(BlockShapes.offsets("wall", 1, 99, 99, 0, 1).size() <= BlockShapes.MAX_WIDTH * BlockShapes.MAX_HEIGHT);
    }

    @Test
    void typosInTheWorldPrimitivesAreRefused() {
        assertNull(problem(EffectSpec.of("summon", "entity", "minecraft:wolf", "count", 2)));
        assertNotNull(problem(EffectSpec.of("summon")), "summon names what it calls");
        assertNotNull(problem(EffectSpec.of("summon", "entity", "minecraft:falling_block")), "summoned things never leave items");
        assertNotNull(problem(EffectSpec.of("summon", "entity", "minecraft:chest_boat")));
        assertNull(problem(EffectSpec.of("summon", "entity", "minecraft:lightning_bolt")));
        assertNull(problem(EffectSpec.of("set_block", "block", "minecraft:packed_ice", "shape", "floor", "replace", List.of("water", "#minecraft:leaves"))));
        assertNull(problem(EffectSpec.of("set_block")), "the relic's own stone, one block, into air");
        assertNotNull(problem(EffectSpec.of("set_block", "shape", "pyramid")));
        assertNotNull(problem(EffectSpec.of("set_block", "block", "Stone")));
        assertNotNull(problem(EffectSpec.of("set_block", "replace", "Grass Block")));
        assertNull(problem(EffectSpec.of("attribute", "attribute", "forge:entity_reach", "amount", 2)));
        assertNotNull(problem(EffectSpec.of("attribute", "amount", 2)));
        assertNotNull(problem(EffectSpec.of("attribute", "attribute", "minecraft:generic.armor", "operation", "divide")));
        assertNull(problem(EffectSpec.of("teleport", "to", "behind")));
        assertNotNull(problem(EffectSpec.of("teleport", "to", "home")));
        assertTrue(Primitives.known("summon") && Primitives.known("set_block") && Primitives.known("attribute")
                && Primitives.known("teleport") && Primitives.known("recall"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"weight": 3, "effects": [
                  {"type": "set_block", "block": "minecraft:obsidian", "shape": "floor", "radius": 2, "replace": ["lava"], "seconds": 20,
                   "target": "point"},
                  {"type": "summon", "entity": "minecraft:iron_golem", "seconds": 30, "taunt": true, "target": "self"}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "lavawalker", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "lavawalker", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
        assertEquals(List.of("lava"), back.effects().get(0).params().get("replace"));
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("call_the_pack", "thunderhead", "stone_cage", "rimewalk", "ironhide", "enfeeble", "far_grasp",
                "lightfoot", "shadow_step", "homeward");
        for (String id : wanted) assertNull(AxisJson.problem(pool.get(AxisType.PAYLOAD, id).orElseThrow(() -> new AssertionError(id))), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 8000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE)) rolled.addAll(gen.generate(r, seed, Set.of()).payloads());
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
