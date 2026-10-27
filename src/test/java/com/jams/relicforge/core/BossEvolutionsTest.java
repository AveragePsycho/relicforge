package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.fusion.Ascension;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rank.Bargains;
import com.jams.relicforge.core.rank.Evolutions;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Nether/End step 8: boss evolutions (Ashen from the Wither, Knotted from the Dragon). */
class BossEvolutionsTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    private RelicGenome find(Rarity r, java.util.function.Predicate<RelicGenome> want) {
        for (long seed = 0; seed < 4000; seed++) {
            RelicGenome g = generator.generate(r, Seeds.mix(seed), Set.of());
            if (want.test(g)) return g;
        }
        throw new AssertionError("none found");
    }

    @Test
    void savedEvolutionsRead() {
        for (String e : List.of("", "ashen", "ashen:bargain", "ashen:burnout", "ashen:entry:ignite", "knotted", "knotted:-42")) {
            assertTrue(Evolutions.known(e), e);
        }
        for (String e : List.of("ashen:nonsense", "knotted:x", "knotted:1:2", "gilded")) assertFalse(Evolutions.known(e), e);
        assertEquals("", new RankTraits(com.jams.relicforge.core.rite.Rite.NONE, "", "", false, "gilded").evolution());
    }

    @Test
    void onlyRareAndUpAndOnce() {
        RelicGenome common = find(Rarity.COMMON, g -> !g.payloads().isEmpty());
        assertFalse(Evolutions.offerable(common, "wither"));
        assertFalse(Evolutions.offerable(common, "dragon"));
        RelicGenome rare = find(Rarity.RARE, g -> !g.payloads().isEmpty() && g.hasDelivery());
        assertTrue(Evolutions.offerable(rare, "wither"));
        assertTrue(Evolutions.offerable(rare, "dragon"));
        RelicGenome ashen = Evolutions.evolve(rare, "wither");
        assertTrue(Evolutions.unpicked(ashen));
        assertEquals(Evolutions.ASHEN, Evolutions.kind(ashen));
        assertFalse(Evolutions.offerable(ashen, "dragon"), "one evolution per relic, ever");
        assertEquals(Evolutions.KNOTTED, Evolutions.kind(Evolutions.evolve(rare, "dragon")));
    }

    @Test
    void ashenBurnsThePriceButKeepsThePower() {
        RelicGenome g = find(Rarity.FABLED, x -> x.hasDelivery());
        RelicGenome paid = Evolutions.evolve(g.withRank(new RankTraits(g.rank().calamity(), Bargains.FLESH)), "wither");
        assertEquals(Evolutions.BARGAIN, Evolutions.ashenChoices(paid).get(0));
        RelicGenome burnt = Evolutions.burn(paid, Evolutions.BARGAIN);
        assertFalse(burnt.rank().hasBargain(), "the price is gone");
        assertEquals(RankRules.BARGAIN_POWER, RankRules.damageScale(burnt), 1e-9);
        assertEquals(CastProfile.of(paid, pool).damage(), CastProfile.of(burnt, pool).damage(), 1e-6);
        assertFalse(Evolutions.unpicked(burnt));
    }

    @Test
    void ashenBurnsAnEntryToAsh() {
        RelicGenome g = Evolutions.evolve(find(Rarity.RARE, x -> !x.payloads().isEmpty()), "wither");
        String id = g.payloads().get(0);
        RelicGenome burnt = Evolutions.burn(g, Evolutions.ENTRY + ":" + id);
        assertFalse(burnt.payloads().contains(id));
        assertTrue(burnt.payloads().contains(Evolutions.ASH_ENTRY));
        assertEquals(id, Evolutions.burntEntry(burnt));
        var ash = pool.get(AxisType.PAYLOAD, Evolutions.ASH_ENTRY).orElseThrow();
        assertEquals(Provenance.ASHEN, ash.origin(), "never rolled on an ordinary relic");
    }

    @Test
    void ashenBurnsAThirdOfTheBurnout() {
        RelicGenome g = Evolutions.evolve(find(Rarity.MYTHIC, x -> x.rank().hasCalamity()), "wither");
        assertTrue(Evolutions.ashenChoices(g).contains(Evolutions.BURNOUT));
        int before = RankRules.burnoutSeconds(g);
        int after = RankRules.burnoutSeconds(Evolutions.burn(g, Evolutions.BURNOUT));
        assertEquals(Math.round(before * Evolutions.BURNOUT_LEFT), after, 1);
    }

    @Test
    void knottedTiesAPartnerAndSurvivesLevelsAndTheEngine() {
        RelicGenome g = Evolutions.evolve(find(Rarity.RARE, x -> x.hasDelivery()), "dragon");
        RelicGenome partner = find(Rarity.UNCOMMON, x -> !x.payloads().isEmpty() && x.seed() != g.seed());
        assertTrue(Evolutions.tieable(g, partner));
        assertFalse(Evolutions.tieable(g, g));
        RelicGenome tied = Evolutions.tie(g, partner);
        assertEquals(partner.seed(), Evolutions.partner(tied));
        assertEquals(tied.rank().evolution(), tied.withLevel(10).rank().evolution(), "survives levelling");
        RelicGenome up = Ascension.ascend(tied, Map.of(), 7, pool);
        assertEquals(tied.rank().evolution(), up.rank().evolution(), "survives the Apotheosis Engine");
        RankTraits forged = RankRules.inherit(List.of(tied), 99, Rarity.RARE, tied.elements());
        assertFalse(forged.evolved(), "lost on forging");
    }
}
