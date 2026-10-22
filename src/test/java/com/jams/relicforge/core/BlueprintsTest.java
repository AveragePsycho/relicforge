package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.drop.ChestLoot;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Blueprints;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BlueprintsTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();

    @Test
    void anvilOptionsRoundTrip() {
        String o = Blueprints.option(ArtifactKind.CHESTPLATE, "heavy_warplate");
        assertEquals("chestplate/heavy_warplate", o);
        assertEquals("chestplate", Blueprints.kind(o));
        assertEquals("heavy_warplate", Blueprints.base(o));
        assertEquals("blade", Blueprints.kind("blade"));
        assertEquals("", Blueprints.base("blade"));
        assertEquals("", Blueprints.base(""));
    }

    /** Only gear bases of kinds with a choice to make: no utility pieces, no kind with one base. */
    @Test
    void drawableBasesAreChoices() {
        List<ArtifactBase> all = Blueprints.drawable(POOL, null);
        assertFalse(all.isEmpty());
        for (ArtifactBase b : all) {
            assertNotEquals(ArtifactCategory.UTILITY, b.kind().category, b.id());
            assertTrue(POOL.bases(b.kind()).size() > 1, b.id());
        }
        assertTrue(all.stream().anyMatch(b -> b.id().equals("heavy_warplate")));
        assertTrue(Blueprints.drawable(POOL, ArtifactCategory.ARMOR).stream().allMatch(b -> b.kind().category == ArtifactCategory.ARMOR));
        Set<String> drawn = new HashSet<>();
        SeededRandom rng = new SeededRandom(5);
        for (int i = 0; i < 2000; i++) drawn.add(Blueprints.draw(POOL, ArtifactCategory.ARMOR, rng).id());
        assertEquals(Blueprints.drawable(POOL, ArtifactCategory.ARMOR).size(), drawn.size(), "every armour base can be found");
    }

    /** A blueprint picks the base and nothing else: same rank, same affix slots as the work the table was shown. */
    @Test
    void aBlueprintChoosesTheBaseNotTheRank() {
        ArtifactGenerator gen = new ArtifactGenerator(POOL);
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 40; seed++) {
                ArtifactGenerator.Request req = ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).material("iron")
                        .kind(ArtifactKind.CHESTPLATE);
                ArtifactGenome plain = gen.generate(seed, req).orElseThrow();
                ArtifactGenome drawn = gen.generate(seed, req.base("heavy_warplate")).orElseThrow();
                assertEquals("heavy_warplate", drawn.base());
                assertEquals(plain.rarity(), drawn.rarity());
                assertEquals(plain.affixes(), drawn.affixes());
            }
        }
        ArtifactBase warplate = POOL.base("heavy_warplate").orElseThrow();
        assertTrue(Blueprints.fits(warplate, ArtifactKind.CHESTPLATE, Rarity.COMMON));
        assertFalse(Blueprints.fits(warplate, ArtifactKind.HELMET, Rarity.MYTHIC));
    }

    /** Chests: any tier now and then, the smiths' own chests of their trade, and none from an excluded village chest. */
    @Test
    void chestsHoldBlueprints() throws Exception {
        String text = Files.readString(Path.of("src/main/resources/data/relicforge/relicforge_chest_loot/default.json"));
        ChestLoot c = ChestLoot.load(List.of(new AbstractMap.SimpleEntry<>("default", text)));
        assertEquals(List.of(), c.errors());
        String ow = "minecraft:overworld";
        ChestLoot.Resolved dungeon = c.resolve("minecraft:chests/simple_dungeon", List.of(), t -> false, ow).orElseThrow();
        assertTrue(dungeon.blueprintChance() > 0);
        assertEquals("", dungeon.blueprints());
        ChestLoot.Resolved armourer = c.resolve("minecraft:chests/village/village_armorer", List.of(), t -> false, ow).orElseThrow();
        assertEquals("armor", armourer.blueprints());
        assertTrue(armourer.blueprintChance() > dungeon.blueprintChance());
        assertTrue(ChestLoot.roll(armourer.tier(), new SeededRandom(1), 10).isEmpty(), "still no relics in a village");
        ChestLoot.Resolved house = c.resolve("minecraft:chests/village/village_plains_house", List.of(), t -> false, ow).orElseThrow();
        assertEquals(0, house.blueprintChance());
        int found = 0;
        SeededRandom rng = new SeededRandom(9);
        for (int i = 0; i < 10_000; i++) if (ChestLoot.rollBlueprint(dungeon, rng, 1)) found++;
        assertEquals(dungeon.blueprintChance(), found / 10_000.0, 0.01);
    }
}
