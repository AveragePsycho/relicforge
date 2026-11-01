package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.HouseRule;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side OP3: every House Rule turns up, the quiet hours come round, and every rule has its Casebook card. */
class HouseRuleTest {
    @Test
    void everyRuleTurnsUpAndIsNamed() {
        Set<HouseRule> seen = EnumSet.noneOf(HouseRule.class);
        for (long seed = 1; seed <= 200; seed++) seen.add(HouseRule.roll(seed));
        assertEquals(EnumSet.allOf(HouseRule.class), seen);
        for (HouseRule r : HouseRule.values()) {
            assertEquals(r, HouseRule.of(r.id()));
            TestLang.assertHas("relicforge.secret.card.house_rule." + r.id());
        }
        assertEquals(HouseRule.roll(42), HouseRule.roll(42));
    }

    @Test
    void quietHoursComeRound() {
        int amber = 0, warnings = 0;
        for (long t = 0; t < HouseRule.QUIET_EVERY; t++) {
            if (HouseRule.amber(t)) amber++;
            if (HouseRule.warning(t)) {
                warnings++;
                assertFalse(HouseRule.amber(t), "the hum drops before the amber");
                assertTrue(HouseRule.amber(t + HouseRule.QUIET_WARN), "and the amber follows");
            }
        }
        assertEquals(HouseRule.QUIET_FOR, amber);
        assertEquals(1, warnings);
    }
}
