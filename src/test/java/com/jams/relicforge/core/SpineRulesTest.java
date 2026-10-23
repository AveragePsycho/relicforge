package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpineRulesTest {
    @Test
    void aCrewIsOnTheFirstStepHalfOfItHasntTaken() {
        Set<Step> vet = EnumSet.range(Step.AWOKEN, Step.BREACH);
        Set<Step> mid = EnumSet.of(Step.AWOKEN, Step.HIVE, Step.HIVE_CLEARED, Step.HOLD);
        Set<Step> fresh = EnumSet.noneOf(Step.class);
        assertEquals(Step.AWOKEN, SpineRules.crewStep(List.of(fresh)));
        assertNull(SpineRules.crewStep(List.of(vet)));
        // two of three are past the Hold: the Crew follows the first step at least half lack
        assertEquals(Step.SOVEREIGN, SpineRules.crewStep(List.of(vet, mid, fresh)));
        // a veteran and a newcomer: half lack the very first step
        assertEquals(Step.AWOKEN, SpineRules.crewStep(List.of(vet, fresh)));
        assertNull(SpineRules.crewStep(List.of()));
    }

    @Test
    void bandsClimbWithStrain() {
        assertEquals(0, SpineRules.band(0));
        assertEquals(0, SpineRules.band(19));
        assertEquals(1, SpineRules.band(20));
        assertEquals(2, SpineRules.band(45));
        assertEquals(3, SpineRules.band(119));
        assertEquals(4, SpineRules.band(500));
        for (int s = 0; s < 400; s++) assertTrue(SpineRules.band(s + 1) >= SpineRules.band(s));
    }

    @Test
    void aThreadPointsAtHivesTheCrewCanFight() {
        int crew = SpineRules.crewStrain(new int[]{20});
        assertEquals(0, crew);
        assertTrue(SpineRules.fits(0, crew));
        assertTrue(SpineRules.fits(SpineRules.FIT_ABOVE, crew));
        assertFalse(SpineRules.fits(SpineRules.FIT_ABOVE + 1, crew));
        int vet = SpineRules.crewStrain(new int[]{60});
        assertFalse(SpineRules.fits(5, vet), "a pushover teaches a veteran nothing");
        // a mixed Crew meets the highest nudged toward the average, as a Hive seeded near them would
        assertEquals(HiveGrowth.startStrain(HiveGrowth.meets(new int[]{20, 50})), SpineRules.crewStrain(new int[]{20, 50}));
    }

    @Test
    void aSeededSiteIsFarAndClearOfSpawn() {
        for (int i = 0; i < 64; i++) {
            double ang = i * 0.37, k = (i % 9) / 8.0;
            double[] p = SpineRules.site(10, -20, ang, k, 0, 0);
            assertTrue(Math.hypot(p[0], p[1]) >= HiveGrowth.SPAWN_CLEAR, "clear of spawn");
            double[] q = SpineRules.site(5000, 5000, ang, k, 0, 0);
            double d = Math.hypot(q[0] - 5000, q[1] - 5000);
            assertTrue(d >= SpineRules.SITE_MIN - 1e-6 && d <= SpineRules.SITE_MAX + 1e-6);
        }
        // straight on top of spawn still lands somewhere
        double[] p = SpineRules.site(0, 0, 0, 0, 0, 0);
        assertTrue(Math.hypot(p[0], p[1]) >= HiveGrowth.SPAWN_CLEAR);
    }

    @Test
    void onlyThoseClearlyAheadArePaidAsMentors() {
        assertTrue(SpineRules.mentors(60, 22));
        assertTrue(SpineRules.mentors(35, 20));
        assertFalse(SpineRules.mentors(25, 22));
        for (Step s : Step.values()) {
            assertTrue(SpineRules.mentorRenown(s) > 0);
            assertFalse(SpineRules.mentorWords(s).isBlank());
            assertEquals(s, Step.byId(s.id()));
        }
    }

    @Test
    void theHiveMindAnswersNearbyButNeverAtSpawn() {
        double clear = 1024 + 32;
        for (int i = 0; i < 64; i++) {
            double[] p = SpineRules.reprisalSite(3000, 0, i * 0.41, (i % 7) / 6.0, 0, 0, clear);
            double d = Math.hypot(p[0] - 3000, p[1]);
            assertTrue(d >= SpineRules.REPRISAL_MIN - 1e-6 && d <= SpineRules.REPRISAL_MAX + 1e-6);
            double[] q = SpineRules.reprisalSite(100, 100, i * 0.41, 0.5, 0, 0, clear);
            assertTrue(Math.hypot(q[0], q[1]) >= clear - 1e-6);
        }
        assertTrue(SpineRules.REPRISAL_SOVEREIGN + SpineRules.REPRISAL_HIVE >= SpineRules.REPRISAL_FULL, "a Sovereign and a Hive is an answer");
        assertTrue(SpineRules.REPRISAL_SOVEREIGN < SpineRules.REPRISAL_FULL, "one Sovereign alone isn't");
        double[] a = SpineRules.skyAnchor(0, 0, 0, 2, 0), b = SpineRules.skyAnchor(0, 0, 1, 2, 0);
        assertEquals(SpineRules.SKY_OUT, Math.hypot(a[0], a[1]), 1e-6);
        assertEquals(-a[0], b[0], 1e-6);
    }

    @Test
    void couriersMeetEachPlayerAtTheirOwnStrain() {
        // a newcomer on a Courier built for a veteran: their blows land harder, its blows on them softer
        double vet = com.jams.relicforge.core.blight.Strain.health(60), fresh = com.jams.relicforge.core.blight.Strain.health(0);
        assertTrue(SpineRules.hitScale(vet, fresh) > 1);
        assertTrue(SpineRules.hitScale(fresh, vet) < 1);
        assertEquals(1, SpineRules.hitScale(vet, vet), 1e-9);
        double dv = com.jams.relicforge.core.blight.Strain.damage(60), df = com.jams.relicforge.core.blight.Strain.damage(0);
        assertTrue(SpineRules.harmScale(dv, df) <= 1);
        assertTrue(SpineRules.hitScale(1e9, 1) <= 4 && SpineRules.harmScale(1, 1e9) <= 4, "bounded");
        int s = 0;
        for (int i = 0; i < 50; i++) s = SpineRules.shift(s, true);
        assertEquals(SpineRules.SHIFT_MOST, s);
        for (int i = 0; i < 50; i++) s = SpineRules.shift(s, false);
        assertEquals(SpineRules.SHIFT_LEAST, s);
        assertTrue(SpineRules.couriersOut(0) >= 2 && SpineRules.couriersOut(40) <= 6);
        assertEquals(5, SpineRules.SHARDS_MOST, "five shards, one Kernel");
    }

    @Test
    void lingeringHivesArePaler() {
        int c = 0x9CFF3C, p = SpineRules.pale(c);
        int sat = Math.max(Math.max(c >> 16 & 255, c >> 8 & 255), c & 255) - Math.min(Math.min(c >> 16 & 255, c >> 8 & 255), c & 255);
        int satP = Math.max(Math.max(p >> 16 & 255, p >> 8 & 255), p & 255) - Math.min(Math.min(p >> 16 & 255, p >> 8 & 255), p & 255);
        assertTrue(satP < sat / 2);
        assertTrue(SpineRules.LINGER_RATE > 0 && SpineRules.LINGER_RATE < 1);
    }
}
