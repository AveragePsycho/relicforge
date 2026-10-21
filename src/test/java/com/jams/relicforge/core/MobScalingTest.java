package com.jams.relicforge.core;

import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.bearer.MobScaling;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf382: mobs grow with nearby players but always trail them, and never past Uncommon. */
class MobScalingTest {
    @Test
    void newPlayersMeetMobsAsTheyWere() {
        assertEquals(0, MobScaling.level(1));
        assertEquals(1.0, MobScaling.health(0), 1e-12);
        assertEquals(0.0, MobScaling.armour(0), 1e-12);
        assertEquals(0.0, MobScaling.resistance(0), 1e-12);
        assertEquals(0, MobScaling.level(40, 0));
    }

    @Test
    void theNearestPlayerSetsTheLevel() {
        // rf396: a new player beside a veteran across town meets mobs near their own level, not the veteran's.
        int met = MobScaling.meets(new int[]{1, 60}, new double[]{24, 100});
        assertTrue(met <= 5, "a level 1 at 24 blocks with a level 60 at 100 meets about their own level, was " + met);
        assertTrue(MobScaling.level(met) <= 3);
        int side = MobScaling.meets(new int[]{1, 60}, new double[]{30, 30});
        assertTrue(side == 30 || side == 31, "side by side meet halfway, was " + side);
        assertEquals(40, MobScaling.meets(new int[]{40}, new double[]{60}));
        assertEquals(1, MobScaling.meets(new int[]{}, new double[]{}));
        int far = MobScaling.meets(new int[]{60, 1}, new double[]{24, 100});
        assertTrue(far >= 56 && far <= 60, "the veteran's own spawns stay theirs, was " + far);
    }

    @Test
    void mobsTrailPlayersAndStopAtLevelSixty() {
        for (int met = 2; met <= 200; met++) assertTrue(MobScaling.level(met) < met, "trails at " + met);
        assertEquals(MobScaling.MAX_LEVEL, MobScaling.level(60));
        assertEquals(MobScaling.MAX_LEVEL, MobScaling.level(150), "Paragon levels only widen the gap");
        assertTrue(MobScaling.level(40, 0.5) < MobScaling.level(40));
    }

    @Test
    void toughnessGrowsModestly() {
        int top = MobScaling.MAX_LEVEL;
        double ehp = MobScaling.health(top) / (1 - MobScaling.resistance(top));
        assertTrue(ehp > 2 && ehp < 2.6, "a level 60 player's mobs take 2-2.6x the damage to kill, was " + ehp);
        assertTrue(MobScaling.armour(top) <= 8);
        assertTrue(MobScaling.resistance(top) < 0.15);
        assertEquals(MobScaling.health(MobScaling.CEILING), MobScaling.health(MobScaling.CEILING + 50), 1e-12, "capped (rf473: past MAX_LEVEL only for the Backrooms' late shifts)");
    }

    @Test
    void relicsAndArmourNeverPassUncommon() {
        SeededRandom rng = new SeededRandom(42);
        int uncommon = 0;
        for (int i = 0; i < 2000; i++) {
            Rarity r = MobScaling.armourRarity(rng, MobScaling.MAX_LEVEL);
            assertTrue(r == Rarity.COMMON || r == Rarity.UNCOMMON);
            if (r == Rarity.UNCOMMON) uncommon++;
            assertEquals(Rarity.UNCOMMON, MobScaling.relic(rng, Rarity.UNCOMMON, MobScaling.MAX_LEVEL));
            Rarity c = MobScaling.relic(rng, Rarity.COMMON, MobScaling.MAX_LEVEL);
            assertTrue(c == Rarity.COMMON || c == Rarity.UNCOMMON);
            int n = MobScaling.armourPieces(rng, MobScaling.MAX_LEVEL);
            assertTrue(n >= 1 && n <= 4);
        }
        assertTrue(uncommon > 700 && uncommon < 1300, "about half Uncommon at the top, was " + uncommon);
        assertEquals(Rarity.COMMON, MobScaling.armourRarity(new SeededRandom(1), 0));
    }

    @Test
    void scaledLoadoutsNeverRollRareFromScalingAlone() {
        BearerRules.Settings s = BearerRules.Settings.DEFAULT;
        for (int i = 0; i < 3000; i++) {
            // Same seed with and without scaling: scaling only ever turns a Common into an Uncommon.
            BearerRules.Loadout plain = BearerRules.loadout(new SeededRandom(i), s, 20, 0, 0);
            BearerRules.Loadout scaled = BearerRules.loadout(new SeededRandom(i), s, 20, 0, MobScaling.MAX_LEVEL);
            long plainRare = plain.rarities().stream().filter(r -> r == Rarity.RARE).count();
            long scaledRare = scaled.rarities().stream().filter(r -> r == Rarity.RARE).count();
            if (!plain.elite()) assertEquals(plainRare, scaledRare, "seed " + i);
            assertTrue(scaled.level() <= 8);
        }
    }

    @Test
    void casterLevelsRiseWithDifficultyDistanceRankAndScalingButStayUnderTheCap() {
        assertEquals(1, BearerRules.casterLevel(0, 0, false));
        assertTrue(BearerRules.casterLevel(3, 0, false) > BearerRules.casterLevel(1, 0, false));
        assertTrue(BearerRules.casterLevel(2, 4000, false) > BearerRules.casterLevel(2, 0, false));
        assertTrue(BearerRules.casterLevel(2, 0, true) > BearerRules.casterLevel(2, 0, false));
        assertEquals(BearerRules.casterLevel(2, 0, false), BearerRules.casterLevel(2, 0, false, 0));
        assertTrue(BearerRules.casterLevel(2, 0, false, MobScaling.MAX_LEVEL) > BearerRules.casterLevel(2, 0, false));
        assertEquals(BearerRules.MAX_CASTER_LEVEL, BearerRules.casterLevel(3, 1e9, true));
        assertEquals(BearerRules.MAX_CASTER_LEVEL, BearerRules.casterLevel(3, 9000, true, MobScaling.MAX_LEVEL));
    }
}
