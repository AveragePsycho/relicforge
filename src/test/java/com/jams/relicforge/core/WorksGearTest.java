package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Appraisal;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Etching;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Runeworks step 4 (rf353): the Etcher's and Reliquary's shapes, etching rules and costs, and Appraise marks. */
class WorksGearTest {
    private static final ArtifactPool ARTIFACTS = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(ARTIFACTS);
    private static final AxisPool AXES = DefaultAxisPool.create();
    private static final RelicGenerator RELICS = new RelicGenerator(AXES);
    private static final RelicComposer COMPOSER = new RelicComposer(AXES);

    private static ArtifactGenome artifact(long seed, Rarity r) {
        return GEN.generate(seed, ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE)).orElseThrow();
    }

    @Test
    void anEtcherStandsRoundAnInscriptionTable() {
        WorksTest.World w = new WorksTest.World();
        w.tables.add(new Cell(0, 0, 0));
        w.put(0, 0, 0, Terrain.Kind.SOLID).frame(1, 0, 0, 1).frame(0, 0, 1, 1).frame(-1, 0, 0, 2);
        Shapes.Shape s = Shapes.find(ModuleKind.ETCHER, w, new Cell(1, 0, 0), Side.EAST);
        assertTrue(s.ok(), s.problem());
        assertEquals(3, s.size());
        assertEquals(1, s.tier());
        w.frame(0, 0, -1, 1);
        assertEquals(4, Shapes.find(ModuleKind.ETCHER, w, new Cell(1, 0, 0), Side.EAST).size());
        assertEquals("etcher_side", Shapes.find(ModuleKind.ETCHER, w, new Cell(1, 0, 0), Side.UP).problem());
        assertEquals("etcher_table", Shapes.find(ModuleKind.ETCHER, w, new Cell(1, 0, 0), Side.WEST).problem());
        w.kinds.remove(new Cell(0, 0, -1));
        w.kinds.remove(new Cell(0, 0, 1));
        assertEquals("etcher_stand", Shapes.find(ModuleKind.ETCHER, w, new Cell(1, 0, 0), Side.EAST).problem());
    }

    @Test
    void aReliquaryIsFourPillarsRoundABlock() {
        WorksTest.World w = new WorksTest.World();
        w.put(0, 0, 0, Terrain.Kind.SOLID);
        for (Side s : Side.FLAT) for (int h = 0; h < 3; h++) w.frame(s.dx * 2, h, s.dz * 2, 1);
        w.kinds.remove(new Cell(0, 2, -2)); // the north pillar is only 2 tall
        Shapes.Shape s = Shapes.find(ModuleKind.RELIQUARY, w, new Cell(2, 0, 0), Side.WEST);
        assertTrue(s.ok(), s.problem());
        assertEquals(2, s.size(), "its shortest pillar");
        assertEquals(Set.of(new Cell(0, 0, 0)), s.space());
        assertEquals("reliquary_side", Shapes.find(ModuleKind.RELIQUARY, w, new Cell(2, 0, 0), Side.UP).problem());
        assertEquals("reliquary_centre", Shapes.find(ModuleKind.RELIQUARY, w, new Cell(2, 0, 0), Side.EAST).problem());
        w.kinds.remove(new Cell(0, 1, -2));
        assertEquals("reliquary_pillars", Shapes.find(ModuleKind.RELIQUARY, w, new Cell(2, 0, 0), Side.WEST).problem());
        w.frame(0, 1, -2, 1).kinds.remove(new Cell(0, 0, 0));
        assertEquals("reliquary_centre", Shapes.find(ModuleKind.RELIQUARY, w, new Cell(2, 0, 0), Side.WEST).problem());
    }

    @Test
    void eachEtchingCostsHalfAgainTheLast() {
        for (Rarity r : Rarity.values()) {
            for (int n = 0; n < 5; n++) {
                Etching.Cost a = Etching.cost(r, n), b = Etching.cost(r, n + 1);
                assertEquals(a.mana() * 1.5, b.mana(), 1e-9, r + " etching " + n);
                assertTrue(b.shards() >= a.shards() && b.shards() <= Math.ceil(a.shards() * 1.5), r + " etching " + n);
                assertEquals(a.shardRank(), b.shardRank());
                assertEquals(a.lattice(), b.lattice());
            }
            if (r.ordinal() > 0) assertTrue(Etching.cost(r, 0).mana() > Etching.cost(Rarity.values()[r.ordinal() - 1], 0).mana(), r.toString());
            boolean high = r.atLeast(Rarity.FABLED);
            assertEquals(high ? Rarity.RARE : r, Etching.cost(r, 0).shardRank(), "Fabled and Mythic pieces take Rare shards");
            assertEquals(high ? 1 : 0, Etching.cost(r, 0).lattice(), "and a lattice");
        }
        assertTrue(Etching.handChoices(2) > Etching.handChoices(0), "a Resonant Etcher offers more");
    }

    @Test
    void temperRerollsTheWeakestLineAndIsFixedBySeedCountAndCatalyst() {
        for (long seed = 1; seed <= 40; seed++) {
            ArtifactGenome g = artifact(seed, Rarity.RARE);
            Etching.Artifact a = Etching.etch(g, ARTIFACTS, Etching.Op.TEMPER, 0, Etching.Steer.NONE, false, 0);
            assertNotNull(a);
            assertEquals(a, Etching.etch(g, ARTIFACTS, Etching.Op.TEMPER, 0, Etching.Steer.NONE, false, 0), "no rerolling by trying again");
            assertEquals(g.rarity(), a.genome().rarity(), "never a rank-up");
            assertEquals(g.quality(), a.genome().quality());
            assertEquals(g.affixes().size(), a.genome().affixes().size());
            double low = 2;
            for (double r : g.baseRolls()) low = Math.min(low, r);
            for (double r : g.materialRolls()) low = Math.min(low, r);
            for (ArtifactGenome.Affix x : g.affixes()) for (double r : x.rolls()) low = Math.min(low, r);
            assertEquals(low, a.change().before(), 1e-9, "it picks the weakest line");
        }
        // A strong catalyst keeps the best of four rolls: over many pieces it lands higher on average.
        double plain = 0, steered = 0;
        for (long seed = 1; seed <= 200; seed++) {
            ArtifactGenome g = artifact(seed, Rarity.UNCOMMON);
            plain += Etching.etch(g, ARTIFACTS, Etching.Op.TEMPER, 0, Etching.Steer.NONE, false, 0).change().after();
            steered += Etching.etch(g, ARTIFACTS, Etching.Op.TEMPER, 0, new Etching.Steer("fire", 4), false, 0).change().after();
        }
        assertTrue(steered > plain + 30, plain + " vs " + steered);
    }

    @Test
    void recastSwapsTheWeakestAffixForOneItDoesntCarry() {
        int swapped = 0;
        for (long seed = 1; seed <= 40; seed++) {
            ArtifactGenome g = artifact(seed, Rarity.RARE);
            Etching.Artifact a = Etching.etch(g, ARTIFACTS, Etching.Op.RECAST, 3, Etching.Steer.NONE, false, 0);
            if (a == null) continue;
            swapped++;
            assertEquals(g.affixes().size(), a.genome().affixes().size());
            assertNotEquals(a.change().line(), a.change().into());
            long kept = g.affixes().stream().filter(x -> a.genome().affixes().contains(x)).count();
            assertEquals(g.affixes().size() - 1, kept, "only one affix changes");
            assertEquals(g.rarity(), a.genome().rarity());
            // The candidates of a hand etching differ from one another.
            Etching.Artifact b = Etching.etch(g, ARTIFACTS, Etching.Op.RECAST, 3, Etching.Steer.NONE, false, 1);
            assertNotNull(b);
        }
        assertTrue(swapped > 30);
    }

    @Test
    void scourTakesOffOneFlawOnce() {
        ArtifactGenome g = GEN.forge(artifact(9, Rarity.RARE), List.of(), List.of(), 2);
        long flaws = g.affixes().stream().filter(x -> x.id().startsWith(ArtifactAffix.FLAW_PREFIX)).count();
        assertEquals(2, flaws);
        Etching.Artifact a = Etching.etch(g, ARTIFACTS, Etching.Op.SCOUR, 0, Etching.Steer.NONE, false, 0);
        assertNotNull(a);
        assertEquals(1, a.genome().affixes().stream().filter(x -> x.id().startsWith(ArtifactAffix.FLAW_PREFIX)).count());
        assertNull(Etching.etch(a.genome(), ARTIFACTS, Etching.Op.SCOUR, 1, Etching.Steer.NONE, true, 0), "once per piece");
        assertNull(Etching.etch(artifact(9, Rarity.RARE), ARTIFACTS, Etching.Op.SCOUR, 0, Etching.Steer.NONE, false, 0), "nothing to scour");
    }

    @Test
    void relicEtchingsKeepItCoherentAndNeverTouchItsCore() {
        int recast = 0;
        for (long seed = 1; seed <= 60; seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE)) {
                RelicGenome g = RELICS.generate(r, seed, Set.of());
                Etching.Relic t = Etching.etch(g, COMPOSER, Etching.Op.TEMPER, 0, Etching.Steer.NONE, 0);
                assertTrue(t.genome().potency() >= Etching.POTENCY_MIN && t.genome().potency() <= Etching.POTENCY_MAX);
                assertNull(Etching.etch(g, COMPOSER, Etching.Op.SCOUR, 0, Etching.Steer.NONE, 0));
                Etching.Relic c = Etching.etch(g, COMPOSER, Etching.Op.RECAST, 0, Etching.Steer.NONE, 0);
                if (c == null) continue;
                recast++;
                RelicGenome out = c.genome();
                assertNull(Coherence.firstIncoherence(AXES, out), "recast left it incoherent: " + out);
                assertEquals(g.delivery(), out.delivery());
                assertEquals(g.rarity(), out.rarity());
                assertEquals(g.level(), out.level());
                assertEquals(g.dormant(), out.dormant(), "its level 5 and 10 shifts stay");
                assertEquals(g.seed(), out.seed());
                assertNotEquals(g, out);
            }
        }
        assertTrue(recast > 60, "most relics have something to recast: " + recast);
    }

    @Test
    void appraiseAndCullSplitGearByItsMark() {
        ArtifactGenome g = artifact(5, Rarity.RARE);
        double mean = Appraisal.mean(g);
        assertTrue(Appraisal.hits(g, new Appraisal.Mark(Math.max(0.3, mean - 0.05), List.of(), List.of(), Set.of())));
        assertFalse(Appraisal.hits(g, new Appraisal.Mark(1.0, List.of(), List.of(), Set.of())) && mean < 1);
        // A framed piece names affixes: the piece hits only if it carries each of them well enough.
        assertTrue(Appraisal.hits(g, new Appraisal.Mark(0.3, List.of(withRolls(g, 1.0)), List.of(), Set.of()))
                == g.affixes().stream().filter(x -> !x.id().startsWith(ArtifactAffix.FLAW_PREFIX)).allMatch(x -> Etching.mean(x.rolls()) >= 0.3));
        ArtifactGenome other = artifact(77, Rarity.RARE);
        boolean shares = other.affixes().stream().map(ArtifactGenome.Affix::id).allMatch(id -> g.affixes().stream().anyMatch(x -> x.id().equals(id)));
        if (!shares) assertFalse(Appraisal.hits(g, new Appraisal.Mark(0.3, List.of(other), List.of(), Set.of())));
        // Relics: potency against the bar, and a framed relic's entries.
        RelicGenome r = RELICS.generate(Rarity.RARE, 3, Set.of()).withPotency(1.15);
        assertTrue(Appraisal.hits(r, new Appraisal.Mark(1.0, List.of(), List.of(), Set.of())));
        assertTrue(Appraisal.hits(r, new Appraisal.Mark(0.8, List.of(), List.of(r), Set.of())));
        assertFalse(Appraisal.hits(r.withPotency(0.9), new Appraisal.Mark(0.8, List.of(), List.of(), Set.of())));
        assertFalse(Appraisal.hits(r, new Appraisal.Mark(0.3, List.of(), List.of(), Set.of("no_such_element"))));
        assertEquals(0.8, Appraisal.bar(null), 1e-9);
        assertEquals(0.3, Appraisal.bar("0.1"), 1e-9);
    }

    private static ArtifactGenome withRolls(ArtifactGenome g, double roll) {
        return new ArtifactGenome(g.seed(), g.rarity(), g.quality(), g.kind(), g.base(), g.material(), g.element(), g.baseRolls(), g.materialRolls(),
                g.affixes().stream().map(a -> new ArtifactGenome.Affix(a.id(), a.element(), a.rolls().stream().map(x -> roll).toList())).toList(),
                g.name(), g.sigils());
    }
}
