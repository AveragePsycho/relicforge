package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.SkyRules;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf218: weather and time of day. */
class SkyRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void theNearestAndNextMomentsOfADay() {
        long day = 5 * SkyRules.DAY;
        assertEquals(day + 18000, SkyRules.nearest(day + 6000, 18000), "noon to midnight: a tie goes forward");
        assertEquals(day - 1000, SkyRules.nearest(day + 1000, 23000), "an hour after sunrise, dawn is just behind");
        assertEquals(day + 23000, SkyRules.next(day + 1000, 23000), "a lasting shift only runs on");
        assertEquals(day + 6000, SkyRules.next(day + 6000, 6000));
        assertEquals(day + 3000, SkyRules.target(day + 1000, EffectSpec.of("time", "hours", 2), true));
        assertEquals(day - 1000, SkyRules.target(day + 1000, EffectSpec.of("time", "hours", -2), true));
    }

    @Test
    void sweepsEaseFromOneToTheOther() {
        assertEquals(100, SkyRules.sweep(100, 6100, 0, 60));
        assertEquals(3100, SkyRules.sweep(100, 6100, 30, 60), "halfway at half time");
        assertEquals(6100, SkyRules.sweep(100, 6100, 60, 60));
        assertTrue(SkyRules.sweep(100, 6100, 6, 60) - 100 < 6000 * 6 / 60, "eases in");
        long last = 6100;
        for (int t = 1; t <= 60; t++) {
            long now = SkyRules.sweep(6100, 100, t, 60);
            assertTrue(now <= last, "backwards too");
            last = now;
        }
    }

    @Test
    void skyPayloadsNeverPulse() {
        int sky = 0;
        for (AxisEntry e : pool.entries(AxisType.PAYLOAD)) {
            if (e.effects().stream().noneMatch(f -> f.type().equals("weather") || f.type().equals("time"))) continue;
            sky++;
            assertTrue(e.excludes().containsAll(Set.of("toggle", "channel")), e.id() + " could call the sky every pulse");
        }
        assertTrue(sky > 0);
    }
}
