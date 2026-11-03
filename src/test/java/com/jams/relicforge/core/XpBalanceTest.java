package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.XpRules;
import com.jams.relicforge.core.stats.XpRules.Boss;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The XP balancing pass (2026-10-29): the numbers in the design doc's tables. */
class XpBalanceTest {
    @Test
    void bossesPayLevelsAtYourLevel() {
        assertEquals(818, Boss.MUTANT.pay(10, false));
        assertEquals(1195, Boss.MUTANT.pay(30, false));
        assertEquals(612, Boss.MUTANT.pay(50, false), "past its range a boss never pays under a fifth");
        assertEquals(1349, Boss.DEPARTMENT_HEAD.pay(30, false));
        assertEquals(4047, Boss.HEGEMON.pay(30, false));
        assertEquals(6123, Boss.HEGEMON.pay(50, false));
        assertEquals(218, Boss.HIVE_LORD.pay(10, false));
        // A repeat pays half.
        for (Boss b : Boss.values())
            for (int l = 1; l <= Assimilation.MAX_LEVEL; l++) assertEquals(b.pay(l, false) / 2.0, b.pay(l, true), 1, b + " at " + l);
        // No boss is ever worth more than a few levels to anyone (the old Mutant was 4.6 levels at 10).
        for (Boss b : Boss.values())
            for (int l = 1; l <= Assimilation.MAX_LEVEL; l++) assertTrue(b.pay(l, false) <= 3 * XpRules.levelCost(l) + 1);
    }

    @Test
    void fadeFloorsAtAFifth() {
        assertEquals(1, XpRules.fade(20, 20));
        assertEquals(0.9, XpRules.fade(21, 20), 1e-9);
        assertEquals(XpRules.FLOOR, XpRules.fade(60, 20));
        assertEquals(120, XpRules.facsimile(1));
        assertEquals(120, XpRules.facsimile(20));
        assertEquals(24, XpRules.facsimile(60));
        assertEquals(6, XpRules.vanilla(0, 1));
        assertEquals(17, XpRules.vanilla(44, 25));
        assertTrue(XpRules.vanilla(44, 60) < XpRules.vanilla(44, 25));
    }

    @Test
    void tendersPayLessAndHeartsMore() {
        assertEquals(30, XpRules.tender(25, 10));
        assertTrue(XpRules.tender(25, 10) < BlightLoot.xp(25) / 2, "a Tender pays a third of a blighted creature");
        assertTrue(XpRules.tender(25, 60) < XpRules.tender(25, 40));
        assertEquals(2100, BlightLoot.heartXp(25));
    }

    @Test
    void deedsPayByFrameAndLevelsNeverPayForLevels() {
        long cost = XpRules.levelCost(30);
        assertEquals(Math.round(cost * 0.1), XpRules.advancement("task", 30));
        assertEquals(Math.round(cost * 0.2), XpRules.advancement("goal", 30));
        assertEquals(Math.round(cost * 0.4), XpRules.advancement("challenge", 30));
        assertTrue(XpRules.advancementPays("relicforge:main/hearth"));
        assertFalse(XpRules.advancementPays("relicforge:relics/level_20"));
        assertFalse(XpRules.advancementPays("relicforge:relics/paragon"));
        assertFalse(XpRules.advancementPays("relicforge:recipes/misc/mutant_effigy"));
        assertFalse(XpRules.advancementPays("minecraft:story/mine_stone"));
        assertEquals(Math.round(XpRules.levelCost(5) * 0.2), XpRules.bestiary(5));
        assertTrue(XpRules.levelCost(Assimilation.MAX_LEVEL) > 0, "a level 60 still earns toward Paragon");
    }

    @Test
    void deathTakesATenthOfTheWayToTheNextLevel() {
        long l10 = Assimilation.totalFor(10), l11 = Assimilation.totalFor(11);
        assertEquals(0, XpRules.deathLoss(l10), "right on a level: nothing to lose");
        long mid = l10 + (l11 - l10) / 2;
        assertEquals((mid - l10) / 10, XpRules.deathLoss(mid));
        // Never a level, from anywhere.
        for (long xp = 0; xp < Assimilation.totalFor(Assimilation.MAX_LEVEL) + 200_000; xp += 777)
            assertTrue(Assimilation.levelFor(xp - XpRules.deathLoss(xp)) == Assimilation.levelFor(xp)
                    && com.jams.relicforge.core.blight.HiveGrowth.level(xp - XpRules.deathLoss(xp)) == com.jams.relicforge.core.blight.HiveGrowth.level(xp), "at " + xp);
        long cap = Assimilation.totalFor(Assimilation.MAX_LEVEL);
        assertEquals(2_000, XpRules.deathLoss(cap + XpRules.PARAGON_XP * 3 + 20_000), "past 60: the way to the next Paragon level");
    }
}
