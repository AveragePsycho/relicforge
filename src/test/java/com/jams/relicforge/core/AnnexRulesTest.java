package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 2: the Annex's house rules (the Lantern's bubble, what it takes and when, caches and flares). */
class AnnexRulesTest {
    @Test
    void theLanternsBubbleIsTwelveBlocksEveryWay() {
        assertTrue(AnnexRules.inBubble(0, 0, 0));
        assertTrue(AnnexRules.inBubble(12, 0, 0));
        assertTrue(AnnexRules.inBubble(0, -12, 0));
        assertFalse(AnnexRules.inBubble(9, 0, 9), "a corner past the sphere");
        assertFalse(AnnexRules.inBubble(0, 0, 12.5));
        assertEquals(2400, AnnexRules.LANTERN_TICKS, "two minutes");
    }

    @Test
    void anotherLanternWaitsAfterOneBurnsOut() {
        assertTrue(AnnexRules.canLight(0, 10), "never lit");
        assertFalse(AnnexRules.canLight(5000, 5000 + AnnexRules.LANTERN_REST - 1));
        assertTrue(AnnexRules.canLight(5000, 5000 + AnnexRules.LANTERN_REST));
    }

    @Test
    void placedBlocksStandAWhileBeforeTheyreTaken() {
        assertFalse(AnnexRules.taken(1000, 1000, true));
        assertFalse(AnnexRules.taken(1000, 1000 + AnnexRules.TAKE_AFTER - 1, true));
        assertTrue(AnnexRules.taken(1000, 1000 + AnnexRules.TAKE_AFTER, true));
        assertFalse(AnnexRules.taken(1000, 1000 + 100 * AnnexRules.TAKE_AFTER, false), "not before the Annex has noticed you");
        assertTrue(AnnexRules.TAKES_PER_SECOND > 0 && AnnexRules.PLACED_CAP >= 1024);
    }

    @Test
    void cachesWaitThreeDaysAndFlaresBurnTenSeconds() {
        assertEquals(3 * 24000, AnnexRules.CACHE_TICKS);
        assertFalse(AnnexRules.spent(5000, 4999));
        assertTrue(AnnexRules.spent(5000, 5000));
        assertEquals(200, AnnexRules.RECALL_TICKS);
    }
}
