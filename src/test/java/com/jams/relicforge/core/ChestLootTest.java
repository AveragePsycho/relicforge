package com.jams.relicforge.core;

import com.jams.relicforge.core.drop.ChestLoot;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ChestLootTest {
    private static final String OVERWORLD = "minecraft:overworld";

    private static ChestLoot shipped() throws IOException {
        String text = Files.readString(Path.of("src/main/resources/data/relicforge/relicforge_chest_loot/default.json"));
        ChestLoot c = ChestLoot.load(List.of(new AbstractMap.SimpleEntry<>("default", text)));
        assertEquals(List.of(), c.errors());
        return c;
    }

    private static String tier(ChestLoot c, String table) {
        return tier(c, table, List.of(), OVERWORLD);
    }

    private static String tier(ChestLoot c, String table, List<String> structures, String dim) {
        return c.resolve(table, structures, t -> false, dim).map(r -> r.tier().id()).orElse("none");
    }

    @Test
    void patterns() {
        assertTrue(ChestLoot.matches("*:chests/*vault*", "mymod:chests/big/vault_room"));
        assertFalse(ChestLoot.matches("*:chests/*vault*", "mymod:entities/vault_guard"));
        assertTrue(ChestLoot.matches("betterdungeons:*", "betterdungeons:skeleton_dungeon/chests/common"));
        assertTrue(ChestLoot.matches("minecraft:chests/simple_dungeon", "minecraft:chests/simple_dungeon"));
        assertFalse(ChestLoot.matches("minecraft:chests/simple_dungeon", "minecraft:chests/simple_dungeon2"));
        assertFalse(ChestLoot.matches("a:*xx*xx", "a:xxx"), "parts may not overlap");
    }

    @Test
    void shippedTiersVanillaAndModdedChests() throws IOException {
        ChestLoot c = shipped();
        assertEquals("dungeon", tier(c, "minecraft:chests/simple_dungeon"));
        assertEquals("treasure", tier(c, "minecraft:chests/ancient_city"));
        assertEquals("common", tier(c, "minecraft:chests/ancient_city_ice_box"), "exact id beats everything");
        assertEquals("exclude", tier(c, "minecraft:chests/village/village_armorer"));
        assertEquals("exclude", tier(c, "relicforge:chests/anything"));
        // Other mods, by name.
        assertEquals("default", tier(c, "somemod:chests/ruin_chest"));
        assertEquals("dungeon", tier(c, "somemod:chests/sky_temple"));
        assertEquals("treasure", tier(c, "somemod:chests/sky_temple_treasure"), "treasure words beat place words");
        assertEquals("exclude", tier(c, "somemod:chests/village_dungeon"), "villages beat both");
        assertEquals("common", tier(c, "somemod:chests/camp_supply"));
        assertEquals("dungeon", tier(c, "betterdungeons:skeleton_dungeon/chests/common"), "namespaces outside chests/");
        assertEquals("none", tier(c, "somemod:blocks/ore"), "nothing outside chests/ unless named");
    }

    @Test
    void lootBagsAreNotChests() throws IOException {
        // Audit 2026-10-25 (P1): a modpack's loot bag or crate isn't a chest, by default or by the structure it's opened in.
        ChestLoot c = shipped();
        assertEquals("none", tier(c, "somemod:loot_bags/common_bag"));
        assertEquals("none", tier(c, "somemod:rewards/quest_crate", List.of("minecraft:end_city"), OVERWORLD));
        assertEquals("treasure", tier(c, "somemod:chests/odd_name", List.of("minecraft:end_city"), OVERWORLD));
        assertEquals("default", tier(c, "somemod:ruins/chests/loot"), "a chests/ folder deeper down is a chest");
    }

    @Test
    void structuresAndDimensionsLiftTiers() throws IOException {
        ChestLoot c = shipped();
        assertEquals("treasure", tier(c, "somemod:chests/odd_name", List.of("minecraft:end_city"), OVERWORLD));
        assertEquals("exclude", c.resolve("somemod:chests/tower", List.of("somemod:hamlet"),
                t -> t.equals("minecraft:village"), OVERWORLD).orElseThrow().tier().id());
        assertEquals("dungeon", tier(c, "somemod:chests/odd_name", List.of(), "minecraft:the_nether"), "default +1");
        assertEquals("dungeon", tier(c, "somemod:chests/camp_supply", List.of(), "minecraft:the_end"), "common +2");
        // rf396: the climb stops at dungeon, so fortress and bastion chests don't all roll Fabled; named treasure stays treasure.
        assertEquals("dungeon", tier(c, "minecraft:chests/bastion_other", List.of(), "minecraft:the_nether"));
        assertEquals("dungeon", tier(c, "minecraft:chests/nether_bridge", List.of(), "minecraft:the_nether"));
        assertEquals("treasure", tier(c, "minecraft:chests/bastion_treasure", List.of(), "minecraft:the_nether"));
        assertEquals("exclude", tier(c, "somemod:chests/village_x", List.of(), "minecraft:the_end"), "exclude never climbs");
    }

    @Test
    void affinityFromNamesAndUtilityFromRules() throws IOException {
        ChestLoot c = shipped();
        ChestLoot.Resolved r = c.resolve("somemod:chests/sunken_ship", List.of(), t -> false, OVERWORLD).orElseThrow();
        assertTrue(r.affinity().contains("element:water"));
        assertTrue(c.resolve("minecraft:chests/nether_bridge", List.of(), t -> false, "minecraft:the_nether")
                .orElseThrow().affinity().contains("element:fire"));
        ChestLoot.Resolved cart = c.resolve("minecraft:chests/village/village_cartographer", List.of(), t -> false, OVERWORLD).orElseThrow();
        assertEquals(List.of("compass"), cart.utility());
        assertTrue(ChestLoot.roll(cart.tier(), new SeededRandom(1), 10).isEmpty(), "an excluded chest rolls no relics");
        assertEquals(List.of("key", "lantern"),
                c.resolve("somemod:chests/deep_dungeon", List.of(), t -> false, OVERWORLD).orElseThrow().utility());
        // Abyss step 3: the Rebreather in drowned chests.
        for (String t : List.of("minecraft:chests/underwater_ruin_small", "minecraft:chests/buried_treasure", "minecraft:chests/shipwreck_treasure")) {
            assertEquals(List.of("rebreather"), c.resolve(t, List.of(), x -> false, OVERWORLD).orElseThrow().utility(), t);
        }
        assertEquals("dungeon", c.resolve("minecraft:chests/buried_treasure", List.of(), x -> false, OVERWORLD).orElseThrow().tier().id());
    }

    @Test
    void oddsMatchTheAnswersAndNoMythic() throws IOException {
        ChestLoot c = shipped();
        int n = 200_000;
        Map<String, double[]> rates = Map.of("dungeon", new double[]{1 / 14.0, 1 / 10.0}, "treasure", new double[]{1 / 8.0, 1 / 4.0});
        for (var e : rates.entrySet()) {
            ChestLoot.Tier t = c.tiers().get(e.getKey());
            SeededRandom rng = new SeededRandom(42);
            int hits = 0;
            Map<Rarity, Integer> seen = new EnumMap<>(Rarity.class);
            for (int i = 0; i < n; i++) {
                Optional<ChestLoot.Roll> r = ChestLoot.roll(t, rng, 1);
                if (r.isPresent() && r.get().kind() != ChestLoot.Kind.SHARD) {
                    hits++;
                    seen.merge(r.get().rarity(), 1, Integer::sum);
                }
            }
            double rate = hits / (double) n;
            assertTrue(rate > e.getValue()[0] && rate < e.getValue()[1], e.getKey() + " relic/artifact rate " + rate);
            assertFalse(seen.containsKey(Rarity.MYTHIC));
            if (e.getKey().equals("dungeon")) assertFalse(seen.containsKey(Rarity.FABLED), "Fabled only in treasure");
            else assertTrue(seen.getOrDefault(Rarity.FABLED, 0) < hits * 0.12, "Fabled stays rare");
        }
        // rf396: shards stop at Rare, even from treasure chests.
        SeededRandom shardRng = new SeededRandom(7);
        for (int i = 0; i < 50_000; i++) {
            ChestLoot.roll(c.tiers().get("treasure"), shardRng, 1).filter(r -> r.kind() == ChestLoot.Kind.SHARD)
                    .ifPresent(r -> assertFalse(r.rarity().atLeast(Rarity.FABLED), "a Fabled shard from a chest"));
        }
        ChestLoot.Tier off = c.tiers().get("treasure");
        assertTrue(ChestLoot.roll(off, new SeededRandom(3), 0).isEmpty(), "multiplier 0 turns it off");
    }

    @Test
    void mythicCannotBeAddedAndLaterFilesOverride() {
        ChestLoot c = ChestLoot.load(List.of(
                new AbstractMap.SimpleEntry<>("a", "{\"tiers\":{\"default\":{\"rank\":1,\"relic_chance\":0.5,\"rarities\":{\"mythic\":100}}}}"),
                new AbstractMap.SimpleEntry<>("b", "{\"tiers\":{\"x\":{\"rank\":2}},\"rules\":[{\"tier\":\"x\",\"match\":[\"*:chests/*\"]}]}")));
        assertEquals(List.of(), c.errors());
        assertTrue(c.tiers().get("default").rarities().isEmpty());
        assertTrue(ChestLoot.roll(c.tiers().get("default"), new SeededRandom(1), 1).isEmpty());
        assertEquals("x", c.resolve("m:chests/a", Set.of(), t -> false, OVERWORLD).orElseThrow().tier().id());
        ChestLoot bad = ChestLoot.load(List.of(new AbstractMap.SimpleEntry<>("c", "{\"rules\":[{\"tier\":\"nope\",\"match\":[\"nocolon\"]}]}")));
        assertFalse(bad.errors().isEmpty());
    }
}
