package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.Scaling;
import com.jams.relicforge.core.fusion.Ascension;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Transcendent, the rank above Mythic: a mark on a Mythic, and what the rite keeps and adds. */
class TranscendenceTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    @Test
    void theMarkOnlyStaysOnAMythic() {
        RankTraits t = RankTraits.NONE.transcended();
        assertTrue(t.transcendent());
        assertTrue(t.fitted(Rarity.MYTHIC).transcendent());
        assertFalse(t.fitted(Rarity.FABLED).transcendent());
        RelicGenome fabled = generator.generate(Rarity.FABLED, 3, Set.of());
        assertFalse(Transcendence.is(fabled.withRank(fabled.rank().transcended())));
        // A touch keeps it.
        assertTrue(t.withGraft("").transcendent());
    }

    @Test
    void itReadsOneTierPastMythic() {
        RelicGenome mythic = generator.generate(Rarity.MYTHIC, 7, Set.of());
        assertEquals(4, Transcendence.tier(mythic));
        RelicGenome t = mythic.withRank(mythic.rank().transcended());
        assertEquals(5, Transcendence.tier(t));
        // Data numbers are checked to Mythic and read no further (a pack's bounds hold); the rise is in base damage.
        Map<String, Object> grows = Map.of("base", 4, "per_tier", 1, "max", 20);
        assertEquals(8, Scaling.value(grows, new Scaling.Scale(Transcendence.tier(t), 1)), 1e-9);
        assertTrue(com.jams.relicforge.core.cast.CastProfile.BASE_DAMAGE[5] > com.jams.relicforge.core.cast.CastProfile.BASE_DAMAGE[4]);
    }

    @Test
    void theRiteKeepsEverythingAndOnlyAdds() {
        int grew = 0;
        for (long seed = 1; seed <= 300; seed++) {
            RelicGenome g = generator.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            Map<String, Integer> lean = new HashMap<>();
            for (String k : Ascension.leanKeys(generator.generate(Rarity.MYTHIC, Seeds.mix(seed + 9999), Set.of()), pool)) lean.merge(k, 3, Integer::sum);
            RelicGenome t = Transcendence.ascend(g, lean, seed, pool);
            assertNotNull(t);
            assertTrue(Transcendence.is(t), "marked");
            assertEquals(g.seed(), t.seed());
            assertEquals(g.delivery(), t.delivery());
            assertEquals(g.roles(), t.roles());
            assertEquals(g.signature(), t.signature());
            assertEquals(g.name(), t.name());
            assertEquals(g.rank().calamity(), t.rank().calamity(), "keeps its calamity");
            assertEquals(g.rank().bargain(), t.rank().bargain(), "keeps its price");
            assertEquals(g.payloads(), t.payloads().subList(0, g.payloads().size()));
            assertEquals(g.motifs(), t.motifs().subList(0, g.motifs().size()));
            assertEquals(g.modifiers(), t.modifiers().subList(0, g.modifiers().size()));
            assertEquals(g.elements(), t.elements().subList(0, g.elements().size()));
            assertTrue(t.payloads().size() <= Transcendence.slots(AxisType.PAYLOAD));
            assertTrue(t.motifs().size() <= Transcendence.slots(AxisType.MOTIF));
            assertTrue(t.elements().size() <= Transcendence.slots(AxisType.ELEMENT));
            assertNull(Coherence.firstIncoherence(pool, t), () -> "incoherent: " + t);
            if (t.payloads().size() > g.payloads().size() || t.motifs().size() > g.motifs().size()) grew++;
            // Once only.
            assertNull(Transcendence.ascend(t, lean, seed, pool));
        }
        assertTrue(grew > 200, "most relics gain an entry: " + grew);
        assertNull(Transcendence.ascend(generator.generate(Rarity.FABLED, 5, Set.of()), Map.of(), 1, pool), "only a Mythic transcends");
    }

    @Test
    void itIsNeverForgedFedOrBurnt() {
        RelicGenome mythic = generator.generate(Rarity.MYTHIC, 21, Set.of());
        RelicGenome t = mythic.withRank(mythic.rank().transcended());
        for (Transcendence.Use use : Transcendence.Use.values()) {
            assertTrue(Transcendence.allows(mythic, use));
            assertFalse(Transcendence.allows(t, use), use.name());
        }
    }

    @Test
    void theRitesPriceIsTheAgreedOne() {
        assertEquals(3600, Transcendence.ESSENCE);
        assertEquals(6_000_000L, Transcendence.SPIRE_MANA * Transcendence.SPIRES);
        assertEquals(2_000_000L, Transcendence.RITE_MANA);
        assertEquals(768, Transcendence.SPIRE_DISTANCE);
        assertEquals(4, Transcendence.slots(AxisType.PAYLOAD));
        assertEquals(3, Transcendence.slots(AxisType.MOTIF));
        assertEquals(3, Transcendence.slots(AxisType.MODIFIER));
        assertEquals(4, Transcendence.slots(AxisType.ELEMENT));
    }
}
