package com.jams.relicforge.core;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Cinders;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** P13: a Phoenix Cinder burns to save a left stage only on Rare+ work or a relic job. */
class CindersTest {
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
