package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRewards;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What the Annex pays (part 5, step 7). */
class AnnexRewardsTest {
    @Test
    void everySitePaysAndPaysMoreAsTiersClimb() {
        for (AnnexPlan.SiteKind k : AnnexPlan.SiteKind.values()) {
            AnnexRewards.Prize low = AnnexRewards.base(k, 1, false), high = AnnexRewards.base(k, 10, false);
            assertFalse(low.empty(), k.name());
            assertTrue(high.xp() > low.xp() && high.ichor() > low.ichor(), k.name());
        }
        assertTrue(AnnexRewards.base(AnnexPlan.SiteKind.TANK_BREACH, 1, false).shards() > 0);
        assertTrue(AnnexRewards.base(AnnexPlan.SiteKind.VAULT, 1, false).reclaimed() > 0);
        AnnexRewards.Prize main = AnnexRewards.base(AnnexPlan.SiteKind.PRINTER_HALL, 1, true);
        assertEquals(1, main.sigils());
        assertTrue(main.relics() > AnnexRewards.base(AnnexPlan.SiteKind.PRINTER_HALL, 1, false).relics());
    }

    @Test
    void prizesStopGrowingPastTheCap() {
        for (AnnexPlan.SiteKind k : AnnexPlan.SiteKind.values()) {
            AnnexRewards.Prize cap = AnnexRewards.base(k, AnnexRewards.GROWTH_CAP, true), far = AnnexRewards.base(k, 10000, true);
            assertEquals(cap.relics(), far.relics());
            assertEquals(cap.ichor(), far.ichor());
            assertEquals(cap.shards(), far.shards());
            assertEquals(cap.renown(), far.renown());
            assertTrue(far.relics() < 20 && far.ichor() < 200, k.name());
        }
    }

    @Test
    void riskPayMultipliesThePrize() {
        AnnexRewards.Prize base = AnnexRewards.base(AnnexPlan.SiteKind.TANK_BREACH, 4, true);
        assertEquals(base, AnnexRewards.paid(base, 1, new SeededRandom(1)));
        long ichor = 0;
        int n = 2000;
        for (int i = 0; i < n; i++) ichor += AnnexRewards.paid(base, 1.5, new SeededRandom(i)).ichor();
        assertEquals(base.ichor() * 1.5, ichor / (double) n, 0.1);
        assertEquals(Math.round(base.xp() * 2.0), AnnexRewards.paid(base, 2.0, new SeededRandom(3)).xp());
    }

    @Test
    void ranksLeanFabledAndMythicGrowsWithTier() {
        double[] t1 = AnnexRewards.weights(1), t10 = AnnexRewards.weights(10);
        assertEquals(0, t1[Rarity.COMMON.ordinal()]);
        assertEquals(0, t1[Rarity.UNCOMMON.ordinal()]);
        assertTrue(t10[Rarity.MYTHIC.ordinal()] > t1[Rarity.MYTHIC.ordinal()]);
        SeededRandom rng = new SeededRandom(9);
        for (int i = 0; i < 500; i++) assertTrue(AnnexRewards.rarity(1 + i % 20, rng).ordinal() >= Rarity.RARE.ordinal());
        for (int i = 0; i < 500; i++) assertTrue(AnnexRewards.reclaimedRarity(1 + i % 20, rng).ordinal() >= Rarity.FABLED.ordinal());
        assertTrue(AnnexRewards.reclaimedMythic(100) <= 0.7);
    }
}
