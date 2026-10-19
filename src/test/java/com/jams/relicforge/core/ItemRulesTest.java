package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf220: steal, transmute, enchant, repair and give. */
class ItemRulesTest {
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
}
