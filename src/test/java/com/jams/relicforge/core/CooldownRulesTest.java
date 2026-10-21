package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.CooldownRules;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf472: relic cooldowns raised, held casts lock out for how long they were held. */
class CooldownRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    @Test
    void instantCastsWaitLongerThanTheyUsedTo() {
        for (double cost : new double[]{5, 10, 15, 25, 40}) {
            int old = (int) Math.round(20 * (1.0 + cost * 0.08));
            assertTrue(CooldownRules.base(CastMode.INSTANT, cost) >= old * 1.5, "cost " + cost);
        }
    }

    @Test
    void sustainedCastsWaitLongerAndGrowWithRarity() {
        assertTrue(CooldownRules.base(CastMode.CHANNEL, 5) >= 40, "a Common channel waits at least 2 s (was 1 s)");
        assertTrue(CooldownRules.base(CastMode.TOGGLE, 5) >= 50, "a Common toggle waits at least 2.5 s (was 2 s)");
        assertTrue(CooldownRules.base(CastMode.CHANNEL, 40) > CooldownRules.base(CastMode.CHANNEL, 5));
        assertTrue(CooldownRules.base(CastMode.TOGGLE, 40) > CooldownRules.base(CastMode.TOGGLE, 5));
    }

    @Test
    void holdingLongerLocksOutLongerUpToACap() {
        assertEquals(0, CooldownRules.held(CastMode.INSTANT, 200));
        assertEquals(0, CooldownRules.held(CastMode.CHANNEL, 0));
        assertEquals(50, CooldownRules.held(CastMode.CHANNEL, 100), "half the hold");
        assertEquals(CooldownRules.CHANNEL_HELD_CAP, CooldownRules.held(CastMode.CHANNEL, 20 * 600));
        assertEquals(25, CooldownRules.held(CastMode.TOGGLE, 100), "a quarter of the time on");
        assertEquals(CooldownRules.TOGGLE_HELD_CAP, CooldownRules.held(CastMode.TOGGLE, 20 * 3600));
    }

    @Test
    void aSustainedCastWaitsItsProfileThenTheHold() {
        for (long s = 0; s < 2000; s++) {
            RelicGenome g = generator.generate(Rarity.RARE, Seeds.mix(s), Set.of());
            CastProfile p = CastProfile.of(g, pool);
            if (!p.sustained()) continue;
            assertEquals(p.cooldownTicks(), CooldownRules.afterSustained(p, 0));
            assertTrue(CooldownRules.afterSustained(p, 200) > p.cooldownTicks());
            return;
        }
        fail("no sustained Rare rolled");
    }

    @Test
    void settingsCooldownsAreStretchedToo() {
        assertEquals(Math.round(20 * 3 * CooldownRules.SETTINGS_SCALE), CooldownRules.fromSettings(3));
        assertTrue(CooldownRules.fromSettings(3) > 60);
    }
}
