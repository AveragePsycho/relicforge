package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonHealth;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, step 3: fighting a Hegemon through its parts (health, severing, moves, the Rewrite's limits). */
class BlightHegemonFightTest {
    private static int find(HegemonGenome g, java.util.function.Predicate<HegemonPart> what) {
        for (int i = 0; i < g.parts().size(); i++) if (what.test(g.parts().get(i))) return i;
        return -1;
    }

    private static HegemonGenome withCores(int atLeast, int strain) {
        for (long seed = 1; seed < 500; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, strain, Aspect.HOLLOW);
            if (g.cores() >= atLeast) return g;
        }
        throw new AssertionError("no body with " + atLeast + " cores");
    }

    @Test
    void itsCoresHoldTheBar() {
        HegemonGenome g = HegemonGen.generate(77, 200, Aspect.HOLLOW);
        HegemonHealth h = new HegemonHealth(g, 10000, 10000);
        assertEquals(1, h.bar(), 1e-9);
        assertEquals(10000, h.cores(), 1e-6);
        assertEquals(1, HegemonHealth.phase(h.bar()));
        assertEquals(2, HegemonHealth.phase(0.5));
        assertEquals(3, HegemonHealth.phase(0.2));
    }

    @Test
    void breakingAPartTakesWhatHangsFromItAndCostsItsCore() {
        for (long seed = 1; seed <= 60; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 31, 180, Aspect.HOLLOW);
            int spar = find(g, p -> p.kind() == HegemonPart.Kind.SPAR && !p.has(HegemonPart.BUDDED) && p.parent() == 0);
            if (spar < 0) continue;
            HegemonHealth h = new HegemonHealth(g, 10000, 10000);
            double before = h.cores();
            int hits = 0;
            while (h.alive()[spar] && hits++ < 10000) h.hit(spar, 10, false);
            assertFalse(h.alive()[spar], "it breaks");
            for (int i = 0; i < g.parts().size(); i++) {
                int a = i;
                boolean under = false;
                while (a >= 0) {
                    if (a == spar) under = true;
                    a = g.parts().get(a).parent();
                }
                if (under) assertFalse(h.alive()[i], "what hangs from it falls: " + i);
            }
            assertTrue(h.cores() < before, "hitting it hurt its core");
            assertTrue(HegemonMoves.options(g, h.alive()).stream().noneMatch(o -> o.parts().stream().anyMatch(p -> !h.alive()[p])),
                    "its moves went with it");
            for (HegemonBoxes.Box b : HegemonBoxes.of(HegemonPose.at(g, HegemonPose.Act.REST, 0, 0), h.alive(), 32)) {
                assertTrue(h.alive()[b.index()], "no box on a fallen part");
            }
        }
    }

    @Test
    void theRootCoreHoldsWhileAnotherStandsAndTheLastOneIsItsDeath() {
        HegemonGenome g = withCores(2, 260);
        HegemonHealth h = new HegemonHealth(g, 5000, 5000);
        for (int i = 0; i < 100000 && !h.dead(); i++) h.hit(0, 50, true);
        assertFalse(h.dead(), "the root holds while an outer core stands");
        assertEquals(1, h.health(0), 1e-9);
        for (int c = 1; c < g.parts().size(); c++) {
            if (g.parts().get(c).kind() != HegemonPart.Kind.CORE || g.parts().get(c).has(HegemonPart.BUDDED)) continue;
            for (int i = 0; i < 100000 && h.alive()[c]; i++) h.hit(c, 50, true);
        }
        h.hit(0, 50, true);
        assertTrue(h.dead());
        assertEquals(0, h.bar(), 1e-9);
    }

    @Test
    void platesShieldAndCagesArmour() {
        for (long seed = 1; seed <= 300; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 220, Aspect.HOLLOW);
            int plate = find(g, p -> p.kind() == HegemonPart.Kind.PLATE && !p.has(HegemonPart.BUDDED));
            int spar = find(g, p -> p.kind() == HegemonPart.Kind.SPAR && !p.has(HegemonPart.BUDDED));
            if (plate < 0 || spar < 0) continue;
            HegemonHealth a = new HegemonHealth(g, 10000, 10000), b = new HegemonHealth(g, 10000, 10000);
            double through = a.hit(plate, 20, false).dealt(), direct = b.hit(spar, 20, false).dealt();
            assertTrue(through < direct, "a plate lets less through than a spar");
            return;
        }
        fail("no body with a plate");
    }

    @Test
    void exposedCoresTakeMore() {
        HegemonGenome g = HegemonGen.generate(5, 150, Aspect.HOLLOW);
        int cage = find(g, p -> p.kind() == HegemonPart.Kind.CAGE && p.parent() == 0);
        HegemonHealth a = new HegemonHealth(g, 10000, 10000), b = new HegemonHealth(g, 10000, 10000);
        double rest = a.hit(0, 10, false).dealt(), exposed = b.hit(0, 10, true).dealt();
        assertEquals(rest * HegemonHealth.EXPOSED / HegemonHealth.CORE, exposed, 1e-6);
        if (cage >= 0) assertTrue(a.caged(0));
    }

    @Test
    void everyBodyHasMovesAndTheyAreFair() {
        for (int strain : new int[]{100, 200, 400}) {
            for (long seed = 1; seed <= 300; seed++) {
                HegemonGenome g = HegemonGen.generate(seed * 13, strain);
                var opts = HegemonMoves.options(g, null);
                assertFalse(opts.isEmpty(), g.name());
                assertTrue(opts.stream().anyMatch(o -> o.move() == HegemonMoves.Move.BEAM), "a core always has its Beam");
                for (var o : opts) {
                    assertTrue(HegemonMoves.damage(o.move(), strain, o.copies()) > 0);
                    assertTrue(o.move().cooldown >= HegemonMoves.BEAT);
                    for (int p : o.parts()) assertFalse(g.parts().get(p).has(HegemonPart.BUDDED), "a bud's copy doesn't act on its own");
                }
            }
        }
        assertTrue(Hegemon.tell(100000) >= Hegemon.TELL_FLOOR);
    }

    @Test
    void movesPickOnlyWhatIsReadyAndInReach() {
        HegemonGenome g = HegemonGen.generate(9, 200, Aspect.HOLLOW);
        var opts = HegemonMoves.options(g, null);
        long[] ready = new long[HegemonMoves.Move.values().length];
        SeededRandom rng = new SeededRandom(3);
        assertNull(HegemonMoves.pick(opts, ready, 0, o -> 1000, o -> 10, rng), "nothing reaches");
        java.util.Arrays.fill(ready, 100);
        assertNull(HegemonMoves.pick(opts, ready, 0, o -> 1, o -> 10, rng), "nothing is ready");
        assertNotNull(HegemonMoves.pick(opts, ready, 100, o -> 1, o -> 10, rng));
    }

    @Test
    void aRewriteRegrowsNoBiggerThanItsLimits() {
        int within = 0, n = 0;
        for (long seed = 1; seed <= 400; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 101, 200);
            int parts = Math.max(HegemonGen.Limits.FLOOR, g.parts().size() / 2), cores = Math.max(1, g.cores() - 1);
            HegemonGenome r = HegemonGen.generate(seed * 101 + 1, 200, Aspect.HOLLOW, g.locomotion(), new HegemonGen.Limits(parts, cores, 1));
            n++;
            assertEquals(g.locomotion(), r.locomotion());
            assertEquals(List.of(), HegemonGen.problems(r), r.name());
            if (r.parts().size() <= parts && r.cores() <= cores) within++;
        }
        assertTrue(within >= n * 0.95, within + " of " + n + " regrew within their limits");
    }

    @Test
    void aRewriteThatLostLittleComesBackAboutAsBig() {
        double kept = 0;
        int n = 0;
        for (long seed = 1; seed <= 120; seed++) {
            HegemonGenome g = HegemonGen.generate(seed * 211, 200);
            var limits = new HegemonGen.Limits((int) Math.ceil(g.parts().size() * 0.9 * 1.3), g.cores(), 1);
            HegemonGenome r = HegemonGen.regrow(seed, 200, Aspect.HOLLOW, g.locomotion(), limits);
            assertTrue(r.parts().size() <= Math.max(HegemonGen.Limits.FLOOR, limits.parts()) || r.fallback(), r.name());
            kept += r.parts().size() / (double) g.parts().size();
            n++;
        }
        assertTrue(kept / n > 0.7, "on average it came back " + kept / n + " as big");
    }

    @Test
    void unspoolingStartsWhereItStands() {
        HegemonGenome g = HegemonGen.generate(12, 150, Aspect.HOLLOW);
        var posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, 50);
        assertEquals(posed, HegemonPose.unspool(posed, 0));
        var apart = HegemonPose.unspool(posed, 1);
        for (int i = 1; i < posed.size(); i++) assertTrue(apart.get(i).at().y() > posed.get(i).at().y(), "everything lifts");
    }
}
