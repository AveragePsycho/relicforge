package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.stats.Assimilation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 4: a Hive's strain, territory, victims and spread. */
class BlightHiveTest {

    @Test
    void levelsGoOnPastSixtyAsParagon() {
        assertEquals(1, HiveGrowth.level(0));
        assertEquals(Assimilation.MAX_LEVEL, HiveGrowth.level(Assimilation.totalFor(Assimilation.MAX_LEVEL)));
        assertTrue(HiveGrowth.level(Assimilation.totalFor(Assimilation.MAX_LEVEL) + 1_000_000) > Assimilation.MAX_LEVEL);
        for (long xp = 0; xp < 5_000_000; xp += 7919) assertTrue(HiveGrowth.level(xp + 7919) >= HiveGrowth.level(xp));
    }

    @Test
    void aHiveMeetsThePlayersWhereTheyAre() {
        assertEquals(1, HiveGrowth.meets(new int[0]));
        assertEquals(30, HiveGrowth.meets(new int[]{30}));
        int mixed = HiveGrowth.meets(new int[]{60, 10});
        assertTrue(mixed < 60 && mixed > 35, "the strongest, nudged toward the average: " + mixed);
        assertEquals(0, HiveGrowth.startStrain(HiveGrowth.UNLOCK_LEVEL), "no strain yet where the Blight unlocks");
        assertTrue(HiveGrowth.startStrain(60) > HiveGrowth.startStrain(40));
        assertTrue(HiveGrowth.startStrain(100) > HiveGrowth.startStrain(60), "Paragon levels keep raising it");
    }

    @Test
    void strainGrowsWithAgeAndFood() {
        assertEquals(10, HiveGrowth.strain(10, 0, 0));
        assertTrue(HiveGrowth.strain(10, HiveGrowth.DAY, 0) > 10, "age");
        assertTrue(HiveGrowth.strain(10, 0, 12) > 10, "food");
        assertTrue(HiveGrowth.strain(0, 100 * HiveGrowth.DAY, 1000) > 400, "no ceiling");
    }

    @Test
    void territoryGrowsAndHasEdges() {
        assertTrue(HiveGrowth.radius(10) > HiveGrowth.radius(0));
        assertEquals(HiveGrowth.radius(10_000), HiveGrowth.radius(1_000_000), "it stops growing");
        assertTrue(HiveGrowth.inside(10, 5, 10, 24));
        assertFalse(HiveGrowth.inside(30, 0, 0, 24));
        assertFalse(HiveGrowth.inside(0, HiveGrowth.HEIGHT + 1, 0, 96), "too far above");
        assertTrue(HiveGrowth.veins(HiveGrowth.radius(10_000)) > HiveGrowth.veins(HiveGrowth.radius(0)));
    }

    @Test
    void aWellFedOldHiveSpreads() {
        assertFalse(HiveGrowth.readyToSpread(HiveGrowth.SPREAD_FOOD, 0), "too young");
        assertFalse(HiveGrowth.readyToSpread(HiveGrowth.SPREAD_FOOD - 1, HiveGrowth.DAY), "too hungry");
        assertTrue(HiveGrowth.readyToSpread(HiveGrowth.SPREAD_FOOD, HiveGrowth.DAY));
        assertTrue(HiveGrowth.SPREAD_COST <= HiveGrowth.SPREAD_FOOD);
        assertTrue(HiveGrowth.SPREAD_MIN > HiveGrowth.radius(10_000), "a new Hive lands outside its parent's territory");
        assertTrue(HiveGrowth.food(40) > HiveGrowth.food(10) && HiveGrowth.food(10) > 0, "big victims feed it more");
    }
}
