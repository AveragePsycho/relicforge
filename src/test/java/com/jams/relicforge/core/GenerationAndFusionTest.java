package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.ForgeOutcome;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GenerationAndFusionTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);
    private final Fusion fusion = new Fusion(pool);
    private final ForgeEvaluator evaluator = new ForgeEvaluator(DefaultAxisPool.synergies());

    @Test
    void generationIsDeterministic() {
        for (Rarity r : Rarity.values()) {
            assertEquals(generator.generate(r, 1234, Set.of()), generator.generate(r, 1234, Set.of()));
        }
    }

    @Test
    void generatedRelicsAreCoherentAndRespectSlots() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 3000; seed++) {
                RelicGenome g = generator.generate(r, Seeds.mix(seed), Set.of());
                assertNull(CoreTestSupport.firstIncoherence(pool, g));
                assertEquals(1, g.level());
                // A pure passive has a boon instead of payloads.
                if (g.hasDelivery()) assertTrue(g.payloads().size() >= 1 && g.payloads().size() <= r.payloadSlots);
                else assertTrue(g.payloads().isEmpty() && !g.boon().isEmpty());
                // rf386: a pure passive's motifs are its boon's own (the minimap's), in their own slots.
                assertTrue(g.motifs().size() <= (g.hasDelivery() ? r.motifSlots : com.jams.relicforge.core.role.Roles.boonMotifSlots(r)));
                assertTrue(g.modifiers().size() <= r.modifierSlots);
                assertEquals(r.elementSlots, g.elements().size());
                assertEquals(2, g.dormant().size());
                assertTrue(g.potency() >= 0.85 && g.potency() < 1.15);
                assertFalse(g.name().isBlank());
            }
        }
    }

    @Test
    void mythicOnlyDeliveryNeverRollsBelowMythic() {
        for (long seed = 0; seed < 3000; seed++) {
            assertNotEquals("domain", generator.generate(Rarity.FABLED, Seeds.mix(seed), Set.of()).delivery());
        }
    }

    @Test
    void generationProducesVariety() {
        Set<String> signatures = new HashSet<>();
        for (long seed = 0; seed < 500; seed++) {
            RelicGenome g = generator.generate(Rarity.RARE, Seeds.mix(seed), Set.of());
            signatures.add(g.delivery() + g.payloads() + g.motifs() + g.modifiers() + g.elements());
        }
        assertTrue(signatures.size() > 400, "only " + signatures.size() + " distinct rare relics in 500 rolls");
    }

    @Test
    void affinitySteersGeneration() {
        int fireWith = 0, fireWithout = 0;
        for (long seed = 0; seed < 2000; seed++) {
            if (generator.generate(Rarity.COMMON, Seeds.mix(seed), Set.of("element:fire")).elements().contains("fire")) fireWith++;
            if (generator.generate(Rarity.COMMON, Seeds.mix(seed), Set.of()).elements().contains("fire")) fireWithout++;
        }
        assertTrue(fireWith > fireWithout * 2, "affinity " + fireWith + " vs none " + fireWithout);
    }

    @Test
    void shardsRequireTenOfOneRarityAndIgnoreOrder() {
        List<RelicGenerator.Shard> shards = new ArrayList<>();
        for (int i = 0; i < 10; i++) shards.add(new RelicGenerator.Shard(Seeds.mix(i), Rarity.UNCOMMON, Set.of("element:ice")));
        RelicGenome a = generator.fromShards(shards);
        List<RelicGenerator.Shard> reversed = new ArrayList<>(shards);
        java.util.Collections.reverse(reversed);
        assertEquals(a, generator.fromShards(reversed));
        assertEquals(Rarity.UNCOMMON, a.rarity());

        assertThrows(IllegalArgumentException.class, () -> generator.fromShards(shards.subList(0, 9)));
        List<RelicGenerator.Shard> mixed = new ArrayList<>(shards);
        mixed.set(0, new RelicGenerator.Shard(1, Rarity.RARE, Set.of()));
        assertThrows(IllegalArgumentException.class, () -> generator.fromShards(mixed));
    }

    @Test
    void rarityPromotionMatchesCanonExamples() {
        // Bleach Bolt (U) + Molotov (U) -> Bleach Blaze (R)
        assertEquals(Rarity.RARE, Fusion.resultRarity(List.of(relic(Rarity.UNCOMMON, 1), relic(Rarity.UNCOMMON, 2))));
        // Hydrokinesis: C + U + R + R -> Fabled
        assertEquals(Rarity.FABLED, Fusion.resultRarity(List.of(relic(Rarity.COMMON, 1), relic(Rarity.UNCOMMON, 2),
                relic(Rarity.RARE, 3), relic(Rarity.RARE, 4))));
        // One Rare with lesser inputs stays Rare
        assertEquals(Rarity.RARE, Fusion.resultRarity(List.of(relic(Rarity.COMMON, 1), relic(Rarity.RARE, 2))));
        // Mythic caps
        assertEquals(Rarity.MYTHIC, Fusion.resultRarity(List.of(relic(Rarity.MYTHIC, 1), relic(Rarity.MYTHIC, 2))));
    }

    @Test
    void fusionIsOrderIndependentAndSaltedPerWorld() {
        for (long s = 0; s < 300; s++) {
            RelicGenome a = relic(Rarity.UNCOMMON, s * 3 + 1);
            RelicGenome b = relic(Rarity.RARE, s * 3 + 2).withLevel(5);
            RelicGenome c = relic(Rarity.RARE, s * 3 + 3).withLevel(2);
            RelicGenome abc = fusion.fuse(List.of(a, b, c), 99);
            assertEquals(abc, fusion.fuse(List.of(c, a, b), 99));
            assertEquals(abc, fusion.fuse(List.of(b, c, a), 99));
            assertNotEquals(abc.seed(), fusion.fuse(List.of(a, b, c), 100).seed());

            assertEquals(Rarity.FABLED, abc.rarity());
            assertEquals(2, abc.level()); // (1 + 5 + 2) / 3
            assertEquals(3, abc.lineage().size());
            assertNull(CoreTestSupport.firstIncoherence(pool, abc));
        }
    }

    @Test
    void fusionInheritsSharedEntries() {
        int inherited = 0, trials = 500;
        for (long s = 0; s < trials; s++) {
            RelicGenome a = relic(Rarity.COMMON, s * 2 + 1);
            RelicGenome b = relic(Rarity.COMMON, s * 2 + 2);
            RelicGenome out = fusion.fuse(List.of(a, b), 0);
            if (out.delivery().equals(a.delivery()) || out.delivery().equals(b.delivery())) inherited++;
            assertTrue(out.elements().stream().allMatch(e -> a.elements().contains(e) || b.elements().contains(e)),
                    "elements must come from the inputs");
        }
        assertEquals(trials, inherited);
    }

    @Test
    void forgeDialHasASweetSpot() {
        List<RelicGenome> inputs = List.of(withElements(Rarity.UNCOMMON, 1, "water"), withElements(Rarity.UNCOMMON, 2, "ice"));
        double target = evaluator.targetMana(inputs);
        assertEquals(ForgeOutcome.SUCCESS, evaluator.evaluate(inputs, target).outcome());
        assertEquals(ForgeOutcome.OVER_INFUSED, evaluator.evaluate(inputs, target * 2).outcome());
        assertEquals(ForgeOutcome.UNDER_INFUSED, evaluator.evaluate(inputs, target * 0.5).outcome());
        assertEquals(0.0, evaluator.evaluate(inputs, target).deviation(), 1e-9);
    }

    @Test
    void forgeStructuralFailures() {
        List<RelicGenome> fireIce = List.of(withElements(Rarity.COMMON, 1, "fire"), withElements(Rarity.COMMON, 2, "ice"));
        assertEquals(ForgeOutcome.UNSTABLE, evaluator.evaluate(fireIce, evaluator.targetMana(fireIce)).outcome());

        List<RelicGenome> spread = List.of(withElements(Rarity.COMMON, 1, "water"), withElements(Rarity.FABLED, 2, "ice"));
        assertEquals(ForgeOutcome.DESTABILIZED, evaluator.evaluate(spread, evaluator.targetMana(spread)).outcome());

        // Two Rares promote to Fabled, but water + force have no synergy to hold it together.
        List<RelicGenome> weak = List.of(withElements(Rarity.RARE, 1, "water"), withElements(Rarity.RARE, 2, "force"));
        assertEquals(ForgeOutcome.PARTIAL_FORMATION, evaluator.evaluate(weak, evaluator.targetMana(weak)).outcome());

        List<RelicGenome> strong = List.of(withElements(Rarity.RARE, 1, "water"), withElements(Rarity.RARE, 2, "ice"));
        assertEquals(ForgeOutcome.SUCCESS, evaluator.evaluate(strong, evaluator.targetMana(strong)).outcome());
    }

    @Test
    void levelShiftsUnlockDormantEntries() {
        for (long s = 0; s < 500; s++) {
            RelicGenome g = relic(Rarity.RARE, s);
            RelicGenome at10 = g.withLevel(10);
            int base = g.activeMotifs().size() + g.activeModifiers().size();
            int unlocked = at10.activeMotifs().size() + at10.activeModifiers().size();
            long addEntries = g.dormant().stream().filter(m -> m.kind() == com.jams.relicforge.core.relic.Mutation.Kind.ADD_ENTRY).count();
            assertEquals(base + addEntries, unlocked);
        }
    }

    private RelicGenome relic(Rarity r, long seed) {
        return generator.generate(r, Seeds.mix(seed), Set.of());
    }

    private RelicGenome withElements(Rarity r, long seed, String... elements) {
        RelicGenome g = relic(r, seed);
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(), g.motifs(),
                g.modifiers(), List.of(elements), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon());
    }
}
