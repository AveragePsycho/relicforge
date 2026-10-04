package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ComposedRiteKind;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.rite.PocketRealmRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteData;
import com.jams.relicforge.core.rite.RiteKind;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureGenerator;
import com.jams.relicforge.core.signature.SignatureText;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf58 rites: which relics get which, how they're composed, explained, loaded from data and bound by tags. */
class RiteTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static String lang() throws Exception {
        return new String(RiteTest.class.getResourceAsStream("/assets/relicforge/lang/en_us.json").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void riteDeliveriesAlwaysPerformTheirRite() {
        for (long seed = 0; seed < 300; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite fold = relic(seed, r, "fold", List.of("haste"), List.of(), List.of(), List.of("spatial")).signature().rite();
                assertEquals(PocketRealmRite.ID, fold.kind());
                assertEquals(Rite.CAST, fold.trigger());
            }
            for (Rarity r : Rarity.values()) {
                Rite raise = relic(seed, r, "raise_dead", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature().rite();
                assertEquals(NecromancyRite.ID, raise.kind());
                assertEquals(Rite.CAST, raise.trigger());
            }
        }
        // The deliveries can't roll below their rite's rarity, so a fold never comes without its fort.
        AxisEntry fold = pool.require(AxisType.DELIVERY, "fold");
        assertTrue(fold.minRarity().atLeast(Rites.get(PocketRealmRite.ID).orElseThrow().minRarity()));
        assertEquals(Set.of(PocketRealmRite.ID), Rites.castKinds("fold"));
        assertEquals(Set.of(NecromancyRite.ID), Rites.castKinds("raise_dead"));
        assertTrue(Rites.castKinds("bolt").isEmpty());
    }

    @Test
    void bindingEntriesBringTheirRite() {
        for (long seed = 0; seed < 200; seed++) {
            Rite viaPayload = relic(seed, Rarity.COMMON, "bolt", List.of("reanimate"), List.of(), List.of(), List.of("fire")).signature().rite();
            assertEquals(NecromancyRite.ID, viaPayload.kind());
            assertNotEquals(Rite.CAST, viaPayload.trigger(), "a bolt doesn't raise on cast");
            Rite viaMotif = relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of("legion"), List.of(), List.of("ice")).signature().rite();
            assertEquals(NecromancyRite.ID, viaMotif.kind());
        }
    }

    @Test
    void unboundRelicsBelowRareNeverGetOne() {
        for (long seed = 0; seed < 500; seed++) {
            for (Rarity r : List.of(Rarity.COMMON, Rarity.UNCOMMON)) {
                Signature s = relic(seed, r, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature();
                assertTrue(s.rite().none(), s.describe());
            }
        }
    }

    @Test
    void affinityIsOccasionalAndScalesWithTheLean() {
        int necrotic = 0, blood = 0, ice = 0, n = 3000;
        for (long seed = 0; seed < n; seed++) {
            if (!relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature().rite().none()) necrotic++;
            if (!relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("blood")).signature().rite().none()) blood++;
            if (!relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("ice")).signature().rite().none()) ice++;
        }
        double nShare = necrotic / (double) n, bShare = blood / (double) n;
        assertTrue(nShare > 0.12 && nShare < 0.28, "necrotic " + nShare);
        assertTrue(bShare > 0.02 && bShare < 0.09, "blood " + bShare);
        assertEquals(0, ice, "nothing leans an ice relic toward a rite");
    }

    @Test
    void aRiteTakesItsShareOfTheBudgetAndNamesTheSignature() {
        for (long seed = 0; seed < 300; seed++) {
            Signature plain = relic(seed, Rarity.FABLED, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("ice")).signature();
            Signature fort = relic(seed, Rarity.FABLED, "fold", List.of("haste"), List.of(), List.of(), List.of("ice")).signature();
            assertTrue(plain.rite().none());
            assertTrue(fort.name().startsWith("The "), fort.name());
            Rarity r = Rarity.FABLED;
            double used = SignatureGenerator.budgetUsed(fort, r);
            assertTrue(used <= 1.0001, fort.describe() + " uses " + used);
        }
    }

    @Test
    void realmNumbersGrowWithRarityAndStayInBounds() {
        int rareMax = 0, mythicMin = Integer.MAX_VALUE;
        Set<String> shapes = new HashSet<>();
        for (long seed = 0; seed < 400; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                List<String> mods = seed % 2 == 0 ? List.of() : List.of("spacious");
                Rite rite = relic(seed, r, "fold", List.of("haste"), List.of(), mods, List.of("spatial")).signature().rite();
                var spec = com.jams.relicforge.core.realm.RealmSpec.of(rite);
                assertTrue(spec.width() <= 25 && spec.depth() <= 25 && spec.height() <= 16, rite.describe());
                assertEquals(1, spec.width() % 2);
                shapes.add(spec.shape());
                if (mods.isEmpty() && r == Rarity.RARE) rareMax = Math.max(rareMax, spec.width());
                if (mods.isEmpty() && r == Rarity.MYTHIC) mythicMin = Math.min(mythicMin, spec.width());
                assertEquals(r == Rarity.MYTHIC, spec.anywhere());
            }
        }
        assertTrue(rareMax < mythicMin);
        assertEquals(Set.of("tent", "box", "dome"), shapes);
    }

    @Test
    void necromancyNumbersFollowRarityAndModifiers() {
        for (long seed = 0; seed < 300; seed++) {
            Rite c = relic(seed, Rarity.COMMON, "raise_dead", List.of("burst_damage"), List.of(), List.of(), List.of()).signature().rite();
            Rite m = relic(seed, Rarity.MYTHIC, "raise_dead", List.of("burst_damage"), List.of(), List.of("mass_grave"), List.of()).signature().rite();
            var cs = com.jams.relicforge.core.summon.ThrallSpec.of(c);
            var ms = com.jams.relicforge.core.summon.ThrallSpec.of(m);
            assertEquals(1, cs.thralls());
            assertEquals(5, ms.thralls());
            assertTrue(cs.power() < ms.power());
            assertTrue(ms.power() <= com.jams.relicforge.core.summon.ThrallSpec.MAX_POWER);
            assertEquals(0, cs.grafts());
            assertTrue(ms.grafts() > 0 && !ms.perk().isEmpty());
        }
    }

    @Test
    void everyRiteLineHasText() throws Exception {
        String lang = lang();
        int lines = 0;
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : Rarity.values()) {
                List<RelicGenome> relics = List.of(
                        relic(seed, r, "raise_dead", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")),
                        relic(seed, r, "bolt", List.of("reanimate"), List.of(), List.of(), List.of("necrotic")),
                        relic(seed, r, "bolt", List.of("stacking_affliction"), List.of(), List.of(), List.of("spatial")),
                        relic(seed, r, "fold", List.of("haste"), List.of(), List.of(), List.of("spatial")));
                for (RelicGenome g : relics) {
                    for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                        assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                        lines++;
                    }
                }
            }
        }
        assertTrue(lines > 1000);
        // Every trigger and perk, explicitly.
        for (String t : List.of(Rite.KILL, Rite.MARKED, Rite.CONSUME, Rite.CAST)) {
            assertTrue(lang.contains("\"rite.relicforge.composed.generic." + t + "\""));
        }
        for (String p : NecromancyRite.PERKS) assertTrue(lang.contains("\"rite.relicforge.necromancy.perk." + p + "\""));
    }

    // --- data-defined rites ----------------------------------------------------------------------

    @Test
    void composedRitesRollTheirParametersAndFillThemIn() {
        ComposedRiteKind rift = (ComposedRiteKind) Rites.get("sundering_rift").orElseThrow();
        for (long seed = 0; seed < 200; seed++) {
            RelicGenome g = relic(seed, Rarity.MYTHIC, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("spatial"));
            var ctx = Rites.context(g.seed(), g.rarity(), g.roles(), g.elements(), Signature.Side.AFFLICTION, "bolt", List.of("bolt"));
            Rite r = rift.compose(ctx, new com.jams.relicforge.core.random.SeededRandom(seed), 1.75);
            double radius = r.num("radius", -1), seconds = r.num("seconds", -1);
            assertTrue(radius >= 3 && radius <= 5, r.describe());
            assertTrue(seconds >= 1.5 + 0.5 * 4 - 0.25 - 1e-9 && seconds <= 1.5 + 0.5 * 4 + 0.25 + 1e-9, r.describe());
            List<EffectSpec> fx = rift.effects(r, r.trigger());
            assertEquals(radius, fx.get(0).num("radius", -1));
            assertEquals(seconds, fx.get(0).num("seconds", -1));
            String text = (String) rift.explain(r, "the Sundering Rift", 40).get(0).args().get(0);
            assertFalse(text.contains("$"), text);
        }
        // Grave bloom's nested effects are filled in too.
        ComposedRiteKind bloom = (ComposedRiteKind) Rites.get("grave_bloom").orElseThrow();
        Rite r = new Rite("grave_bloom", Rite.KILL, Map.of("radius", 3.5, "share", 0.4, "seconds", 6.0));
        EffectSpec area = bloom.effects(r, Rite.KILL).get(0);
        assertEquals(0.4, area.children().get(0).num("share", -1));
        assertEquals(6.0, area.children().get(1).num("seconds", -1));
    }

    @Test
    void datapacksAddRitesBindThemAndCantReplaceBuiltIns() {
        List<RiteKind> before = Rites.kinds();
        try {
            String json = "{\"min_rarity\": \"common\", \"triggers\": [\"kill\"], \"params\": {\"r\": [2, 2]},"
                    + "\"do\": {\"kill\": [{\"type\": \"burst\", \"radius\": \"$r\", \"share\": 1}]}, \"names\": [\"the Test Rite\"]}";
            var loaded = RiteData.load(List.of(
                    new PoolLoader.RawFile("mypack", "rite/popper.json", json),
                    new PoolLoader.RawFile("mypack", "rite/necromancy.json", json.replace("Test", "Fake")),
                    new PoolLoader.RawFile("mypack", "rite/broken.json", "{nope"),
                    new PoolLoader.RawFile("mypack", "rite/gone.json", json),
                    new PoolLoader.RawFile("mypack", "rite/gone.json", "{\"disabled\": true}")));
            assertEquals(1, loaded.errors().size());
            assertEquals(List.of("mypack:popper", "mypack:necromancy"), loaded.kinds().stream().map(RiteKind::id).toList());
            Rites.installData(loaded.kinds());
            assertTrue(Rites.get("mypack:popper").isPresent());
            assertInstanceOf(NecromancyRite.class, Rites.get(NecromancyRite.ID).orElseThrow(), "a pack can't replace a built-in kind");
            assertTrue(Rites.get("mypack:necromancy").isPresent(), "namespaced, so it doesn't collide");

            // A pack's payload binds it with a rite: tag.
            AxisPool custom = DefaultAxisPool.create();
            custom.add(new AxisEntry("popping", AxisType.PAYLOAD, 5, Rarity.COMMON, Set.of("damage", "rite:mypack:popper"), Set.of(), Set.of(),
                    List.of()));
            Rites.bind(custom);
            Rite r = relic(1, Rarity.COMMON, "bolt", List.of("popping"), List.of(), List.of(), List.of()).signature().rite();
            assertEquals("mypack:popper", r.kind());
            assertEquals(2.0, r.num("r", 0));
            assertTrue(relic(1, Rarity.COMMON, "bolt", List.of("popping"), List.of(), List.of(), List.of()).signature().name()
                    .equals("The Test Rite"));
        } finally {
            Rites.installData(RiteData.shipped());
            Rites.bind(DefaultAxisPool.create());
        }
        assertEquals(before.size(), Rites.kinds().size());
    }

    @Test
    void savedRitesRoundTripTheirParameters() {
        Rite r = Rite.of("x", Rite.KILL, "a", 1, "b", "two", "c", true, "d", List.of(1));
        assertEquals(1.0, r.num("a", 0));
        assertEquals("two", r.str("b", ""));
        assertTrue(r.flag("c"));
        assertFalse(r.params().containsKey("d"), "only numbers and strings are kept");
        assertEquals(r, new Rite(r.kind(), r.trigger(), r.params()));
        assertTrue(Rite.NONE.none());
    }
}
