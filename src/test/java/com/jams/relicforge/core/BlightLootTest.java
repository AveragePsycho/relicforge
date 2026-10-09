package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 5: what it pays. */
class BlightLootTest {

    private static Map<Rarity, Integer> roll(int strain) {
        Map<Rarity, Integer> n = new EnumMap<>(Rarity.class);
        SeededRandom rng = new SeededRandom(strain * 31L + 7);
        for (int i = 0; i < 4000; i++) n.merge(BlightLoot.rarity(strain, rng), 1, Integer::sum);
        return n;
    }

    @Test
    void highStrainIsWhereFabledAndMythicComeFrom() {
        Map<Rarity, Integer> low = roll(0), mid = roll(60), high = roll(200);
        assertNull(low.get(Rarity.FABLED), "no Fabled at strain 0");
        assertNull(low.get(Rarity.MYTHIC));
        assertTrue(low.getOrDefault(Rarity.COMMON, 0) > 2000, "mostly Common at first");
        assertNull(mid.get(Rarity.COMMON), "Common is gone by 60");
        assertTrue(mid.getOrDefault(Rarity.FABLED, 0) > 0);
        assertNull(mid.get(Rarity.MYTHIC), "Mythic only from 75");
        assertTrue(high.getOrDefault(Rarity.MYTHIC, 0) > 200, "Mythic at high strain");
        double prev = -1;
        for (int s = 0; s <= 400; s += 10) {
            double[] w = BlightLoot.weights(s);
            double total = 0;
            for (double x : w) total += x;
            double top = (w[3] + w[4]) / total;
            assertTrue(top >= prev, "the share of Fabled and Mythic never falls, at " + s);
            prev = top;
        }
    }

    @Test
    void theRewardsKeepPaceWithStrain() {
        for (int s = 0; s < 500; s++) {
            assertTrue(BlightLoot.xp(s + 1) > BlightLoot.xp(s));
            assertTrue(BlightLoot.heartXp(s) > BlightLoot.xp(s) * 10, "a Heart is worth far more than one kill");
            assertTrue(BlightLoot.ichor(s + 1) >= BlightLoot.ichor(s));
            assertTrue(BlightLoot.artifactChance(s) <= 0.5);
            assertTrue(BlightLoot.level(s) >= 1 && BlightLoot.level(s) <= 8);
            assertTrue(BlightLoot.relics(s) >= 1 && BlightLoot.relics(s) <= 3);
        }
        assertEquals(1.0, BlightLoot.bearerChance(51), 1e-9, "always a bearer from strain 51");
        assertTrue(BlightLoot.bearerChance(0) < 0.2);
    }
}
