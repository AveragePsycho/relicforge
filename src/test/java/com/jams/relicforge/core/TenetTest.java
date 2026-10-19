package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.RelicTags;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureGenerator;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.signature.Tenet;
import com.jams.relicforge.core.signature.TenetBook;
import com.jams.relicforge.core.signature.Tenets;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf119: signatures that build no stacks (brands, vows, bonds, legacies; imprints rf120, auras rf121), sleeping Commons, one stack system per relic. */
class TenetTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    private RelicGenome relic(Rarity r, long seed) {
        return gen.generate(r, Seeds.mix(seed), Set.of());
    }

    private static RelicGenome made(long seed, Rarity r, List<String> roles, String delivery, List<String> payloads, List<String> motifs,
                                    List<String> elements, int level) {
        return new RelicGenome(Seeds.mix(seed), r, level, 1.0, delivery, "", payloads, motifs, List.of(), elements, List.of(), List.of(),
                "Test", roles, "", roles.equals(List.of("passive")) ? "glide" : "");
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void stacksStayTheMostCommonKindAndEveryKindTurnsUp() {
        Map<String, Integer> kinds = new HashMap<>();
        int n = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 1500; seed++) {
                Signature s = relic(r, seed).signature();
                String k = s.hasTenet() ? s.tenet().kind() : s.riteOnly() ? "rite" : "stacked";
                kinds.merge(k, 1, Integer::sum);
                n++;
            }
        }
        double stacked = kinds.getOrDefault("stacked", 0) / (double) n;
        assertTrue(stacked > 0.3 && stacked < 0.5, "stacked share " + stacked + " " + kinds);
        for (String k : Tenet.KINDS) {
            double share = kinds.getOrDefault(k, 0) / (double) n;
            // Each kind sits near 8-9%; 7% leaves room for the seeds shifting when an axis gains entries (vow was at 8.01% at rf202).
            // rf454: the cornerstone rites' deliveries take more signatures as rites, so the rest share a little less.
            assertTrue(share > 0.055 && share < stacked, k + " share " + share + " " + kinds);
        }
    }

    @Test
    void tenetsAreDeterministicNamedExplainedAndCapped() throws Exception {
        String lang = lang();
        Set<String> names = new HashSet<>(), parts = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 800; seed++) {
                RelicGenome g = relic(r, seed);
                Signature s = g.signature();
                assertEquals(s, relic(r, seed).signature());
                if (!s.hasTenet()) continue;
                Tenet t = s.tenet();
                assertFalse(s.stacked(), s.describe());
                assertFalse(s.inert());
                assertFalse(s.name().isBlank());
                assertEquals(t.kind(), s.kindId());
                assertEquals(t.is(Tenet.BRAND), s.affliction(), "a brand harms, the rest are the bearer's");
                names.add(s.name());
                for (SignatureText.Line line : SignatureText.explain(s, 40)) {
                    assertTrue(lang.contains("\"" + line.key() + "\""), "no text for " + line.key());
                }
                assertTrue(lang.contains("\"tooltip.relicforge.signature." + t.kind() + "\""));
                switch (t.kind()) {
                    case Tenet.BRAND -> {
                        parts.add(t.str("effect"));
                        parts.add(t.str("payoff"));
                        assertTrue(t.num("value") > 0 && t.num("value") <= Tenets.BRAND_CAP.get(t.str("effect")), t.describe());
                        assertEquals(r.atLeast(Rarity.UNCOMMON), !t.str("payoff").isEmpty(), t.describe());
                        assertEquals(r.atLeast(Rarity.FABLED), !t.str("effect2").isEmpty(), t.describe());
                        assertEquals(g.hasDelivery() ? "hit" : "blow", t.str("lay"));
                    }
                    case Tenet.VOW -> {
                        parts.add(t.str("oath"));
                        parts.add(t.str("reward"));
                        parts.add(t.str("toll"));
                        assertTrue(t.num("value") > 0 && t.num("value") <= Tenets.REWARD_CAP.get(t.str("reward")), t.describe());
                        if (r == Rarity.COMMON) assertTrue(t.str("toll").isEmpty(), "Commons pay no price");
                    }
                    case Tenet.BOND -> {
                        parts.add(t.str("count"));
                        parts.add(t.str("gift"));
                        parts.add(t.str("echo"));
                        assertTrue(t.num("value") > 0 && t.num("value") <= Tenets.GIFT_CAP.get(t.str("gift")), t.describe());
                        if (!g.isActive()) assertTrue(t.str("echo").isEmpty() || t.str("echo").equals("shelter"), "only a cast relic relays");
                    }
                    case Tenet.LEGACY -> {
                        parts.add(t.str("deed"));
                        parts.add(t.str("growth"));
                        assertTrue(t.num("cap") > 0 && t.num("step") > 0, t.describe());
                        if (!g.isActive()) assertNotEquals("caster", t.str("deed"));
                    }
                    case Tenet.IMPRINT -> {
                        parts.add(t.str("source"));
                        parts.add(t.str("mark"));
                        parts.add(t.str("mark2"));
                        parts.add(t.str("rider"));
                        assertTrue(t.num("value") > 0 && t.num("value") <= Tenets.MARK_CAP.get(t.str("mark")), t.describe());
                        assertTrue(t.num("seconds") >= 6 && t.num("most") >= 3 && t.num("radius") >= 1.5, t.describe());
                        assertEquals(r.atLeast(Rarity.UNCOMMON), !t.str("rider").isEmpty(), t.describe());
                        assertEquals(r.atLeast(Rarity.FABLED), !t.str("mark2").isEmpty(), t.describe());
                        if (!g.hasDelivery()) assertNotEquals("impact", t.str("source"), "a pure boon hits nothing");
                        assertFalse(Tenets.SPENT_MARKS.contains(t.str("mark")) && Tenets.SPENT_MARKS.contains(t.str("mark2")),
                                "two spent marks would only go off together: " + t.describe());
                    }
                    case Tenet.AURA -> {
                        parts.add(t.str("effect"));
                        parts.add(t.str("effect2"));
                        parts.add(t.str("shape"));
                        assertTrue(t.num("value") > 0 && t.num("value") <= Tenets.AURA_CAP.get(t.str("effect")), t.describe());
                        assertEquals(Tenets.AURA_REACH + Tenets.AURA_REACH_STEP * r.ordinal(), t.num("reach"), 1e-9);
                        assertEquals(r.atLeast(Rarity.UNCOMMON), !t.str("shape").isEmpty(), t.describe());
                        assertEquals(r.atLeast(Rarity.FABLED), !t.str("effect2").isEmpty(), t.describe());
                        assertNotEquals(Tenets.AURA_DELIVERY, g.delivery(), "a relic with the aura delivery never rolls an Aura");
                        for (String word : List.of("Aura", "Halo", "Mantle")) assertFalse(s.name().contains(word), s.name());
                    }
                    default -> fail(t.kind());
                }
                assertEquals(r == Rarity.MYTHIC, !t.twist().isEmpty(), t.describe());
            }
        }
        for (List<String> all : List.of(Tenets.BRAND_EFFECTS, Tenets.BRAND_PAYOFFS, Tenets.OATHS, Tenets.REWARDS, Tenets.TOLLS,
                Tenets.COUNTS, Tenets.ECHOES, Tenets.DEEDS, Tenets.SOURCES, Tenets.MARKS, Tenets.RIDERS, Tenets.AURA_EFFECTS, Tenets.SHAPES)) {
            for (String p : all) assertTrue(parts.contains(p), "never rolled: " + p);
        }
        assertTrue(names.size() > 120, "distinct names " + names.size());
    }

    @Test
    void auraDeliveryRelicsNeverRollAnAuraSignature() {
        int auras = 0, others = 0;
        for (long seed = 0; seed < 3000; seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.FABLED)) {
                Signature field = made(seed, r, List.of("active"), "aura", List.of("damage_over_time"), List.of(), List.of("psychic"), 1).signature();
                assertFalse(field.is(Tenet.AURA), "a field around a field: " + field.describe());
                Signature bolt = made(seed, r, List.of("active"), "bolt", List.of("burst_damage"), List.of(), List.of("psychic"), 1).signature();
                if (bolt.is(Tenet.AURA)) auras++;
                if (field.hasTenet()) others++;
            }
        }
        assertTrue(auras > 200, "psychic relics lean to auras: " + auras);
        assertTrue(others > 0);
    }

    @Test
    void auraShapesLiftItUpToItsCeiling() {
        Tenet t = new Tenet(Tenet.AURA, Map.of("reach", 4.0, "effect", "falter", "value", 0.2, "effect2", "hush", "value2", 0.5,
                "shape", "crowded"));
        assertEquals(0.2, Tenets.auraValue(t, "falter", 1), 1e-9);
        assertEquals(0, Tenets.auraValue(t, "warden", 1), 1e-9);
        assertEquals(1, Tenets.shapeBoost(t, 0, 1, 0), 1e-9);
        assertEquals(1 + (Tenets.SHAPE_BOOST - 1) / 3, Tenets.shapeBoost(t, 0, 1, 1), 1e-9);
        assertEquals(Tenets.SHAPE_BOOST, Tenets.shapeBoost(t, 0, 1, 9), 1e-9, "no more past the crowd");
        assertEquals(Tenets.AURA_CEILING.get("hush"), Tenets.auraValue(t, "hush", Tenets.SHAPE_BOOST), 1e-9, "never past the ceiling");
        Tenet still = new Tenet(Tenet.AURA, Map.of("effect", "warden", "value", 0.3, "shape", "still"));
        assertEquals(1, Tenets.shapeBoost(still, Tenets.STILL_SECONDS - 0.5, 1, 0), 1e-9);
        assertEquals(Tenets.SHAPE_BOOST, Tenets.shapeBoost(still, Tenets.STILL_SECONDS, 1, 0), 1e-9);
        Tenet wounded = new Tenet(Tenet.AURA, Map.of("effect", "warden", "value", 0.3, "shape", "wounded"));
        assertEquals(Tenets.SHAPE_BOOST, Tenets.shapeBoost(wounded, 0, 0.3, 0), 1e-9);
        assertEquals(1, Tenets.shapeBoost(wounded, 0, 0.8, 0), 1e-9);
    }

    @Test
    void oneStackSystemPerRelic() {
        for (long seed = 0; seed < 600; seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.MYTHIC)) {
                Signature a = made(seed, r, List.of("active"), "bolt", List.of("stacking_affliction"), List.of(), List.of("water"), 1).signature();
                Signature b = made(seed, r, List.of("active"), "bolt", List.of("burst_damage"), List.of("stack_threshold_payoff"), List.of("ice"), 1)
                        .signature();
                assertFalse(a.stacked(), "a stacking relic rolls no stacked signature: " + a.describe());
                assertFalse(b.stacked(), "a payoff relic rolls no stacked signature: " + b.describe());
            }
        }
    }

    @Test
    void commonsSleepUntilLevelFive() {
        int checked = 0;
        for (long seed = 0; seed < 200; seed++) {
            RelicGenome g = relic(Rarity.COMMON, seed);
            Signature s = g.signature();
            assertTrue(s.asleep(Rarity.COMMON, 1));
            assertTrue(s.asleep(Rarity.COMMON, Signature.WAKE_LEVEL - 1));
            assertFalse(s.asleep(Rarity.COMMON, Signature.WAKE_LEVEL));
            assertFalse(s.asleep(Rarity.UNCOMMON, 1));
            assertEquals(s, g.withLevel(Signature.WAKE_LEVEL).signature(), "waking changes nothing about it");
            checked++;
        }
        assertTrue(checked > 0);
        // Signatures from before rf119 never sleep.
        Signature old = new Signature(4, "Old Frost", Signature.Side.AFFLICTION, "ice", "hit",
                List.of(new Signature.Facet("slow", 0.3)), "", 0, null, null, 4, 100, "");
        assertFalse(old.asleep(Rarity.COMMON, 1));
        assertEquals(5, SignatureGenerator.VERSION);
    }

    private static Signature tenet(String kind, Map<String, Object> params) {
        return Signature.of(SignatureGenerator.VERSION, "T", "", new Tenet(kind, params));
    }

    private static RelicGenome with(long seed, Rarity r, List<String> elements, Signature s) {
        return new RelicGenome(seed, r, 1, 1.0, "bolt", "", List.of("burst_damage"), List.of(), List.of(), elements, List.of(), List.of(),
                "Test", List.of("active"), "", "", s);
    }

    @Test
    void bondsCountTheLoadoutAndGiveToTheirRelic() {
        Signature kin = tenet(Tenet.BOND, Map.of("count", "kindred", "most", 5.0, "gift", "force", "value", 0.5));
        RelicGenome self = with(1, Rarity.RARE, List.of("fire"), kin);
        RelicGenome f1 = with(2, Rarity.RARE, List.of("fire", "ice"), Signature.NONE);
        RelicGenome f2 = with(3, Rarity.RARE, List.of("fire"), Signature.NONE);
        RelicGenome w = with(4, Rarity.RARE, List.of("water"), Signature.NONE);
        List<RelicGenome> all = List.of(self, f1, f2, w);
        assertEquals(2, TenetBook.count(kin.tenet(), self, all, 10));
        assertEquals(0.2, TenetBook.gift(kin.tenet(), 2), 1e-9);

        Signature con = tenet(Tenet.BOND, Map.of("count", "contrast", "most", 5.0, "gift", "haste", "value", 0.3));
        assertEquals(2, TenetBook.count(con.tenet(), with(1, Rarity.RARE, List.of("fire"), con), all, 10), "ice and water");
        Signature sol = tenet(Tenet.BOND, Map.of("count", "solitude", "most", 9.0, "gift", "thrift", "value", 0.3));
        assertEquals(6, TenetBook.count(sol.tenet(), with(1, Rarity.RARE, List.of("fire"), sol), all, 10), "10 slots, 4 held");

        // The gift lands on the bond's own relic only.
        RuleBook book = TenetBook.of(List.of(new TenetBook.Held(self), new TenetBook.Held(f1), new TenetBook.Held(f2), new TenetBook.Held(w)), 10);
        Set<String> mine = RelicTags.of(self, DefaultAxisPool.create()), theirs = RelicTags.of(f1, DefaultAxisPool.create());
        assertEquals(120, book.apply("damage", 100, mine), 1e-9);
        assertEquals(100, book.apply("damage", 100, theirs), 1e-9);

        // Bound (Mythic): what it counts shares the gift.
        Map<String, Object> boundParams = new HashMap<>(kin.tenet().params());
        boundParams.put("twist", Tenets.BOUND);
        RelicGenome bound = with(1, Rarity.MYTHIC, List.of("fire"), tenet(Tenet.BOND, boundParams));
        RuleBook shared = TenetBook.of(List.of(new TenetBook.Held(bound), new TenetBook.Held(f1), new TenetBook.Held(f2)), 10);
        assertEquals(120, shared.apply("damage", 100, RelicTags.of(f1, DefaultAxisPool.create())), 1e-9);
    }

    @Test
    void legaciesGrowInStepsUpToTheirCap() {
        Tenet t = new Tenet(Tenet.LEGACY, Map.of("deed", "slayer", "step", 10.0, "growth", "edge", "per", 0.01, "cap", 0.05));
        assertEquals(5, Tenets.maxSteps(t, ""));
        assertEquals(0, Tenets.steps(t, 9, ""));
        assertEquals(1, Tenets.steps(t, 10, ""));
        assertEquals(0.03, Tenets.grown(t, 34, ""), 1e-9);
        assertEquals(0.05, Tenets.grown(t, 9999, ""), 1e-9, "never past the cap");
        RelicGenome g = with(7, Rarity.RARE, List.of("earth"), Signature.of(5, "L", "earth", t));
        RuleBook book = TenetBook.of(List.of(new TenetBook.Held(g, 34, false, false)), 10);
        assertEquals(103, book.apply("damage", 100, RelicTags.of(g, DefaultAxisPool.create())), 1e-9);
    }

    @Test
    void keptVowsLendThriftAndCelerity() {
        Tenet t = new Tenet(Tenet.VOW, Map.of("oath", "unscathed", "window", 5.0, "reward", "thrift", "value", 0.2, "twist", Tenets.ARDENT));
        RelicGenome g = with(9, Rarity.MYTHIC, List.of("fire"), Signature.of(5, "V", "fire", t));
        Set<String> any = RelicTags.of(with(10, Rarity.RARE, List.of("ice"), Signature.NONE), DefaultAxisPool.create());
        assertEquals(100, TenetBook.of(List.of(new TenetBook.Held(g, 0, false, false)), 10).apply("cost", 100, any), 1e-9, "broken: nothing");
        assertEquals(80, TenetBook.of(List.of(new TenetBook.Held(g, 0, true, false)), 10).apply("cost", 100, any), 1e-9);
        assertEquals(70, TenetBook.of(List.of(new TenetBook.Held(g, 0, true, true)), 10).apply("cost", 100, any), 1e-9, "ardent: half again");
        // A sleeping Common lends nothing.
        RelicGenome common = new RelicGenome(11, Rarity.COMMON, 1, 1.0, "bolt", "", List.of("burst_damage"), List.of(), List.of(), List.of("fire"),
                List.of(), List.of(), "Test", List.of("active"), "", "", Signature.of(5, "V", "fire", t));
        assertTrue(TenetBook.of(List.of(new TenetBook.Held(common, 0, true, true)), 10).isEmpty());
    }
}
