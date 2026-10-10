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

    private static final Set<String> FABLED_IDS = Set.of("stasis_field", "inversion", "conduit", "usurp", "fault_line", "tidal_wall", "doppelganger", "familiar", "possession", "siege_engine", "slip_stream"); // rf125, rf126, rf127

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
    void blightHasGroundForEveryElementAndRacesTheWayYouLook() {
        for (AxisEntry e : pool.entries(AxisType.ELEMENT)) {
            var spread = com.jams.relicforge.core.rank.BlightCalamity.spread(e.id());
            assertTrue(spread.block().startsWith("minecraft:"), e.id());
            assertEquals(spread.kind() == com.jams.relicforge.core.rank.BlightCalamity.Kind.EAT, spread.block().equals("minecraft:air"), e.id());
        }
        double ahead = com.jams.relicforge.core.rank.BlightCalamity.steer(1, 0, 1, 0);
        double side = com.jams.relicforge.core.rank.BlightCalamity.steer(0, 1, 1, 0);
        double behind = com.jams.relicforge.core.rank.BlightCalamity.steer(-1, 0, 1, 0);
        assertEquals(4, ahead, 1e-9);
        assertEquals(1, side, 1e-9);
        assertEquals(1, behind, 1e-9);
    }

    @Test
    void forgeHeartEatsCoherentlyUpToItsCap() {
        RelicGenome heart = null;
        for (long seed = 0; seed < 20000 && heart == null; seed++) {
            RelicGenome g = generator.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            if (com.jams.relicforge.core.rank.ForgeHeart.is(g)) heart = g;
        }
        assertNotNull(heart, "some Mythic rolls a Forge Heart");
        int eaten = 0;
        for (long seed = 0; seed < 400 && eaten < com.jams.relicforge.core.rank.ForgeHeart.CAP + 2; seed++) {
            RelicGenome food = generator.generate(Rarity.RARE, Seeds.mix(seed + 7), Set.of());
            var meal = com.jams.relicforge.core.rank.ForgeHeart.feed(heart, food, eaten, pool);
            if (eaten >= com.jams.relicforge.core.rank.ForgeHeart.CAP) {
                assertTrue(meal.isEmpty(), "full");
                break;
            }
            if (meal.isEmpty()) continue;
            RelicGenome after = meal.get().after();
            assertNull(CoreTestSupport.firstIncoherence(pool, after), after.toString());
            int before = heart.payloads().size() + heart.motifs().size() + heart.elements().size();
            assertEquals(before + 1, after.payloads().size() + after.motifs().size() + after.elements().size());
            assertEquals(heart.seed(), after.seed());
            heart = after;
            eaten++;
        }
        assertEquals(com.jams.relicforge.core.rank.ForgeHeart.CAP, eaten);
        assertFalse(com.jams.relicforge.core.rank.ForgeHeart.feed(generator.generate(Rarity.RARE, 1, Set.of()), heart, 0, pool).isPresent(),
                "only a Forge Heart eats");
    }

    @Test
    void slipStreamSurfacesAStrideAwayPerBlockWalked() {
        long[] at = com.jams.relicforge.core.rite.SlipStreamRite.surfacing(100, -40, 3, -2.5);
        int k = com.jams.relicforge.core.rite.SlipStreamRite.STRIDE;
        assertEquals(100 + 3 * k, at[0]);
        assertEquals(-40 - Math.round(2.5 * k), at[1]);
        long[] still = com.jams.relicforge.core.rite.SlipStreamRite.surfacing(7, 9, 0, 0);
        assertArrayEquals(new long[]{7, 9}, still);
    }

    @Test
    void siegeEnginesAreTrebuchetsForHeavyElements() {
        for (long seed = 0; seed < 4000; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (!g.delivery().equals("siege_engine")) continue;
            var rite = g.signature().rite();
            assertEquals("siege_engine", rite.kind());
            boolean treb = !g.elements().isEmpty() && com.jams.relicforge.core.rite.SiegeEngineRite.TREBUCHET.contains(com.jams.relicforge.core.element.ElementBook.base(g.elements().get(0)));
            assertEquals(treb ? 1 : 0, rite.integer("kind", -1), g.elements().toString());
            assertTrue(CastProfile.of(g, pool).cooldownTicks() >= CastProfile.SET_PIECE_COOLDOWN);
        }
    }

    @Test
    void twinsComeFromFabledForgesAndShareTheirLead() {
        int pairs = 0, shared = 0, n = 3000;
        for (long seed = 0; seed < n; seed++) {
            assertFalse(com.jams.relicforge.core.rank.Twins.bonded(generator.generate(Rarity.RARE, Seeds.mix(seed), Set.of())));
            RelicGenome g = generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (!com.jams.relicforge.core.rank.Twins.bonded(g)) continue;
            pairs++;
            RelicGenome t = com.jams.relicforge.core.rank.Twins.twinOf(g, generator);
            assertEquals(t, com.jams.relicforge.core.rank.Twins.twinOf(g, generator), "deterministic");
            assertEquals(Rarity.FABLED, t.rarity());
            assertEquals(g.potency(), t.potency(), 1e-9);
            assertNotEquals(g.seed(), t.seed());
            assertNull(CoreTestSupport.firstIncoherence(pool, t), t.toString());
            if (!g.elements().isEmpty() && t.elements().contains(g.elements().get(0))) shared++;
        }
        assertEquals(com.jams.relicforge.core.rank.Twins.CHANCE, pairs / (double) n, 0.03);
        assertTrue(shared > pairs * 0.6, "shared " + shared + " of " + pairs);
    }

    @Test
    void aSharedBlowNeverKillsThePartner() {
        double[] s = com.jams.relicforge.core.rank.Twins.split(10, 20);
        assertArrayEquals(new double[]{5, 5}, s, 1e-9);
        s = com.jams.relicforge.core.rank.Twins.split(10, 3);
        assertArrayEquals(new double[]{8, 2}, s, 1e-9);
        s = com.jams.relicforge.core.rank.Twins.split(10, 0.5);
        assertArrayEquals(new double[]{10, 0}, s, 1e-9);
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
        assertEquals(10, kinds.size()); // rf125: singularity, unbound, pantheon; rf126: blight, second sky; rf127: undoing, behemoth
    }

    @Test
    void aBehemothRisesWithAnyBodyMostlyAndWingedOrSeaAsItsElementsLean() {
        var kind = Calamities.get(com.jams.relicforge.core.rank.BehemothCalamity.ID).orElseThrow();
        java.util.Map<String, Integer> water = new java.util.HashMap<>(), lightning = new java.util.HashMap<>();
        for (long seed = 0; seed < 400; seed++) {
            var w = Calamities.compose(kind, new com.jams.relicforge.core.random.SeededRandom(seed), List.of("water"));
            var l = Calamities.compose(kind, new com.jams.relicforge.core.random.SeededRandom(seed), List.of("lightning"));
            water.merge(com.jams.relicforge.core.rank.BehemothCalamity.body(w), 1, Integer::sum);
            lightning.merge(com.jams.relicforge.core.rank.BehemothCalamity.body(l), 1, Integer::sum);
            assertFalse(Calamities.name(w).isBlank());
        }
        assertTrue(water.getOrDefault("sea", 0) > water.getOrDefault("sky", 0), "water leans to the sea: " + water);
        assertTrue(lightning.getOrDefault("sky", 0) > lightning.getOrDefault("sea", 0), "lightning leans to the sky: " + lightning);
        assertTrue(water.getOrDefault("any", 0) > 0 && lightning.getOrDefault("any", 0) > 0);
        // An old one with no body rides anything; a body named for the sea is named for it.
        assertEquals("any", com.jams.relicforge.core.rank.BehemothCalamity.body(com.jams.relicforge.core.rite.Rite.of("behemoth", "unleash", "seconds", 25)));
        var sea = com.jams.relicforge.core.rank.BehemothCalamity.withBody(Calamities.compose(kind, new com.jams.relicforge.core.random.SeededRandom(1), List.of("earth")),
                "sea", new com.jams.relicforge.core.random.SeededRandom(2));
        assertEquals("sea", com.jams.relicforge.core.rank.BehemothCalamity.body(sea));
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
