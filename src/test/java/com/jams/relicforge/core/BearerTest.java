package com.jams.relicforge.core;

import com.jams.relicforge.core.bearer.BearerConfig;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.bearer.BearerRules.Fight;
import com.jams.relicforge.core.bearer.BearerRules.Option;
import com.jams.relicforge.core.bearer.BearerRules.Reach;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BearerTest {
    private static final BearerRules.Settings S = BearerRules.Settings.DEFAULT;

    private static Map.Entry<String, String> file(String name, String text) {
        return new AbstractMap.SimpleEntry<>(name, text);
    }

    @Test
    void peacefulAndExcludedNeverCarry() {
        assertEquals(0.0, BearerRules.spawnChance(S, new BearerRules.Situation(0, 1, 5000, 40, 1)), 1e-12);
        assertEquals(0.0, BearerRules.spawnChance(S, new BearerRules.Situation(3, 1, 5000, 40, 0)), 1e-12);
    }

    @Test
    void oddsRiseWithDifficultyDistanceAndDepthButAreCapped() {
        double easy = BearerRules.spawnChance(S, new BearerRules.Situation(1, 0, 0, 0, 1));
        double normal = BearerRules.spawnChance(S, new BearerRules.Situation(2, 0, 0, 0, 1));
        double hard = BearerRules.spawnChance(S, new BearerRules.Situation(3, 0, 0, 0, 1));
        assertTrue(easy < normal && normal < hard, "difficulty raises the odds");
        assertEquals(S.baseChance(), normal, 1e-9);
        double far = BearerRules.spawnChance(S, new BearerRules.Situation(2, 0, 4000, 0, 1));
        double deep = BearerRules.spawnChance(S, new BearerRules.Situation(2, 0, 0, 64, 1));
        assertTrue(far > normal && deep > normal);
        double everything = BearerRules.spawnChance(S, new BearerRules.Situation(3, 1, 1e6, 200, 5));
        assertEquals(S.maxChance(), everything, 1e-9, "capped");
        // Distance stops adding past its own cap.
        assertEquals(BearerRules.spawnChance(S, new BearerRules.Situation(2, 0, 1e5, 0, 1)),
                BearerRules.spawnChance(S, new BearerRules.Situation(2, 0, 1e7, 0, 1)), 1e-9);
    }

    @Test
    void loadoutsAreSaneAndNeverFabled() {
        SeededRandom rng = new SeededRandom(42);
        int elites = 0;
        for (int i = 0; i < 2000; i++) {
            BearerRules.Loadout l = BearerRules.loadout(rng, S, 20 + i % 300, i * 5.0);
            assertTrue(l.rarities().size() >= 1 && l.rarities().size() <= BearerRules.MAX_RELICS);
            assertEquals(l.elite(), l.rarities().size() > 1);
            for (Rarity r : l.rarities()) assertTrue(r.ordinal() <= Rarity.RARE.ordinal(), "never Fabled or Mythic");
            assertTrue(l.level() >= 1 && l.level() <= 8);
            if (l.elite()) elites++;
        }
        assertTrue(elites > 100 && elites < 350, "about a tenth are elites: " + elites);
    }

    @Test
    void windupIsVisibleAndScalesWithRarity() {
        assertTrue(BearerRules.windupTicks(Rarity.COMMON, false) >= 10);
        assertTrue(BearerRules.windupTicks(Rarity.RARE, false) > BearerRules.windupTicks(Rarity.COMMON, false));
    }

    private static Option opt(int slot, Reach reach, double range) {
        return new Option(slot, reach, range, true, false, false, false);
    }

    @Test
    void choosesWhatFitsTheDistance() {
        List<Option> kit = List.of(opt(0, Reach.CLOSE, 3), opt(1, Reach.RANGED, 20));
        for (double roll : new double[]{0.01, 0.37, 0.73, 0.99}) {
            assertEquals(0, BearerRules.choose(kit, new Fight(1.5, 1, true), roll).orElseThrow().slot(), "close up: melee");
            assertEquals(1, BearerRules.choose(kit, new Fight(12, 1, true), roll).orElseThrow().slot(), "far: ranged");
        }
        assertTrue(BearerRules.choose(kit, new Fight(12, 1, false), 0.5).isEmpty(), "can't see, can't shoot, can't reach");
        assertTrue(BearerRules.choose(kit, new Fight(40, 1, true), 0.5).isEmpty(), "out of range of everything");
    }

    @Test
    void healsWhenHurtAndSkipsWhatIsntReady() {
        Option heal = new Option(0, Reach.SELF, 0, true, false, false, true);
        Option bolt = opt(1, Reach.RANGED, 20);
        assertEquals(1, BearerRules.choose(List.of(heal, bolt), new Fight(10, 0.9, true), 0.5).orElseThrow().slot());
        assertEquals(0, BearerRules.choose(List.of(heal, bolt), new Fight(10, 0.3, true), 0.5).orElseThrow().slot());
        Option cooling = new Option(1, Reach.RANGED, 20, false, false, false, false);
        assertTrue(BearerRules.choose(List.of(cooling), new Fight(10, 1, true), 0.5).isEmpty());
    }

    @Test
    void togglesSwitchOnInRangeOnlyOnce() {
        Option aura = new Option(0, Reach.CLOSE, 4, true, true, false, false);
        Option on = new Option(0, Reach.CLOSE, 4, true, true, true, false);
        assertTrue(BearerRules.choose(List.of(aura), new Fight(6, 1, true), 0.5).isPresent());
        assertTrue(BearerRules.choose(List.of(aura), new Fight(20, 1, true), 0.5).isEmpty());
        assertTrue(BearerRules.choose(List.of(on), new Fight(2, 1, true), 0.5).isEmpty(), "already on");
    }

    @Test
    void closeCallsVaryWithTheRoll() {
        List<Option> kit = List.of(opt(0, Reach.RANGED, 20), opt(1, Reach.RANGED, 20), opt(2, Reach.RANGED, 20));
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 50; i++) {
            Optional<Option> o = BearerRules.choose(kit, new Fight(10, 1, true), i / 50.0);
            seen.add(o.orElseThrow().slot());
        }
        assertTrue(seen.size() >= 2, "equally good options aren't always picked in the same order");
    }

    @Test
    void configMergesInOrderAndRejectsBadFilesWhole() {
        BearerConfig c = BearerConfig.load(List.of(
                file("a", "{\"base_chance\": 0.1, \"entities\": [{\"entities\": [\"minecraft:zombie\"], \"multiplier\": 2}]}"),
                file("b", "{\"max_chance\": 0.9, \"entities\": [{\"entities\": [\"#minecraft:raiders\"], \"multiplier\": 0.5}],"
                        + " \"dimensions\": {\"minecraft:the_nether\": 3}}"),
                file("bad", "{\"base_chance\": 0.7, \"entities\": [{\"entities\": \"oops\"}]}"),
                file("broken", "{not json")));
        assertEquals(0.1, c.settings().baseChance(), 1e-9, "the bad file's base_chance never landed");
        assertEquals(0.9, c.settings().maxChance(), 1e-9);
        assertEquals(2, c.entities().size());
        assertEquals(2, c.errors().size());
        assertEquals(2.0, c.entityMultiplier(s -> s.equals("minecraft:zombie")), 1e-9);
        assertEquals(1.0, c.entityMultiplier(s -> s.equals("minecraft:cow")), 1e-9);
        assertEquals(3.0, c.dimensions().get("minecraft:the_nether"), 1e-9);

        BearerConfig replaced = BearerConfig.load(List.of(
                file("a", "{\"entities\": [{\"entities\": [\"minecraft:zombie\"], \"multiplier\": 2}]}"),
                file("b", "{\"replace\": true, \"spawn_reasons\": [\"natural\"]}")));
        assertTrue(replaced.entities().isEmpty());
        assertEquals(java.util.Set.of("natural"), replaced.spawnReasons());
    }

    @Test
    void shippedConfigLoadsCleanly() throws IOException {
        Path p = Path.of("src/main/resources/data/relicforge/relicforge_bearers/default.json");
        BearerConfig c = BearerConfig.load(List.of(file("default", Files.readString(p))));
        assertTrue(c.errors().isEmpty(), c.errors().toString());
        assertEquals(0.0, c.entityMultiplier(s -> s.equals("#forge:bosses")), 1e-9);
        assertFalse(c.affinityOf(s -> s.equals("minecraft:blaze")).isEmpty());
        assertFalse(c.spawnReasons().contains("spawner"), "spawner farms don't make bearers");
    }
}
