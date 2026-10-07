package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rank.Bargains;
import com.jams.relicforge.core.rank.Calamities;
import com.jams.relicforge.core.rank.RankRules;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The rank rules (rf124): Fabled leans and set pieces, Mythic calamities, Bargains, awakening. */
class RankTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);
    private final Fusion fusion = new Fusion(pool);

    private static final Set<String> FABLED_IDS = Set.of("stasis_field", "inversion", "conduit", "usurp", "fault_line", "tidal_wall"); // rf125: fault line, tidal wall

    private boolean carriesFabled(RelicGenome g) {
        return FABLED_IDS.contains(g.delivery()) || g.payloads().stream().anyMatch(FABLED_IDS::contains)
                || g.motifs().stream().anyMatch(FABLED_IDS::contains);
    }

    @Test
    void fabledEntriesAreFabledOnly() {
        for (AxisType axis : List.of(AxisType.DELIVERY, AxisType.PAYLOAD, AxisType.MOTIF)) {
            for (AxisEntry e : pool.entries(axis)) {
                if (FABLED_IDS.contains(e.id())) assertEquals(Rarity.FABLED, e.minRarity(), e.id());
            }
        }
        for (Rarity r : List.of(Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE)) {
            for (long seed = 0; seed < 1500; seed++) assertFalse(carriesFabled(generator.generate(r, Seeds.mix(seed), Set.of())));
        }
    }

    @Test
    void fabledRelicsOftenLeanToTheirOwnPool() {
        int leaning = 0, n = 2000;
        Set<String> seen = new HashSet<>();
        for (long seed = 0; seed < n; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            assertNull(CoreTestSupport.firstIncoherence(pool, g));
            if (carriesFabled(g)) leaning++;
            for (String id : FABLED_IDS) if (carriesFabled(g) && (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id))) seen.add(id);
        }
        // About the lean's chance among delivered relics, plus the odd fresh pick.
        assertTrue(leaning > n * 0.15 && leaning < n * 0.6, "leaning " + leaning);
        assertEquals(FABLED_IDS, seen);
    }

    @Test
    void foresightIsAFabledBoon() {
        assertEquals(Rarity.FABLED, pool.require(AxisType.BOON, "foresight").minRarity());
        for (Rarity r : List.of(Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE)) {
            for (long seed = 0; seed < 1500; seed++) assertFalse("foresight".equals(generator.generate(r, Seeds.mix(seed), Set.of()).boon()));
        }
    }

    @Test
    void legacyRelicsKeepTheirFirstCalamities() {
        for (long seed = 0; seed < 400; seed++) {
            String kind = Calamities.roll(Seeds.mix(seed), Rarity.MYTHIC, List.of("fire"), true).kind();
            assertTrue(Calamities.FIRST.contains(kind), kind);
        }
    }

    @Test
    void everyMythicCarriesACalamityAndNothingBelowDoes() {
        Set<String> kinds = new HashSet<>();
        for (long seed = 0; seed < 600; seed++) {
            RelicGenome m = generator.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            assertTrue(m.rank().hasCalamity());
            assertTrue(Calamities.get(m.rank().calamity().kind()).isPresent());
            assertFalse(Calamities.name(m.rank().calamity()).isBlank());
            kinds.add(m.rank().calamity().kind());
            assertFalse(generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of()).rank().hasCalamity());
        }
        assertEquals(6, kinds.size()); // rf125: singularity, unbound, pantheon
    }

    @Test
    void bargainsOnlyFromFabledUpAtAboutTheirChance() {
        int fabled = 0, n = 2000;
        for (long seed = 0; seed < n; seed++) {
            assertFalse(generator.generate(Rarity.RARE, Seeds.mix(seed), Set.of()).rank().hasBargain());
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (g.rank().hasBargain()) {
                fabled++;
                assertTrue(Bargains.ALL.contains(g.rank().bargain()), g.rank().bargain());
            }
        }
        assertEquals(RankRules.FABLED_BARGAIN_CHANCE, fabled / (double) n, 0.05);
    }

    @Test
    void aBargainBuysDamageAndAwakeningBuysSignature() {
        for (long seed = 0; seed < 400; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (!g.hasDelivery()) continue;
            RelicGenome free = g.withRank(new RankTraits(g.rank().calamity(), ""));
            RelicGenome paid = g.withRank(new RankTraits(g.rank().calamity(), Bargains.FLESH));
            assertEquals(CastProfile.of(free, pool).damage() * RankRules.BARGAIN_POWER, CastProfile.of(paid, pool).damage(), 1e-6);
            assertFalse(RankRules.awakened(g));
            assertTrue(RankRules.awakened(g.withLevel(RankRules.AWAKEN_LEVEL)));
            assertEquals(RankRules.AWAKEN_SIGNATURE, RankRules.signatureScale(g.withLevel(RankRules.AWAKEN_LEVEL)), 1e-9);
            return;
        }
        fail("no delivered Fabled relic");
    }

    @Test
    void setPiecesWaitAtLeastTheirFloor() {
        for (long seed = 0; seed < 3000; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (g.delivery().equals("stasis_field") || g.delivery().equals("inversion")) {
                assertTrue(CastProfile.of(g, pool).cooldownTicks() >= CastProfile.SET_PIECE_COOLDOWN);
                assertFalse(g.signature().rite().none(), "a set piece carries its rite");
                assertEquals(g.delivery().equals("inversion") ? "inversion" : "stasis", g.signature().rite().kind());
            }
        }
    }

    @Test
    void rankSurvivesForgingDeterministically() {
        int carried = 0;
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome a = generator.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            RelicGenome b = generator.generate(Rarity.MYTHIC, Seeds.mix(seed + 7777), Set.of());
            RelicGenome c = generator.generate(Rarity.MYTHIC, Seeds.mix(seed + 9999), Set.of());
            RelicGenome f = fusion.fuse(List.of(a, b, c), 42);
            assertEquals(f, fusion.fuse(List.of(c, b, a), 42));
            if (f.rarity() == Rarity.MYTHIC) {
                assertTrue(f.rank().hasCalamity());
                String k = f.rank().calamity().kind();
                if (k.equals(a.rank().calamity().kind()) || k.equals(b.rank().calamity().kind()) || k.equals(c.rank().calamity().kind())) carried++;
            }
        }
        assertTrue(carried > 0);
    }
}
