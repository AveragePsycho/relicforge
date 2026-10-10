package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf220: steal, transmute, enchant, repair and give. */
class ItemRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void transmuteTablesMatchIdsAndTags() {
        Map<String, String> table = ItemRules.into(EffectSpec.of("transmute", "into",
                Map.of("iron_ingot", "gold_ingot")));
        assertEquals("minecraft:gold_ingot", ItemRules.transmuted(table, "minecraft:iron_ingot", List.of()));
        assertNull(ItemRules.transmuted(table, "minecraft:copper_ingot", List.of()));
        Map<String, String> tagged = ItemRules.into(EffectSpec.of("transmute", "into", Map.of("#minecraft:logs", "minecraft:charcoal")));
        assertEquals("minecraft:charcoal", ItemRules.transmuted(tagged, "minecraft:oak_log", List.of("minecraft:logs", "minecraft:logs_that_burn")));
    }

    @Test
    void repairsAtLeastOnePointAndNeverPastWhole() {
        assertEquals(25, ItemRules.repaired(250, 100, 0.1));
        assertEquals(1, ItemRules.repaired(10, 5, 0.01), "at least a point");
        assertEquals(5, ItemRules.repaired(250, 5, 0.5), "never past whole");
        assertEquals(0, ItemRules.repaired(250, 0, 0.5), "nothing to mend");
        assertEquals(3, ItemRules.lentLevel(3, 2), "a lent enchantment never lowers what the item had");
        assertEquals(2, ItemRules.lentLevel(0, 2));
    }

    @Test
    void typosAndMisplacedTargetsAreRefused() {
        assertNull(problem(EffectSpec.of("steal", "mode", "pickpocket")));
        assertNotNull(problem(EffectSpec.of("steal", "mode", "mug")));
        assertNotNull(problem(EffectSpec.of("steal", "target", "self")), "you can't rob yourself");
        assertNull(problem(EffectSpec.of("transmute", "smelt", true)));
        assertNotNull(problem(EffectSpec.of("transmute")), "into or smelt");
        assertNotNull(problem(EffectSpec.of("transmute", "smelt", true, "into", Map.of("a", "b"))), "not both");
        assertNotNull(problem(EffectSpec.of("transmute", "into", Map.of("stone", "#minecraft:logs"))), "into an item, not a tag");
        assertNotNull(problem(EffectSpec.of("transmute", "smelt", true, "radius", 40)));
        assertNull(problem(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "level", 3, "target", "self")));
        assertNotNull(problem(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness")), "enchants are yours");
        assertNotNull(problem(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "level", 9, "target", "self")));
        assertNotNull(problem(EffectSpec.of("enchant", "level", 1, "target", "self")), "names the enchantment");
        assertNotNull(problem(EffectSpec.of("enchant", "enchantment", "minecraft:sharpness", "slot", "feet", "target", "self")));
        assertNull(problem(EffectSpec.of("repair", "share", 0.2, "slot", "armor", "target", "allies")));
        assertNotNull(problem(EffectSpec.of("repair", "share", 0.2)), "repair mends you or your allies");
        assertNotNull(problem(EffectSpec.of("repair", "share", 2, "target", "self")));
        assertNull(problem(EffectSpec.of("give", "item", "minecraft:torch", "count", 16, "target", "self")));
        assertNotNull(problem(EffectSpec.of("give", "item", "minecraft:torch", "count", 64, "target", "self")));
        assertTrue(Primitives.known("steal") && Primitives.known("transmute") && Primitives.known("enchant")
                && Primitives.known("repair") && Primitives.known("give"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackMotifReadsAndRoundTrips() {
        String json = """
                {"rules": [{"when": "kill", "do": [{"type": "transmute", "radius": 2,
                            "into": {"#minecraft:logs": "minecraft:charcoal", "minecraft:sand": "minecraft:glass"}}]}]}""";
        AxisEntry e = AxisJson.read(AxisType.MOTIF, "kiln", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.MOTIF, "kiln", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.rules(), back.rules());
        assertEquals(2, ItemRules.into(back.rules().get(0).actions().get(0)).size());
    }

    @Test
    void theNewEntriesAreValidAndRoll() {
        Set<String> payloads = Set.of("pickpocket", "snatch", "flame_imbue", "warding_weave", "mending_light", "quiver");
        Set<String> motifs = Set.of("crucible", "midas");
        for (String id : payloads) assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        for (String id : motifs) assertNull(AxisJson.problem(pool.require(AxisType.MOTIF, id)), id);
        Set<String> wanted = new HashSet<>(payloads);
        wanted.addAll(motifs);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 20000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.payloads());
                rolled.addAll(g.motifs());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
