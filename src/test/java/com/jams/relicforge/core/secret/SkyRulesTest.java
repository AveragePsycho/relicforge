package com.jams.relicforge.core.secret;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkyRulesTest {
    @Test
    void aLineShowsOnceADayForItsSpellAndOnlyInItsHour() {
        for (int hour = 0; hour < 4; hour++) {
            int seed = SkyRules.seed(37f * hour + 11, 30f + hour * 7);
            for (long day = 0; day < 20; day++) {
                int shown = 0;
                for (long t = day * 24000 - 1000; t < (day + 1) * 24000 - 1000; t++) {
                    if (!SkyRules.showing(seed, hour, t)) continue;
                    shown++;
                    assertEquals(hour, SealRules.timeOfDay(t), "shows in its own hour");
                }
                assertTrue(shown >= SkyRules.SHOW - 1 && shown <= 2 * SkyRules.SHOW, "about one spell a day, got " + shown);
            }
        }
    }

    @Test
    void theSpellMovesFromDayToDay() {
        int seed = SkyRules.seed(120f, 44f);
        java.util.Set<Integer> starts = new java.util.HashSet<>();
        for (long d = 0; d < 10; d++) starts.add(SkyRules.start(seed, d, 2));
        assertTrue(starts.size() > 5);
    }

    @Test
    void nextLandsInAShowing() {
        for (int hour = 0; hour < 4; hour++)
            for (long t = 0; t < 72000; t += 997) {
                int seed = SkyRules.seed(hour * 13f, 40f);
                long s = SkyRules.next(seed, hour, t);
                assertTrue(SkyRules.showing(seed, hour, s + SkyRules.SHOW / 4));
                assertTrue(s + SkyRules.SHOW > t);
            }
    }
}
