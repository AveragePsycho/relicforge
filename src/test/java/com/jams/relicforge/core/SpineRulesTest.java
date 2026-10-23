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
}
