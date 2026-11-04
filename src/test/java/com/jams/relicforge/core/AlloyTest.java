package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.Alloying;
import com.jams.relicforge.core.artifact.ArtifactAlloy;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.ArtifactProperty;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.workshop.HeatGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Alloying (rf490): material properties, named alloys, the clutch rules, the leanings' weights and the furnace's melts. */
class AlloyTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);

    private static boolean knownStat(String id) {
        if (StatLine.isAttribute(id)) return true;
        return Stats.all().stream().anyMatch(d -> d.id().equals(id));
    }

    private static void checkProperty(ArtifactProperty p, String owner) {
        assertFalse(p.name().isEmpty(), owner + " has a name for its property");
        for (StatLine l : p.stats()) assertTrue(knownStat(l.resolve("fire")), owner + ": unknown stat " + l.stat());
        for (ProfileModifier m : p.modifiers()) assertTrue(ProfileModifier.STATS.contains(m.stat()), owner + ": " + m.stat());
        for (MotifRule r : p.rules()) assertNull(AxisJson.problem(r), owner + ": " + AxisJson.problem(r));
        var axes = com.jams.relicforge.core.axis.DefaultAxisPool.create();
        var relic = ArtifactProfile.of(GEN.generate(1, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)).orElseThrow(), POOL).relic();
        var lines = com.jams.relicforge.core.explain.PowerExplainer.ruleLines(p.rules(), relic, axes);
        assertEquals(p.rules().stream().mapToInt(r -> r.actions().size()).sum(), lines.size(), owner);
        for (var line : lines) assertFalse(line.args().toString().contains("effect.unknown"), owner + ": " + line);
    }

    @Test
    void everyMaterialButTheFixturesHasAProperty() {
        for (ArtifactMaterial m : POOL.materials()) {
            if (m.set().equals("fixtures")) {
                assertTrue(m.property().isEmpty(), m.id() + ": a Fixture's property is its Fixtures perk");
                continue;
            }
            assertFalse(m.property().isEmpty(), m.id() + " has a property");
            checkProperty(m.property(), m.id());
        }
    }

    @Test
    void everyNamedAlloyIsWellFormedAndReachable() {
        assertTrue(POOL.alloys().size() >= 40, "quite a number of named alloys: " + POOL.alloys().size());
        for (ArtifactAlloy a : POOL.alloys()) {
            checkProperty(a.property(), a.id());
            assertFalse(a.words().isEmpty(), a.id());
            for (String id : a.materialIds(POOL.materialMap())) assertTrue(POOL.material(id).isPresent(), a.id() + ": " + id);
            assertTrue(reachable(a), a.id() + " can be made from some clutch the Hearth takes");
        }
    }

    /** Some clutch of 4..8 units, base metal strictly the most and at least three, that makes exactly this alloy. */
    private static boolean reachable(ArtifactAlloy a) {
        List<List<String>> options = new ArrayList<>();
        for (ArtifactAlloy.Part p : a.parts()) {
            List<String> ids = new ArrayList<>();
            for (String s : p.materials()) {
                if (!s.startsWith("#")) ids.add(s);
                else POOL.materials().stream().filter(m -> m.set().equals(s.substring(1))).forEach(m -> ids.add(m.id()));
            }
            options.add(ids);
        }
        return search(a, options, 0, new ArrayList<>());
    }

    private static boolean search(ArtifactAlloy a, List<List<String>> options, int i, List<String> picked) {
        if (i == options.size()) return countsFor(a, picked);
        for (String id : options.get(i)) {
            if (picked.contains(id)) continue;
            picked.add(id);
            if (search(a, options, i + 1, picked)) return true;
            picked.remove(picked.size() - 1);
        }
        return false;
    }

    private static boolean countsFor(ArtifactAlloy a, List<String> ids) {
        int n = ids.size();
        int[] c = new int[n];
        return counts(a, ids, c, 0);
    }

    private static boolean counts(ArtifactAlloy a, List<String> ids, int[] c, int i) {
        if (i == c.length) {
            Map<String, Integer> clutch = new LinkedHashMap<>();
            for (int k = 0; k < c.length; k++) clutch.put(ids.get(k), c[k]);
            if (Alloying.check(clutch) != Alloying.Problem.NONE) return false;
            ArtifactAlloy made = Alloying.named(POOL, clutch);
            return made != null && made.id().equals(a.id());
        }
        for (int k = 1; k <= Alloying.MAX_UNITS; k++) {
            c[i] = k;
            if (counts(a, ids, c, i + 1)) return true;
        }
        return false;
    }

    @Test
    void theClutchNeedsOneClearBaseMetal() {
        assertEquals(Alloying.Problem.NONE, Alloying.check(clutch("iron", 3, "copper", 1)));
        assertEquals(Alloying.Problem.BASE_TIE, Alloying.check(clutch("iron", 3, "copper", 3)));
        assertEquals(Alloying.Problem.NO_BASE, Alloying.check(clutch("iron", 2, "copper", 1)));
        assertEquals(Alloying.Problem.TOO_MANY_UNITS, Alloying.check(clutch("iron", 6, "copper", 3)));
        assertEquals(Alloying.Problem.TOO_MANY_MATERIALS, Alloying.check(clutch("iron", 3, "copper", 1, "gold", 1, "quartz", 1)));
        assertEquals(Alloying.Problem.NONE, Alloying.check(clutch("iron", 10)), "a pure piece takes three and leaves the rest");
        assertEquals("iron", Alloying.base(clutch("copper", 2, "iron", 4)));
    }

    @Test
    void leaningsShareABudgetThatGrowsWithBreadth() {
        assertEquals(List.of(1.0), Alloying.weights(ArtifactGenome.Alloy.NONE));
        ArtifactGenome.Alloy two = new ArtifactGenome.Alloy("", List.of(new ArtifactGenome.Part("copper", 0.25, "", List.of(0.5), 1)));
        List<Double> w = Alloying.weights(two);
        assertEquals(1.1, w.get(0) + w.get(1), 0.002);
        assertTrue(w.get(0) > w.get(1), "the base metal leans hardest");
        ArtifactGenome.Alloy dirty = new ArtifactGenome.Alloy("", List.of(new ArtifactGenome.Part("copper", 0.25, "", List.of(0.5), 0.1)));
        assertTrue(Alloying.weights(dirty).get(1) < w.get(1), "inclusions weigh less");
    }

    private static ArtifactGenome piece(String material, ArtifactKind kind) {
        ArtifactGenerator.Request req = ArtifactGenerator.Request.of(POOL.material(material).orElseThrow().minRarity(), ArtifactGenerator.Source.FORGE)
                .material(material).kind(kind).quality(Quality.FINE);
        return GEN.generate(7, req).orElseThrow();
    }

    @Test
    void purePiecesAndNamedAlloysCarryPropertiesPlainMixesDont() {
        ArtifactGenome pure = piece("copper", ArtifactKind.BLADE);
        ArtifactProfile pp = ArtifactProfile.of(pure, POOL);
        assertNotNull(pp.trait());
        assertEquals("copper", pp.trait().property().id());
        // rf494: the property's rules are the last gear rules, so a piece's PropertyMode can pick them out.
        int own = pp.trait().rules().size();
        assertTrue(own > 0);
        for (int i = 0; i < pp.gearRules().size(); i++) {
            assertEquals(i >= pp.gearRules().size() - own, pp.propertyRule(i), "rule " + i);
            if (pp.propertyRule(i)) assertSame(pp.trait().rules().get(i - (pp.gearRules().size() - own)), pp.gearRules().get(i));
        }

        // Rose gold: copper base, a little gold.
        ArtifactGenome rose = GEN.alloyed(pure, clutch("copper", 3, "gold", 2), Map.of());
        assertEquals("rose_gold", rose.alloy().named());
        ArtifactProfile rp = ArtifactProfile.of(rose, POOL);
        assertEquals("rose_gold", rp.trait().property().id());
        assertTrue(rose.name().contains("Rose") || rose.name().contains("Rosegilt"), rose.name());
        assertTrue(rp.stats().containsKey("spirit"), "gold's leaning comes in");

        // Copper with quartz isn't a named alloy: leanings only.
        ArtifactGenome plain = GEN.alloyed(pure, clutch("copper", 3, "quartz", 1), Map.of());
        assertEquals("", plain.alloy().named());
        ArtifactProfile mp = ArtifactProfile.of(plain, POOL);
        assertNull(mp.trait());
        assertTrue(mp.stats().get("finesse") > 0);

        // A minor melted badly spoils the named alloy.
        ArtifactGenome spoiled = GEN.alloyed(pure, clutch("copper", 3, "gold", 2), Map.of("gold", 0.1));
        assertEquals("", spoiled.alloy().named());
        assertTrue(spoiled.alloy().parts().get(0).inclusion());
    }

    @Test
    void anAlloyKeepsItsBaseMetalsRankAndNumbers() {
        ArtifactGenome iron = piece("iron", ArtifactKind.BLADE);
        ArtifactGenome mixed = GEN.alloyed(iron, clutch("iron", 3, "hegemon_kernel", 1), Map.of());
        assertEquals(iron.rarity(), mixed.rarity(), "a Fabled minor never lifts the rank");
        ArtifactProfile a = ArtifactProfile.of(iron, POOL), b = ArtifactProfile.of(mixed, POOL);
        assertEquals(a.number("damage"), b.number("damage"));
        assertEquals(a.setKey(), b.setKey());
    }

    @Test
    void utilityPiecesStayPure() {
        ArtifactGenome key = GEN.generate(3, ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE)
                .category(ArtifactCategory.UTILITY).kind(ArtifactKind.LANTERN).material("iron")).orElseThrow();
        assertSame(key, GEN.alloyed(key, clutch("iron", 3, "copper", 1), Map.of()));
        assertNull(ArtifactProfile.of(key, POOL).trait(), "a utility piece doesn't fight");
    }

    @Test
    void theFurnaceMeltsEachMaterialInTurn() {
        HeatGame g = HeatGame.alloy(0.2, 1.0, 42, 3);
        assertEquals(HeatGame.duration(3), HeatGame.DURATION + 2 * HeatGame.PHASE_EXTRA);
        assertTrue(g.phaseCentre(2) > g.phaseCentre(0), "later materials melt hotter");
        int last = -100;
        double before = 0;
        for (int t = 0; !g.done(); t++) {
            if (g.temperature() < g.centre() && t - last >= 4) {
                g.pump();
                last = t;
            }
            g.tick();
            // Jams: purity jumped to 100% as each new material began (melts counted against the ticks so far).
            assertTrue(g.purity() - before < 0.02, "purity climbs a little a tick, never jumps: tick " + t + " " + before + " -> " + g.purity());
            before = g.purity();
        }
        assertFalse(g.disaster());
        assertEquals(3, g.melts().size());
        for (double m : g.melts()) assertTrue(m > Alloying.INCLUSION, "a steady hand melts each clean: " + g.melts());
        assertEquals(g.melts().stream().mapToDouble(d -> d).average().orElse(0), g.purity(), 1e-9);

        HeatGame cold = HeatGame.alloy(0.2, 1.0, 42, 2);
        for (int t = 0; !cold.done(); t++) {
            if (t % 7 == 0 && t < HeatGame.duration(2) / 2) cold.pump();
            cold.tick();
        }
        assertTrue(cold.melts().get(1) < Alloying.INCLUSION, "the hotter material needs the fire kept up: " + cold.melts());
    }

    @Test
    void theVellumWritesAnAlloyExactly() {
        var writing = new com.jams.relicforge.core.archivist.writing.ArtifactWriting(POOL);
        ArtifactGenome g = GEN.alloyed(piece("copper", ArtifactKind.BLADE), clutch("copper", 3, "gold", 2), Map.of());
        assertEquals("rose_gold", g.alloy().named());
        var d = com.jams.relicforge.core.archivist.writing.WritingDraft.blank(com.jams.relicforge.core.archivist.writing.WritingDraft.Kind.ARTIFACT, g.seed())
                .with("rank", g.rarity().id()).with("kind", g.kind().id()).with("base", g.base()).with("material", g.material())
                .with("element", g.element()).with("quality", g.quality().id())
                .with("alloy:0", "gold").with("units:base", 3.0).with("units:0", 2.0);
        for (int i = 0; i < g.affixes().size(); i++) {
            ArtifactGenome.Affix a = g.affixes().get(i);
            boolean own = POOL.affix(a.id()).orElseThrow().elemental() && g.element().isEmpty();
            d = d.with("affix:" + i, own ? a.id() + "@" + a.element() : a.id());
            for (int j = 0; j < a.rolls().size(); j++) d = d.with("roll:affix:" + i + ":" + j, a.rolls().get(j));
        }
        for (int j = 0; j < g.baseRolls().size(); j++) d = d.with("roll:base:" + j, g.baseRolls().get(j));
        for (int j = 0; j < g.materialRolls().size(); j++) d = d.with("roll:material:" + j, g.materialRolls().get(j));
        List<Double> gold = g.alloy().parts().get(0).rolls();
        for (int j = 0; j < gold.size(); j++) d = d.with("roll:alloy:0:" + j, gold.get(j));
        d = d.with("name", g.name());
        ArtifactGenome w = writing.write(d).orElseThrow(() -> new AssertionError("refused"));
        assertEquals(g, w);
        // The Hearth's rules hold: the base metal can't be outweighed.
        var tied = writing.resolve(d.with("units:0", 3.0)).draft();
        assertEquals("2.000", tied.get("units:0"));
    }

    @Test
    void theHearthHintsNamedAndNearAlloysWithoutNamingThem() {
        int named = 0, near = 0;
        for (ArtifactAlloy a : POOL.alloys()) {
            if (a.parts().size() != 2 || a.parts().stream().anyMatch(pt -> pt.materials().get(0).startsWith("#"))) continue;
            String x = a.parts().get(0).materials().get(0), y = a.parts().get(1).materials().get(0);
            if (x.equals(y)) continue;
            for (int i = 1; i <= Alloying.MAX_UNITS; i++) {
                for (int j = 1; i + j <= Alloying.MAX_UNITS; j++) {
                    Map<String, Integer> c = clutch(x, i, y, j);
                    if (Alloying.check(c) != Alloying.Problem.NONE) continue;
                    int hint = Alloying.hint(POOL, c);
                    if (Alloying.named(POOL, c) != null) {
                        assertEquals(Alloying.HINT_NAMED, hint, c.toString());
                        named++;
                    } else {
                        assertEquals(Alloying.HINT_NEAR, hint, c + " holds the materials of " + a.id());
                        near++;
                    }
                }
            }
        }
        assertTrue(named > 0 && near > 0, named + " named, " + near + " near");
        assertEquals(Alloying.HINT_NONE, Alloying.hint(POOL, clutch("iron", 5)), "a pure piece is no alloy");
        // Some pair of materials suits no named alloy at all.
        boolean none = false;
        List<ArtifactMaterial> ms = POOL.materials();
        for (int i = 0; i < ms.size() && !none; i++) {
            for (int j = 0; j < ms.size() && !none; j++) {
                if (i == j) continue;
                Map<String, Integer> c = clutch(ms.get(i).id(), 3, ms.get(j).id(), 1);
                none = Alloying.check(c) == Alloying.Problem.NONE && Alloying.hint(POOL, c) == Alloying.HINT_NONE;
            }
        }
        assertTrue(none, "the hint isn't always on");
    }

    private static Map<String, Integer> clutch(Object... kv) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], (Integer) kv[i + 1]);
        return out;
    }
}
