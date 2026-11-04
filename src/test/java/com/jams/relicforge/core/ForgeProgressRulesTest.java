package com.jams.relicforge.core;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Cinders;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P13's small rules: cinders, altar fodder by rank, title damage-taken marks multiplying. */
class ForgeProgressRulesTest {
    @Test
    void fodderIsWorthMoreByRank() {
        assertEquals(1, com.jams.relicforge.core.relic.Leveling.fodderWorth(Rarity.COMMON));
        assertEquals(2, com.jams.relicforge.core.relic.Leveling.fodderWorth(Rarity.UNCOMMON));
        assertEquals(4, com.jams.relicforge.core.relic.Leveling.fodderWorth(Rarity.RARE));
        assertTrue(com.jams.relicforge.core.relic.Leveling.fodderWorth(Rarity.MYTHIC) > com.jams.relicforge.core.relic.Leveling.fodderWorth(Rarity.FABLED));
    }

    @Test
    void takenMarksMultiply() {
        double t = 1;
        for (double share : new double[]{-0.29, -0.25, -0.25}) t = com.jams.relicforge.core.research.TitleMark.stackTaken(t, share);
        assertEquals(0.71 * 0.75 * 0.75, t, 1e-9);
        assertTrue(t > com.jams.relicforge.core.research.TitleMark.TAKEN_FLOOR);
        assertEquals(1.1, com.jams.relicforge.core.research.TitleMark.stackTaken(1, 0.1), 1e-9);
    }

    @Test
    void onlyWorkWorthSavingBurnsACinder() {
        assertFalse(Cinders.worthSaving(Rarity.COMMON, false));
        assertFalse(Cinders.worthSaving(Rarity.UNCOMMON, false));
        assertTrue(Cinders.worthSaving(Rarity.RARE, false));
        assertTrue(Cinders.worthSaving(Rarity.MYTHIC, false));
        assertTrue(Cinders.worthSaving(Rarity.COMMON, true));
        assertFalse(Cinders.worthSaving(null, false));
    }
}
