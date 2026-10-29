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

    private interface Roll { Rarity roll(int strain, SeededRandom rng); }

    private static Map<Rarity, Integer> roll(Roll how, int strain) {
        Map<Rarity, Integer> n = new EnumMap<>(Rarity.class);
        SeededRandom rng = new SeededRandom(strain * 31L + 7);
        for (int i = 0; i < 4000; i++) n.merge(how.roll(strain, rng), 1, Integer::sum);
        return n;
    }

    private static double top(double[] w) {
        double total = 0;
        for (double x : w) total += x;
        return (w[3] + w[4]) / total;
    }

    @Test
    void ordinaryKillsNeverPayAboveRare() {
        Map<Rarity, Integer> low = roll(BlightLoot::rarity, 0), mid = roll(BlightLoot::rarity, 60);
        assertTrue(low.getOrDefault(Rarity.COMMON, 0) > 2000, "mostly Common at first");
        assertNull(mid.get(Rarity.COMMON), "Common is gone by 60");
        for (int s = 0; s <= 1000; s += 5) {
            double[] w = BlightLoot.weights(s);
            assertEquals(0, w[3], 1e-9, "no Fabled off an ordinary kill, at " + s);
            assertEquals(0, w[4], 1e-9, "no Mythic off an ordinary kill, at " + s);
        }
    }

    @Test
    void prizesPayFabledUnderAThirdAndMythicRarely() {
        assertNull(roll(BlightLoot::prizeRarity, 30).get(Rarity.FABLED), "no Fabled prize below strain 40");
        assertNull(roll(BlightLoot::prizeRarity, 100).get(Rarity.MYTHIC), "Mythic only from 110");
        assertNull(roll(BlightLoot::prizeRarity, 0).get(Rarity.COMMON), "a prize is never Common");
        double prev = -1;
        for (int s = 0; s <= 1000; s += 5) {
            double[] w = BlightLoot.prizeWeights(s);
            double top = top(w);
            assertTrue(top >= prev, "the share of Fabled and Mythic never falls, at " + s);
            assertTrue(top <= 0.32, "under a third Fabled or Mythic, at " + s);
            assertTrue(w[4] / (w[0] + w[1] + w[2] + w[3] + w[4]) <= 0.04, "Mythic stays rare, at " + s);
            prev = top;
        }
        assertArrayEquals(BlightLoot.prizeWeights(BlightLoot.RANK_CAP), BlightLoot.prizeWeights(5000), "ranks stop growing at the cap");
    }

    @Test
    void anEndgameHivePaysAboutOneFabled() {
        // 30 ordinary kills pay none; the Lord (+20) and the Heart (+30) each pay a relic and an artifact.
        for (int s : new int[]{60, 90, 120, 200}) {
            double fabled = 2 * top(BlightLoot.prizeWeights(s + 20)) + 2 * top(BlightLoot.prizeWeights(s + 30));
            assertTrue(fabled > 0.5 && fabled < 1.5, "about one Fabled a Hive at strain " + s + ", was " + fabled);
        }
    }

    @Test
    void hegemonsKeepTheRicherCurve() {
        assertTrue(top(BlightLoot.hegemonWeights(160)) > top(BlightLoot.prizeWeights(160)));
        assertTrue(roll(BlightLoot::hegemonRarity, 200).getOrDefault(Rarity.MYTHIC, 0) > 200, "Mythic is common off a Hegemon");
    }

    @Test
    void theRewardsKeepPaceWithStrain() {
        for (int s = 0; s < 500; s++) {
            assertTrue(BlightLoot.xp(s + 1) > BlightLoot.xp(s));
            assertTrue(BlightLoot.heartXp(s) > BlightLoot.xp(s) * 10, "a Heart is worth far more than one kill");
            assertTrue(BlightLoot.ichor(s + 1) >= BlightLoot.ichor(s));
            assertTrue(BlightLoot.artifactChance(s) <= 0.5);
            assertTrue(BlightLoot.level(s) >= 1 && BlightLoot.level(s) <= 8);
            assertTrue(BlightLoot.relics(s) >= 1 && BlightLoot.relics(s) <= 2);
            assertTrue(BlightLoot.bearerChance(s) <= 0.6, "never every creature a bearer");
        }
        assertEquals(0.6, BlightLoot.bearerChance(54), 1e-9, "three in five a bearer from strain 54");
        assertTrue(BlightLoot.bearerChance(0) < 0.2);
    }
}
