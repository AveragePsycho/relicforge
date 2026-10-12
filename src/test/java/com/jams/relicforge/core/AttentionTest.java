package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 3: a Breach's Attention, its stages, the Purge's wall and the Collapse's edge. */
class AttentionTest {
    @Test
    void timeAloneTakesAQuietPartyAboutFortyMinutes() {
        Attention a = new Attention();
        int seconds = 0;
        while (a.value() < 100 && seconds < 10000) a.second(seconds++ * 20L, false, false, 1);
        assertEquals(40 * 60, seconds, 2);
        Attention sneaky = new Attention();
        for (int i = 0; i < 600; i++) sneaky.second(i * 20L, true, false, 1);
        assertEquals(12.5, sneaky.value(), 0.01, "sneaking halves it");
    }

    @Test
    void itNeverFallsAndStopsInTheLanternsBubble() {
        Attention a = new Attention(40, 0);
        a.noise(Attention.Noise.EXPLOSION);
        a.second(0, false, true, 1);
        assertEquals(40, a.value(), 1e-9, "sheltered: nothing rises, noise included");
        a.second(20, false, false, 1);
        assertEquals(40, a.value(), 1e-9 + PER_SECOND, "and the noise heard in there is gone");
        double before = a.value();
        for (int i = 0; i < 10; i++) a.second(40 + i * 20L, true, false, 1);
        assertTrue(a.value() > before);
    }

    private static final double PER_SECOND = Attention.PER_MINUTE / 60;

    @Test
    void noiseIsCappedEachSecondAndCuttingConduitsSlowsIt() {
        Attention a = new Attention();
        for (int i = 0; i < 50; i++) a.noise(Attention.Noise.EXPLOSION);
        a.second(0, false, false, 1);
        assertEquals(Attention.NOISE_CAP + PER_SECOND, a.value(), 1e-9, "a big fight can't jump a stage at once");
        Attention cut = new Attention();
        cut.cut(0);
        cut.second(20, false, false, 1);
        assertEquals(PER_SECOND / 2, cut.value(), 1e-9);
        cut.second(Attention.CUT_TICKS + 20, false, false, 1);
        assertEquals(PER_SECOND * 1.5, cut.value(), 1e-9, "only for a while");
        assertFalse(cut.cut(Attention.CUT_TICKS + 40), "and not again straight away");
        assertTrue(cut.cut(2L * Attention.CUT_TICKS));
    }

    @Test
    void stagesAreCrossedOnceInOrder() {
        Attention a = new Attention(24.99, 0);
        assertEquals(Attention.Stage.QUIET, a.stage());
        assertEquals(Attention.Stage.NOTICED, a.second(0, false, false, 1));
        assertNull(a.second(20, false, false, 1));
        assertEquals(Attention.Stage.COLLAPSE, Attention.Stage.of(100));
        assertEquals(Attention.Stage.PURGE, Attention.Stage.of(99.9));
        assertEquals(0, new Attention().strain());
        assertEquals(Attention.MAX_STRAIN, new Attention(100, 0).strain());
    }

    @Test
    void thePurgeCrossesTheWholeRegionAndTheCollapseClosesIt() {
        int r = AnnexRegions.RADIUS;
        double angle = Attention.purgeAngle(0.3, 0);
        assertTrue(Attention.inWall(-r * Math.cos(angle), -r * Math.sin(angle), angle, Attention.purgeAt(r, 20)), "it starts at the far side");
        assertTrue(Attention.inWall(0, 0, angle, Attention.purgeAt(r, Attention.purgeTicks(r) / 2)), "crosses the middle halfway");
        assertTrue(Attention.purgeAt(r, Attention.purgeTicks(r)) >= r, "and ends past the other side");
        assertNotEquals(Attention.purgeAngle(0.3, 0), Attention.purgeAngle(0.3, 1));
        assertEquals(r, Attention.edge(r, 0), 1e-9);
        assertEquals(r / 2.0, Attention.edge(r, Attention.COLLAPSE_TICKS / 2), 1e-9);
        assertEquals(0, Attention.edge(r, Attention.COLLAPSE_TICKS * 2), 1e-9);
    }
}
