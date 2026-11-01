package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side step 4b: strange bosses only hold their own strata and deeper, and only once they're built. */
class StrangeBossesTest {
    @Test
    void onlyDeepAndBuilt() {
        int strange = 0;
        for (long seed = 1; seed <= 300; seed++) {
            assertNull(StrangeBosses.pick(seed, OffPlanLevel.MISFILED - 1), "Annexed floors keep their Acting Heads");
            StrangeBosses.Kind k = StrangeBosses.pick(seed, 25);
            if (k == null) continue;
            strange++;
            assertTrue(k.built);
            assertTrue(25 >= k.from);
        }
        assertTrue(strange > 80 && strange < 160, "about " + StrangeBosses.CHANCE + ": " + strange);
    }

    @Test
    void everyKindHasAName() {
        for (StrangeBosses.Kind k : StrangeBosses.Kind.values()) {
            assertEquals(k, StrangeBosses.Kind.of(k.id()));
            TestLang.assertHas("boss.relicforge.strange." + k.id());
        }
    }
}
