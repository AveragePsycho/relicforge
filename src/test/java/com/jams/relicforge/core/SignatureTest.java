package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureGenerator;
import com.jams.relicforge.core.signature.SignatureParts;
import com.jams.relicforge.core.signature.SignatureState;
import com.jams.relicforge.core.signature.SignatureText;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf50 signatures: composition, determinism, balance and the stack rules. */
class SignatureTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    private RelicGenome relic(Rarity r, long seed) {
        return gen.generate(r, Seeds.mix(seed), Set.of());
    }

    @Test
    void everyRelicHasOneAndItIsDeterministic() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 300; seed++) {
                RelicGenome a = relic(r, seed), b = relic(r, seed);
                assertNotNull(a.signature());
                assertFalse(a.signature().inert(), a.toString());
                assertEquals(a.signature(), b.signature());
                assertFalse(a.signature().name().isBlank());
                // Levelling and potency don't change it.
                assertEquals(a.signature(), a.withLevel(7).signature());
                assertEquals(a.signature(), a.withPotency(1.1).signature());
            }
        }
    }

    @Test
    void depthGrowsWithRarity() {
        for (long seed = 0; seed < 4000; seed++) {
            // A lone rite (rf63) or a tenet (rf119) has no stacks at all; RiteTest and TenetTest cover those.
            final long sd = seed;
            if (Arrays.stream(Rarity.values()).anyMatch(r -> !relic(r, sd).signature().stacked())) continue;
            Signature c = relic(Rarity.COMMON, seed).signature();
            assertEquals(1, c.facets().size());
            assertFalse(c.hasConsume());
            assertEquals(SignatureParts.STEADY, c.scaling());
            Signature u = relic(Rarity.UNCOMMON, seed).signature();
            assertEquals(1, u.facets().size());
            assertTrue(u.hasConsume());
            Signature f = relic(Rarity.FABLED, seed).signature();
            assertEquals(2, f.facets().size());
            assertNotEquals(f.facets().get(0).kind(), f.facets().get(1).kind());
            assertTrue(f.twist().isEmpty());
            Signature m = relic(Rarity.MYTHIC, seed).signature();
            assertFalse(m.twist().isEmpty());
            for (Signature s : List.of(c, u, f, m)) {
                assertTrue(s.maxStacks() >= 3 && s.maxStacks() <= 10, s.describe());
            }
        }
    }

    @Test
    void sidesFollowRoles() {
        int passives = 0, castAfflictions = 0, cast = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 1000; seed++) {
                RelicGenome g = relic(r, seed);
                Signature s = g.signature();
                if (!s.stacked()) continue; // a lone rite (rf63) or a tenet (rf119): no trigger or facets
                List<String> facetKinds = s.affliction() ? SignatureParts.AFFLICTION_FACETS : SignatureParts.BLESSING_FACETS;
                for (Signature.Facet f : s.facets()) assertTrue(facetKinds.contains(f.kind()), s.describe());
                List<String> triggers = s.affliction() ? SignatureParts.AFFLICTION_TRIGGERS : SignatureParts.BLESSING_TRIGGERS;
                assertTrue(triggers.contains(s.trigger()), s.describe());
                if (s.hasConsume()) {
                    List<String> consumes = s.affliction() ? SignatureParts.AFFLICTION_CONSUMES : SignatureParts.BLESSING_CONSUMES;
                    assertTrue(consumes.contains(s.consume()), s.describe());
                }
                if (!g.hasDelivery()) {
                    assertTrue(s.blessing(), "a pure boon relic can't afflict anything: " + s.describe());
                    passives++;
                } else if (!g.isPassive()) {
                    cast++;
                    if (s.affliction()) castAfflictions++;
                }
            }
        }
        assertTrue(passives > 0);
        double share = (double) castAfflictions / cast;
        assertTrue(share > 0.62 && share < 0.78, "cast relics are mostly afflictions: " + share);
    }

    @Test
    void combinationsAreVariedAndEveryPartTurnsUp() {
        Set<String> shapes = new HashSet<>(), names = new HashSet<>(), parts = new HashSet<>();
        int n = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 1000; seed++) {
                Signature s = relic(r, seed).signature();
                shapes.add(s.describe());
                names.add(s.name());
                parts.add(s.trigger());
                parts.add(s.consume());
                parts.add(s.scaling());
                parts.add(s.decay());
                parts.add(s.twist());
                for (Signature.Facet f : s.facets()) parts.add(f.kind());
                n++;
            }
        }
        for (List<String> all : List.of(SignatureParts.AFFLICTION_TRIGGERS, SignatureParts.BLESSING_TRIGGERS,
                SignatureParts.AFFLICTION_FACETS, SignatureParts.BLESSING_FACETS, SignatureParts.AFFLICTION_CONSUMES,
                SignatureParts.BLESSING_CONSUMES, SignatureParts.SCALINGS, SignatureParts.TWISTS)) {
            for (String p : all) assertTrue(parts.contains(p), "never rolled: " + p);
        }
        assertTrue(shapes.size() > n * 0.6, "distinct shapes " + shapes.size() + " of " + n);
        assertTrue(names.size() > 150, "distinct names " + names.size());
    }

    @Test
    void elementsFlavourTheParts() {
        // Ice relics lean on slow and seize; blood relics on leech and siphon.
        Map<String, Integer> ice = new HashMap<>(), any = new HashMap<>();
        int iceN = 0, anyN = 0;
        for (long seed = 0; seed < 4000; seed++) {
            Signature s = SignatureGenerator.generate(Seeds.mix(seed), Rarity.RARE, List.of("active"), List.of("ice"), true);
            Signature t = SignatureGenerator.generate(Seeds.mix(seed), Rarity.RARE, List.of("active"), List.of("psychic"), true);
            if (s.affliction() && s.stacked()) {
                iceN++;
                ice.merge(s.facets().get(0).kind(), 1, Integer::sum);
                ice.merge(s.consume(), 1, Integer::sum);
            }
            if (t.affliction() && t.stacked()) {
                anyN++;
                any.merge(t.facets().get(0).kind(), 1, Integer::sum);
                any.merge(t.consume(), 1, Integer::sum);
            }
        }
        assertTrue(ice.getOrDefault("slow", 0) / (double) iceN > 2 * any.getOrDefault("slow", 0) / (double) anyN);
        assertTrue(ice.getOrDefault("seize", 0) > 0);
        Signature frost = null;
        for (long seed = 0; frost == null && seed < 5000; seed++) {
            Signature s = SignatureGenerator.generate(seed, Rarity.COMMON, List.of("active"), List.of("ice"), true);
            if (s.name().equals("Creeping Frost")) frost = s;
        }
        assertNotNull(frost, "the book-style name turns up");
        assertEquals("slow", frost.facets().get(0).kind());
        Signature voids = null;
        for (long seed = 0; voids == null && seed < 20000; seed++) {
            Signature s = SignatureGenerator.generate(seed, Rarity.UNCOMMON, List.of("passive"), List.of("void"), false);
            if (s.name().equals("Void's Blessing")) voids = s;
        }
        assertNotNull(voids);
        assertEquals("guard", voids.consume());
    }

    @Test
    void everySignatureSpendsItsBudgetAndRespectsTheCaps() {
        Map<Rarity, Double> mean = new HashMap<>();
        for (Rarity r : Rarity.values()) {
            double sum = 0;
            int n = 0;
            for (long seed = 0; seed < 2000; seed++) {
                Signature s = relic(r, seed).signature();
                if (!s.stacked()) continue; // a lone rite (rf63) or a tenet (rf119) has the whole budget
                double used = SignatureGenerator.budgetUsed(s, r);
                assertTrue(used <= 1.0005, "over budget " + used + ": " + s);
                assertTrue(used >= 0.6, "caps trimmed too much " + used + ": " + s);
                for (Signature.Facet f : s.facets()) {
                    assertTrue(f.atFull() > 0 && f.atFull() <= SignatureParts.FACET_CAP.get(f.kind()), s.toString());
                }
                if (s.hasConsume()) {
                    assertTrue(s.consumePower() > 0 && s.consumePower() <= SignatureParts.CONSUME_CAP.get(s.consume()), s.toString());
                }
                // Absolute power: what it delivers over a build, in budget units (a twist counts at its cost).
                double full = SignatureParts.BUDGET[r.ordinal()] * SignatureParts.TRIGGER_RATE.get(s.trigger());
                double power = s.twist().isEmpty() ? used * full
                        : used * full * (1 - SignatureParts.TWIST_COST) + full * SignatureParts.TWIST_COST;
                sum += power;
                n++;
            }
            mean.put(r, sum / n);
        }
        for (Rarity r : Rarity.values()) {
            if (r == Rarity.COMMON) continue;
            Rarity lower = Rarity.values()[r.ordinal() - 1];
            assertTrue(mean.get(r) > mean.get(lower), r + " should be stronger than " + lower + ": " + mean);
        }
    }

    @Test
    void scalingsFillToFullAndAreWeightedFairly() {
        for (String sc : SignatureParts.SCALINGS) {
            for (int max = 3; max <= 10; max++) {
                assertEquals(0, SignatureParts.fill(sc, 0, max));
                assertEquals(1, SignatureParts.fill(sc, max, max), 1e-9);
                double prev = 0;
                for (int k = 1; k <= max; k++) {
                    double f = SignatureParts.fill(sc, k, max);
                    assertTrue(f >= prev, sc + " never shrinks with more stacks");
                    prev = f;
                }
            }
        }
        assertEquals(0, SignatureParts.fill(SignatureParts.DORMANT, 2, 6));
        assertTrue(SignatureParts.fill(SignatureParts.DORMANT, 3, 6) > 0);
        assertTrue(SignatureParts.fill(SignatureParts.WANING, 1, 6) > SignatureParts.fill(SignatureParts.STEADY, 1, 6));
        assertTrue(SignatureParts.fill(SignatureParts.BUILDING, 1, 6) < SignatureParts.fill(SignatureParts.STEADY, 1, 6));
        assertEquals(1, SignatureParts.scalingWeight(SignatureParts.STEADY, 6), 1e-9);
        assertTrue(SignatureParts.scalingWeight(SignatureParts.WANING, 6) > 1);
        assertTrue(SignatureParts.scalingWeight(SignatureParts.DORMANT, 6) < 1);
    }

    private static Signature sig(String decay, String twist, int max) {
        return new Signature(1, "Test", Signature.Side.BLESSING, "void", "struck", List.of(new Signature.Facet("ward", 0.2)),
                "guard", 0.6, SignatureParts.STEADY, decay, max, 100, twist);
    }

    @Test
    void stacksGainFadeDripAndConsume() {
        Signature fade = sig(SignatureParts.FADE, "", 3);
        SignatureState st = new SignatureState();
        assertEquals(0, st.gain(fade, 1, 0));
        assertEquals(-1, st.gain(fade, 1, 3), "too soon after the last gain");
        assertEquals(1, st.gain(fade, 1, SignatureState.GAIN_GAP));
        st.gain(fade, 5, 100);
        assertEquals(3, st.stacks(), "capped");
        assertTrue(st.full(fade));
        for (int t = 0; t < 99; t++) assertFalse(st.tick(fade));
        assertTrue(st.tick(fade));
        assertEquals(0, st.stacks(), "fade: all at once");

        Signature drip = sig(SignatureParts.DRIP, "", 3);
        SignatureState d = new SignatureState();
        d.gain(drip, 3, 0);
        for (int t = 0; t < 100; t++) d.tick(drip);
        assertEquals(2, d.stacks(), "drip: one at a time");
        for (int t = 0; t < SignatureParts.DRIP_TICKS; t++) d.tick(drip);
        assertEquals(1, d.stacks());

        assertEquals(1, d.consume(drip));
        assertTrue(d.expired());

        Signature linger = sig(SignatureParts.FADE, SignatureParts.LINGER, 6);
        SignatureState l = new SignatureState();
        l.add(linger, 6);
        assertEquals(3, l.consume(linger));
        assertEquals(3, l.stacks(), "linger keeps half");
        assertEquals(2, sig(SignatureParts.FADE, SignatureParts.SURGE, 6).gainPerTrigger());
    }

    @Test
    void valueFollowsStacksAndScaling() {
        Signature s = sig(SignatureParts.FADE, "", 4);
        assertEquals(0, s.value("ward", 0));
        assertEquals(0.1, s.value("ward", 2), 1e-9);
        assertEquals(0.2, s.value("ward", 4), 1e-9);
        assertEquals(0.2, s.value("ward", 9), 1e-9, "never past full");
        assertEquals(0, s.value("fervor", 4));
    }

    @Test
    void savedSignaturesSurviveAndOldRelicsGetOne() {
        RelicGenome g = relic(Rarity.RARE, 42);
        Signature custom = sig(SignatureParts.FADE, "", 5);
        RelicGenome saved = new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(),
                g.motifs(), g.modifiers(), g.elements(), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), custom);
        assertEquals(custom, saved.signature(), "a saved signature is kept, not re-rolled");
        assertEquals(custom, saved.withLevel(3).signature());
        RelicGenome old = new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(),
                g.motifs(), g.modifiers(), g.elements(), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon());
        assertEquals(g.signature(), old.signature(), "a relic saved before signatures gets its own from the seed");
    }

    @Test
    void forgedRelicsGetTheirOwn() {
        Fusion fusion = new Fusion(pool);
        RelicGenome a = relic(Rarity.UNCOMMON, 1), b = relic(Rarity.UNCOMMON, 2);
        RelicGenome forged = fusion.fuse(List.of(a, b), 7L);
        assertNotNull(forged.signature());
        assertEquals(forged.signature(), fusion.fuse(List.of(b, a), 7L).signature());
        assertNotEquals(a.signature(), forged.signature());
    }

    @Test
    void everyLineHasText() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 400; seed++) {
                Signature s = relic(r, seed).signature();
                for (SignatureText.Line line : SignatureText.explain(s, 40)) {
                    assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                }
            }
        }
    }
}
