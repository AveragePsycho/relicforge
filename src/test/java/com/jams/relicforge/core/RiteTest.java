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
import com.jams.relicforge.core.rite.DominionRite;
import com.jams.relicforge.core.rite.HourglassRite;
import com.jams.relicforge.core.rite.NecromancyRite;
import com.jams.relicforge.core.rite.PocketRealmRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteData;
import com.jams.relicforge.core.rite.RiteKind;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.TempestRite;
import com.jams.relicforge.core.rite.WaygateRite;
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
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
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
            if (!relic(seed, Rarity.RARE, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire")).signature().rite().none()) ice++;
        }
        double nShare = necrotic / (double) n, bShare = blood / (double) n;
        assertTrue(nShare > 0.12 && nShare < 0.28, "necrotic " + nShare);
        // blood leans to dominion, necromancy and (rf454) hemomancy, but stays occasional
        assertTrue(bShare > 0.02 && bShare < 0.2, "blood " + bShare);
        assertEquals(0, ice, "nothing leans a fire relic toward a rite");
    }

    @Test
    void aRiteTakesItsShareOfTheBudgetAndNamesTheSignature() {
        for (long seed = 0; seed < 300; seed++) {
            Signature plain = relic(seed, Rarity.FABLED, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire")).signature();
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
            Signature cSig = relic(seed, Rarity.COMMON, "raise_dead", List.of("burst_damage"), List.of(), List.of(), List.of()).signature();
            Signature mSig = relic(seed, Rarity.MYTHIC, "raise_dead", List.of("burst_damage"), List.of(), List.of("mass_grave"), List.of()).signature();
            var cs = com.jams.relicforge.core.summon.ThrallSpec.of(cSig.rite());
            var ms = com.jams.relicforge.core.summon.ThrallSpec.of(mSig.rite());
            // Standing alone (rf63), one more thrall.
            assertEquals(cSig.riteOnly() ? 2 : 1, cs.thralls());
            assertEquals(mSig.riteOnly() ? 6 : 5, ms.thralls());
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
                        relic(seed, r, "fold", List.of("haste"), List.of(), List.of(), List.of("spatial")),
                        relic(seed, r, "recall", List.of("heal"), List.of(), List.of(), List.of("psychic")),
                        relic(seed, r, "waygate", List.of("haste"), List.of(), List.of(), List.of("spatial")),
                        relic(seed, r, "call_storm", List.of("burst_damage"), List.of(), List.of(), List.of("lightning")),
                        relic(seed, r, "bolt", List.of("dominate"), List.of(), List.of(), List.of("psychic")),
                        relic(seed, r, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("ice")));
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
        for (String t : Rite.TRIGGERS) {
            assertTrue(lang.contains("\"rite.relicforge.composed.generic." + t + "\""));
        }
        for (String p : NecromancyRite.PERKS) assertTrue(lang.contains("\"rite.relicforge.necromancy.perk." + p + "\""));
        for (String p : WaygateRite.PASSAGES) assertTrue(lang.contains("\"rite.relicforge.waygate.passage." + p + "\""));
        assertTrue(lang.contains("\"tooltip.relicforge.signature.rite\""));
        // A boon relic's fatal hourglass.
        for (long seed = 0; seed < 2000; seed++) {
            Signature s = SignatureGenerator.generate(Seeds.mix(seed), Rarity.MYTHIC, List.of("passive"), List.of("psychic"), "", List.of());
            for (SignatureText.Line line : SignatureText.explain(s, 40)) assertTrue(lang.contains("\"" + line.key() + "\""), line.key());
        }
    }

    // --- lone rites and the rf63 kinds -----------------------------------------------------------

    @Test
    void ritesSometimesStandAloneWithNoStacks() {
        int alone = 0, n = 0;
        for (long seed = 0; seed < 600; seed++) {
            for (RelicGenome g : List.of(
                    relic(seed, Rarity.FABLED, "raise_dead", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")),
                    relic(seed, Rarity.RARE, "fold", List.of("haste"), List.of(), List.of(), List.of("spatial")),
                    relic(seed, Rarity.MYTHIC, "call_storm", List.of("burst_damage"), List.of(), List.of(), List.of("lightning")),
                    relic(seed, Rarity.RARE, "bolt", List.of("dominate"), List.of(), List.of(), List.of("fire")))) {
                Signature s = g.signature();
                assertTrue(s.hasRite(), s.describe());
                n++;
                if (!s.riteOnly()) {
                    assertFalse(s.facets().isEmpty(), s.describe());
                    continue;
                }
                alone++;
                assertTrue(s.facets().isEmpty() && s.consume().isEmpty() && s.trigger().isEmpty() && s.twist().isEmpty(), s.describe());
                assertFalse(s.inert());
                assertEquals("rite", s.kindId());
                assertFalse(s.name().isBlank());
                assertNotEquals(Rite.MARKED, s.rite().trigger(), "nothing carries stacks to die with");
                assertNotEquals(Rite.CONSUME, s.rite().trigger(), "no stacks to spend");
                assertEquals(1.0, SignatureGenerator.budgetUsed(s, g.rarity()));
                // Its explanation is the rite's alone.
                for (SignatureText.Line line : SignatureText.explain(s, 40)) assertTrue(line.key().startsWith("rite.relicforge."), line.key());
            }
        }
        double share = alone / (double) n;
        assertTrue(share > Rites.ALONE_CHANCE - 0.07 && share < Rites.ALONE_CHANCE + 0.07, "alone " + share);
        // Relics with no rite never lose their signature: stacks, or a tenet (rf119) in their place.
        for (long seed = 0; seed < 300; seed++) {
            Signature s = relic(seed, Rarity.MYTHIC, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire")).signature();
            assertTrue(s.rite().none() && (!s.facets().isEmpty() || s.hasTenet()));
        }
    }

    @Test
    void aLoneRiteIsStronger() {
        double withStacks = 0, alone = 0;
        int nWith = 0, nAlone = 0;
        for (long seed = 0; seed < 600; seed++) {
            Signature s = relic(seed, Rarity.FABLED, "bolt", List.of("dominate"), List.of(), List.of(), List.of("psychic")).signature();
            assertEquals(DominionRite.ID, s.rite().kind());
            double hp = s.rite().num("max_health", 0);
            if (s.riteOnly()) {
                alone += hp;
                nAlone++;
            } else {
                withStacks += hp;
                nWith++;
            }
        }
        assertTrue(nAlone > 0 && nWith > 0);
        assertTrue(alone / nAlone > 1.4 * withStacks / nWith);
    }

    @Test
    void theNewDeliveriesPerformTheirRites() {
        assertEquals(Set.of(HourglassRite.ID), Rites.castKinds("recall"));
        assertEquals(Set.of(WaygateRite.ID), Rites.castKinds("waygate"));
        assertEquals(Set.of(TempestRite.ID), Rites.castKinds("call_storm"));
        Set<String> passages = new HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite back = relic(seed, r, "recall", List.of("heal"), List.of(), List.of(), List.of("psychic")).signature().rite();
                assertEquals(HourglassRite.ID, back.kind());
                assertEquals(Rite.CAST, back.trigger());
                assertTrue(back.integer("seconds", 0) >= 3 && back.integer("seconds", 0) <= HourglassRite.MAX_SECONDS);
                Rite gate = relic(seed, r, "waygate", List.of("haste"), List.of(), List.of(), List.of("spatial")).signature().rite();
                assertEquals(Rite.CAST, gate.trigger());
                assertTrue(gate.integer("range", 0) >= 24 && gate.integer("range", 0) <= WaygateRite.MAX_RANGE);
                passages.add(WaygateRite.passage(gate));
                Rite storm = relic(seed, r, "call_storm", List.of("burst_damage"), List.of(), List.of(), List.of("lightning")).signature().rite();
                assertEquals(TempestRite.ID, storm.kind());
                assertEquals(Rite.CAST, storm.trigger());
                assertEquals(0, storm.cooldownSeconds(), "a cast has the delivery's cooldown, not the rite's");
            }
        }
        assertEquals(Set.copyOf(WaygateRite.PASSAGES), passages);
        for (AxisEntry e : List.of(pool.require(AxisType.DELIVERY, "recall"), pool.require(AxisType.DELIVERY, "waygate"),
                pool.require(AxisType.DELIVERY, "call_storm"))) {
            assertTrue(e.minRarity().atLeast(Rarity.RARE), e.id());
        }
    }

    @Test
    void dominionFiresOnHitsOrSpentStacks() {
        Set<String> triggers = new HashSet<>();
        for (long seed = 0; seed < 400; seed++) {
            Signature s = relic(seed, Rarity.MYTHIC, "bolt", List.of("dominate"), List.of(), List.of(), List.of("psychic")).signature();
            Rite r = s.rite();
            triggers.add(r.trigger());
            if (r.trigger().equals(Rite.CONSUME)) assertTrue(s.affliction() && !s.riteOnly(), s.describe());
            else assertEquals(Rite.HIT, r.trigger());
            if (r.trigger().equals(Rite.HIT)) assertTrue(r.num("chance", 0) > 0 && r.num("chance", 0) < 0.5);
            assertTrue(r.cooldownSeconds() > 0);
        }
        assertEquals(Set.of(Rite.HIT, Rite.CONSUME), triggers);
    }

    @Test
    void boonRelicsCanCheatDeath() {
        int fatal = 0;
        for (long seed = 0; seed < 4000; seed++) {
            Signature s = SignatureGenerator.generate(Seeds.mix(seed), Rarity.FABLED, List.of("passive"), List.of("psychic"), "", List.of());
            if (s.rite().none()) continue;
            if (s.rite().kind().equals(HourglassRite.ID)) {
                assertEquals(Rite.FATAL, s.rite().trigger());
                assertTrue(s.rite().cooldownSeconds() >= 60);
                fatal++;
            } else {
                assertTrue(Rites.get(s.rite().kind()).orElseThrow().fits(Rites.context(0, Rarity.FABLED, List.of("passive"), List.of("psychic"),
                        Signature.Side.BLESSING, "", List.of())), s.rite().kind() + " on a boon relic");
            }
        }
        assertTrue(fatal > 50, "fatal hourglasses " + fatal);
    }

    @Test
    void composedRitesExplainEachTriggerAndScaleAlone() {
        ComposedRiteKind frozen = (ComposedRiteKind) Rites.get("frozen_moment").orElseThrow();
        Rite onHit = new Rite("frozen_moment", Rite.HIT, Map.of("radius", 3.0, "seconds", 2.0, "chance", 0.1, "cooldown", 8.0));
        Rite onKill = new Rite("frozen_moment", Rite.KILL, onHit.params());
        String hit = (String) frozen.explain(onHit, "x", 40).get(0).args().get(0);
        String kill = (String) frozen.explain(onKill, "x", 40).get(0).args().get(0);
        assertNotEquals(hit, kill);
        assertTrue(hit.contains("10%"), hit);
        assertFalse(hit.contains("$") || kill.contains("$"));
        assertEquals("rite.relicforge.cooldown", frozen.explain(onHit, "x", 40).get(1).key());
        // Standing alone multiplies the params it names.
        var ctx = Rites.context(1, Rarity.MYTHIC, List.of("active"), List.of("ice"), Signature.Side.AFFLICTION, "bolt", List.of("bolt"));
        for (long seed = 0; seed < 50; seed++) {
            Rite with = frozen.compose(ctx, new com.jams.relicforge.core.random.SeededRandom(seed), 1.75);
            Rite alone = frozen.compose(ctx.alone(), new com.jams.relicforge.core.random.SeededRandom(seed), 1.75);
            assertEquals(with.num("seconds", 0) * 1.5, alone.num("seconds", 0), 0.002);
            assertEquals(with.num("cooldown", 0), alone.num("cooldown", 0));
        }
        // A pack's per-trigger lines and alone multipliers round-trip through JSON.
        ComposedRiteKind again = ComposedRiteKind.read("frozen_moment", com.jams.relicforge.core.data.Json.parseObject(
                com.jams.relicforge.core.data.Json.write(frozen.write())));
        assertEquals(frozen.write(), again.write());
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

    @Test
    void dominionBreaksTheWeakFirst() {
        double base = 0.1;
        assertEquals(base, com.jams.relicforge.core.rite.DominionRite.hitChance(base, 1.0), 1e-9);
        assertEquals(1.0, com.jams.relicforge.core.rite.DominionRite.hitChance(base, 0.2), 1e-9);
        double prev = 0;
        for (double f = 1.0; f >= 0; f -= 0.05) {
            double c = com.jams.relicforge.core.rite.DominionRite.hitChance(base, f);
            assertTrue(c >= prev - 1e-9, "the chance only climbs as health falls");
            prev = c;
        }
    }

    @Test
    void quiltedFoldsJoinAndEveryFoldRegrows() {
        for (long seed = 0; seed < 50; seed++) {
            Rite quilted = relic(seed, Rarity.MYTHIC, "fold", List.of("haste"), List.of("quilted"), List.of(), List.of("spatial")).signature().rite();
            Rite plain = relic(seed, Rarity.MYTHIC, "fold", List.of("haste"), List.of(), List.of(), List.of("spatial")).signature().rite();
            var q = com.jams.relicforge.core.realm.RealmSpec.of(quilted);
            assertTrue(q.joined(), quilted.describe());
            assertFalse(com.jams.relicforge.core.realm.RealmSpec.of(plain).joined());
            assertTrue(q.regrows());
        }
        var entry = com.jams.relicforge.core.axis.DefaultAxisPool.create().entries(com.jams.relicforge.core.axis.AxisType.MOTIF).stream()
                .filter(e -> e.id().equals("quilted")).findFirst().orElseThrow();
        assertEquals(Rarity.MYTHIC, entry.minRarity());
    }

    @Test
    void castBindingsNeverShareAnInputAndHighPriorityPicksFirst() {
        var C = com.jams.relicforge.core.cast.CastBindings.class;
        var cast = com.jams.relicforge.core.cast.CastBindings.Input.CAST;
        var sneak = com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST;
        var a = com.jams.relicforge.core.cast.CastBindings.Action.of("a", 1, cast, sneak);
        var b = com.jams.relicforge.core.cast.CastBindings.Action.of("b", 2, cast);
        var c = com.jams.relicforge.core.cast.CastBindings.Action.of("c", 0, sneak);
        var bound = com.jams.relicforge.core.cast.CastBindings.assign(List.of(a, b, c));
        assertEquals("b", bound.idFor(cast));
        assertEquals("a", bound.idFor(sneak), "a falls back to its second choice");
        assertEquals(List.of(c), bound.unbound());
        assertNotNull(C);
    }

    @Test
    void everyFoldActionIsReachableFromWhereItMatters() {
        var cast = com.jams.relicforge.core.cast.CastBindings.Input.CAST;
        var sneak = com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST;
        for (boolean inside : List.of(false, true))
            for (boolean near : List.of(false, true))
                for (boolean has : List.of(false, true))
                    for (boolean anywhere : List.of(false, true))
                        for (boolean secondary : List.of(false, true)) {
                            if (inside && near) continue;
                            if (near && !has) continue;
                            var where = new com.jams.relicforge.core.rite.PocketRealmRite.Where(inside, near, has, anywhere);
                            var acts = new java.util.ArrayList<>(com.jams.relicforge.core.rite.PocketRealmRite.actions(where));
                            if (secondary) acts.add(com.jams.relicforge.core.cast.CastBindings.Action.of(
                                    com.jams.relicforge.core.cast.CastBindings.SECONDARY, 1, sneak));
                            var b = com.jams.relicforge.core.cast.CastBindings.assign(acts);
                            String state = where + " secondary " + secondary;
                            // Every fold action listed for a state can be reached from it.
                            for (var a : acts) {
                                if (!a.id().equals(com.jams.relicforge.core.cast.CastBindings.SECONDARY)) {
                                    assertTrue(b.reachable(a.id()), a.id() + " unreachable at " + state);
                                }
                            }
                            if (inside) assertEquals(com.jams.relicforge.core.rite.PocketRealmRite.LEAVE, b.idFor(cast));
                            if (near) {
                                assertEquals(com.jams.relicforge.core.rite.PocketRealmRite.ENTER, b.idFor(cast));
                                assertEquals(com.jams.relicforge.core.rite.PocketRealmRite.UNFOLD, b.idFor(sneak), state);
                            }
                            // The quilted bug (rf72): a relic that steps in from anywhere can still fold a new space.
                            if (!inside && !near) assertTrue(b.reachable(com.jams.relicforge.core.rite.PocketRealmRite.FOLD), state);
                            if (!inside && !near && has && anywhere) {
                                assertEquals(com.jams.relicforge.core.rite.PocketRealmRite.ENTER_ANYWHERE, b.idFor(cast));
                                assertEquals(com.jams.relicforge.core.rite.PocketRealmRite.FOLD, b.idFor(sneak));
                            }
                            // A plain fold relic away from its pocket keeps its secondary on sneak-cast.
                            if (secondary && !inside && !near && !(has && anywhere)) {
                                assertEquals(com.jams.relicforge.core.cast.CastBindings.SECONDARY, b.idFor(sneak), state);
                            }
                        }
    }
}
