package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.rank.Grafts;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Blight-touched relics: Grafts and Marks (the Annex, part 5, step 7c). */
class GraftsTest {
    @Test
    void everyGraftHasRulesInTheRightLane() {
        for (String g : Grafts.ALL) {
            List<MotifRule> live = Grafts.live(g, 1), reactive = Grafts.reactive(g, 1);
            assertTrue(live.isEmpty() != reactive.isEmpty(), g + " rides one lane");
            for (MotifRule r : live) assertTrue(Primitives.LIVE_WHEN.contains(r.when()), g + ": " + r.when());
            for (MotifRule r : reactive) {
                assertTrue(Primitives.WHEN.contains(r.when()), g + ": " + r.when());
                assertFalse(Primitives.LIVE_WHEN.contains(r.when()), g + ": " + r.when());
            }
            for (MotifRule r : live) for (EffectSpec e : r.actions()) known(g, e);
            for (MotifRule r : reactive) for (EffectSpec e : r.actions()) known(g, e);
        }
    }

    private static void known(String graft, EffectSpec e) {
        assertTrue(Primitives.EFFECTS.contains(e.type()) || Primitives.MOTIF_ACTIONS.contains(e.type()), graft + ": " + e.type());
    }

    @Test
    void graftsGrowWithLevel() {
        assertEquals(1, Grafts.growth(1), 1e-9);
        assertTrue(Grafts.growth(8) > Grafts.growth(4));
        assertNotEquals(Grafts.live(Grafts.ACCRETION, 1), Grafts.live(Grafts.ACCRETION, 8));
        assertNotEquals(Grafts.reactive(Grafts.REWRITE, 1), Grafts.reactive(Grafts.REWRITE, 8));
    }

    @Test
    void touchesAreSavedKeptThroughFittingAndCarriedByForging() {
        RankTraits t = new RankTraits(Rite.NONE, "", Grafts.HIVE_SIGHT);
        assertTrue(t.hasGraft());
        assertEquals(Grafts.HIVE_SIGHT, t.fitted(Rarity.COMMON).graft());
        assertFalse(new RankTraits(Rite.NONE, "", "nonsense").hasGraft());
        assertFalse(Grafts.touchable(t));
        assertTrue(Grafts.touchable(RankTraits.NONE));
        RelicGenome plain = new com.jams.relicforge.core.generation.RelicGenerator(com.jams.relicforge.core.axis.DefaultAxisPool.create()).generate(Rarity.RARE, 11L, Set.of());
        RelicGenome touched = plain.withRank(plain.rank().withGraft(Grafts.CONDUIT));
        assertEquals(Grafts.CONDUIT, touched.withLevel(5).rank().graft());
        RankTraits forged = RankRules.inherit(List.of(plain, touched), 99L, Rarity.FABLED, List.of());
        assertEquals(Grafts.CONDUIT, forged.graft());
    }

    @Test
    void marksCostMore() {
        assertEquals(1, Grafts.attentionRate(0));
        assertEquals(1, Grafts.attentionRate(1));
        assertEquals(1.25 * 1.25, Grafts.attentionRate(2), 1e-9);
        for (int s : new int[]{0, 50, 125, 400}) assertTrue(Grafts.markedHit(s) > 1);
        for (int tier = 1; tier < 100; tier++) assertTrue(Grafts.reclaimedChance(tier) >= 0.25 && Grafts.reclaimedChance(tier) <= 0.5);
        assertTrue(Grafts.known(Grafts.roll(5)));
    }
}
