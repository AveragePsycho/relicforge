package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.core.workshop.Matrix;
import com.jams.relicforge.core.workshop.RelicFittings;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.core.workshop.Recut;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WireGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Relic forging rework steps 2-4: the Jeweller's Bench (facet, recut), and the Wire Bench. */
class RelicBenchesTest {
    private static final AxisPool POOL = DefaultAxisPool.create();

    /** The angle step nearest a face's grain. */
    private static int along(FacetGame g, int f) {
        return (int) Math.round(g.grain(f) / FacetGame.STEP) % FacetGame.ANGLE_STEPS;
    }

    /** The hold that leaves a face nearest its peak. */
    private static int peak(FacetGame g, int f) {
        int best = 0;
        for (int t = 0; t < FacetGame.MAX_HOLD; t++) if (Math.abs(g.shine(f, t) - FacetGame.PEAK) < Math.abs(g.shine(f, best) - FacetGame.PEAK)) best = t;
        return best;
    }

    @Test
    void aCleanCutAlongTheGrainScoresHighAndReplays() {
        FacetGame g = new FacetGame(42, 1, 1.0, new boolean[4]);
        while (!g.done()) {
            g.strike(along(g, g.face()), false);
            g.grind(peak(g, g.face()));
        }
        assertEquals(0, g.chips());
        assertTrue(g.score() > 0.9, "clarity " + g.score());
        FacetGame r = FacetGame.replay(42, 1, 1.0, new boolean[4], g.encode());
        assertEquals(g.score(), r.score(), 1e-12);
    }

    @Test
    void acrossTheGrainChipsAndOvergrindingBurns() {
        FacetGame g = new FacetGame(7, 1, 1.0, new boolean[3]);
        g.strike(along(g, 0) + FacetGame.ANGLE_STEPS, false); // a half turn on: the same line, clean
        assertFalse(g.chipped(0));
        g.grind(FacetGame.MAX_HOLD);
        assertTrue(g.grindOf(0) < 0.5, "burned flat");
        g.strike(along(g, 1) + 9, false); // 45 degrees off
        assertTrue(g.chipped(1));
    }

    @Test
    void theRecutNeedsLevelTwoARecuttableFaceAndACrossStrike() {
        boolean[] rc = {false, true, true};
        FacetGame low = new FacetGame(3, 1, 1.0, rc);
        low.strike(0, true);
        assertEquals(-1, low.recut());
        FacetGame g = new FacetGame(3, 2, 1.0, rc);
        assertFalse(g.canRecut()); // face 0 can't be recut
        g.strike(along(g, 0), true);
        g.grind(peak(g, 0));
        assertTrue(g.canRecut());
        g.strike(along(g, 1) + FacetGame.ANGLE_STEPS / 2, true); // straight across
        assertEquals(1, g.recut());
        g.grind(peak(g, 1));
        assertFalse(g.canRecut()); // once a relic
        FacetGame r = FacetGame.replay(3, 2, 1.0, rc, g.encode());
        assertEquals(1, r.recut());
    }

    @Test
    void recutSwapsOnePartForOneThatFits() {
        int swapped = 0;
        for (long seed = 1; seed <= 60; seed++) {
            RelicGenome g = TestRelics.relic(Rarity.RARE, seed);
            List<Recut.Face> faces = Recut.faces(g);
            for (int f = 0; f < faces.size(); f++) {
                String mark = Recut.mark(faces, f);
                if (!faces.get(f).recuttable()) {
                    assertEquals("", mark);
                    continue;
                }
                RelicGenome out = Recut.apply(g, POOL, mark, seed);
                assertEquals(g.delivery(), out.delivery());
                assertEquals(g.elements(), out.elements());
                assertEquals(g.payloads(), out.payloads());
                assertEquals(g.signature(), out.signature());
                assertEquals(g.motifs().size(), out.motifs().size());
                assertEquals(g.modifiers().size(), out.modifiers().size());
                assertEquals(new HashSet<>(out.motifs()).size(), out.motifs().size());
                assertEquals(new HashSet<>(out.modifiers()).size(), out.modifiers().size());
                List<String> before = new ArrayList<>(g.motifs()), after = new ArrayList<>(out.motifs());
                before.addAll(g.modifiers());
                after.addAll(out.modifiers());
                int diff = 0;
                for (int i = 0; i < before.size(); i++) if (!before.get(i).equals(after.get(i))) diff++;
                assertTrue(diff <= 1);
                swapped += diff;
                for (String m : out.motifs()) assertTrue(POOL.get(AxisType.MOTIF, m).isPresent());
                assertEquals(out, Recut.apply(g, POOL, mark, seed)); // the same every roll
            }
        }
        assertTrue(swapped > 20, "recuts that changed something: " + swapped);
        assertEquals(TestRelics.relic(Rarity.RARE, 5), Recut.apply(TestRelics.relic(Rarity.RARE, 5), POOL, "", 1));
        assertEquals(TestRelics.relic(Rarity.RARE, 5), Recut.apply(TestRelics.relic(Rarity.RARE, 5), POOL, "motif:99", 1));
    }

    @Test
    void relicCastsFacetBeforeTheirRunes() {
        assertEquals(List.of(Stage.CAST, Stage.RESONANCE, Stage.QUENCH, Stage.FACET, Stage.INSCRIBE), Stage.RELIC_ORDER);
    }

    /** Feathers the crank to hold the tension in the sweet band. */
    private static WireGame drawSteady(long seed, int level) {
        WireGame g = new WireGame(seed, level, 1.0);
        while (!g.done()) g.tick(g.tension() < 0.66, false);
        return g;
    }

    @Test
    void aSteadyPullDrawsEveryDieWithoutASnap() {
        WireGame g = drawSteady(11, 1);
        assertEquals(g.dies, g.die());
        assertEquals(0, g.snaps());
        assertTrue(g.score() > 0.8, "wire " + g.score());
        assertEquals(g.score(), WireGame.replay(11, 1, 1.0, g.encode()).score(), 1e-12);
        assertEquals(3, WireGame.dies(1));
        assertEquals(5, WireGame.dies(5));
    }

    @Test
    void holdingFlatOutSnaps() {
        WireGame g = new WireGame(11, 1, 1.0);
        for (int i = 0; i < 200; i++) g.tick(true, false);
        assertTrue(g.snaps() > 0);
        assertTrue(g.score() < drawSteady(11, 1).score());
    }

    @Test
    void annealingOnlyFromLevelThree() {
        WireGame low = new WireGame(5, 2, 1.0), high = new WireGame(5, 3, 1.0);
        for (WireGame g : List.of(low, high)) {
            while (g.die() < 1) g.tick(g.tension() < 0.66, false);
            g.tick(false, true);
        }
        assertFalse(low.annealing());
        assertTrue(high.annealing());
        for (int i = 0; i < WireGame.ANNEAL_TICKS; i++) high.tick(false, false);
        assertEquals(0, high.hardness(), 1e-12);
        assertTrue(low.hardness() > 0);
    }

    @Test
    void fittingsTuneCooldownReachAndCostByQuality() {
        CastProfile p = CastProfile.of(TestRelics.relic(Rarity.RARE, 9), POOL);
        List<Fitting> fs = List.of(new Fitting(FittingSlot.BEZEL, "minecraft:oak_planks", "", 1),
                new Fitting(FittingSlot.LENS, "minecraft:diamond", "ice", 0.5), new Fitting(FittingSlot.COIL, "minecraft:copper_ingot", "", 1));
        CastProfile t = RelicFittings.apply(p, fs);
        assertEquals(Math.round(p.cooldownTicks() * 0.94), t.cooldownTicks());
        assertEquals(p.range() * 1.04, t.range(), 1e-9);
        assertEquals(p.radius() * 1.04, t.radius(), 1e-9);
        assertEquals(p.cost() * 0.92, t.cost(), 1e-9);
        assertEquals(p.damage(), t.damage(), 1e-12);
        assertSame(p, RelicFittings.apply(p, List.of()));
        // A gear fitting does nothing on a relic; a cut gem serves as a lens, inlay wire as a coil.
        assertSame(p, RelicFittings.apply(p, List.of(new Fitting(FittingSlot.GRIP, "x", "", 1))));
        assertEquals(FittingSlot.LENS, RelicFittings.as(FittingSlot.LENS, new Fitting(FittingSlot.GEM, "minecraft:diamond", "ice", 0.8)).slot());
        assertEquals(FittingSlot.COIL, RelicFittings.as(FittingSlot.COIL, new Fitting(FittingSlot.INLAY, "minecraft:gold_ingot", "", 0.8)).slot());
        assertNull(RelicFittings.as(FittingSlot.BEZEL, new Fitting(FittingSlot.GEM, "minecraft:diamond", "", 0.8)));
    }

    @Test
    void aRelicCastsFittingsCountInItsGrade() {
        WorkState w = new WorkState();
        w.kind = JobKind.SHARDS;
        w.rules = WorkState.RELIC_CAST_RULES;
        w.rarity = Rarity.RARE;
        w.integrity = 0.8;
        w.scores.put(Stage.CAST, 0.8);
        double plain = Grading.score(w);
        w.fit(new Fitting(FittingSlot.COIL, "minecraft:copper_ingot", "", 1));
        assertTrue(Grading.score(w) > plain);
    }

    @Test
    void theSundryMatrixRunsThePourThenTheSettle() {
        assertTrue(Matrix.known(Matrix.SUNDRY));
        assertEquals("", Matrix.leanOf(Matrix.SUNDRY));
        WorkState w = new WorkState();
        w.kind = JobKind.SUNDRY;
        w.rules = WorkState.RELIC_CAST_RULES;
        w.rarity = Rarity.UNCOMMON;
        assertTrue(w.sundryCast());
        assertEquals(Stage.CAST, w.next());
        w.scores.put(Stage.CAST, 0.7);
        assertEquals(Stage.QUENCH, w.next());
        w.scores.put(Stage.QUENCH, 0.7);
        assertNull(w.next());
    }
}
