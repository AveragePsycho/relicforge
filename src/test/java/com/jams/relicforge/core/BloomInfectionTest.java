package com.jams.relicforge.core;

import com.jams.relicforge.core.infected.BloomInfection;
import com.jams.relicforge.core.infected.BloomInfection.Level;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Bloom in players (core rules, "Infection"): levels, costs, how it falls, medicine, coughs. */
class BloomInfectionTest {

    @Test
    void levelsByValue() {
        assertEquals(Level.CLEAR, BloomInfection.levelOf(0));
        assertEquals(Level.EXPOSED, BloomInfection.levelOf(1));
        assertEquals(Level.TAKING, BloomInfection.levelOf(BloomInfection.TAKING_FROM));
        assertEquals(Level.ROOTING, BloomInfection.levelOf(BloomInfection.ROOTING_FROM));
        assertEquals(Level.ROOTING, BloomInfection.levelOf(BloomInfection.MAX));
    }

    @Test
    void costsMatchTheRulesTable() {
        assertEquals(0.85, Level.EXPOSED.regen(), 1e-9);
        assertEquals(1f, Level.EXPOSED.healing());
        assertEquals(0, Level.EXPOSED.coughRadius());
        assertEquals(0.70, Level.TAKING.regen(), 1e-9);
        assertEquals(0.75f, Level.TAKING.healing());
        assertEquals(1, Level.TAKING.maxHealth(), 1e-9);
        assertEquals(12, Level.TAKING.coughRadius());
        assertEquals(0.8, Level.ROOTING.maxHealth(), 1e-9);
        assertEquals(24, Level.ROOTING.coughRadius());
        assertFalse(Level.EXPOSED.risesOnDeath());
        assertTrue(Level.TAKING.risesOnDeath() && Level.ROOTING.risesOnDeath());
    }

    @Test
    void holdsInCitiesAndFallsSlowlyOutside() {
        BloomInfection b = new BloomInfection();
        b.gain(50, 0);
        b.pass(0, 12000, true);
        assertEquals(50, b.value, 1e-4);
        b.pass(0, 1200, false);
        assertEquals(50 - BloomInfection.FALL_OUTSIDE, b.value, 1e-4);
        // Rooting falls clear in a little over an hour outside.
        BloomInfection r = new BloomInfection();
        r.value = BloomInfection.ROOTING_FROM;
        r.pass(0, 1200 * 60, false);
        assertTrue(r.value > 0);
        r.pass(0, 1200 * 15, false);
        assertEquals(0, r.value);
    }

    @Test
    void antifungalLowersItAnywhereAndHalvesNewBloom() {
        BloomInfection b = new BloomInfection();
        b.gain(60, 0);
        b.antifungal(0, 12000);
        b.pass(1200, 1200, true);
        assertEquals(60 - BloomInfection.FALL_ANTIFUNGAL, b.value, 1e-4);
        b.gain(10, 1200);
        assertEquals(60 - BloomInfection.FALL_ANTIFUNGAL + 5, b.value, 1e-4);
        b.pass(20000, 1200, true); // worn off: holds again in the city
        assertEquals(62, b.value, 1e-4);
    }

    @Test
    void medicine() {
        BloomInfection b = new BloomInfection();
        b.expose();
        assertEquals(Level.EXPOSED, b.level());
        assertTrue(b.clean());
        assertEquals(Level.CLEAR, b.level());
        b.gain(40, 0);
        assertFalse(b.clean(), "antiseptic only clears Exposed");
        b.expose();
        assertEquals(40, b.value, 1e-4, "a rag never pushes it further");
        b.cure();
        assertEquals(Level.CLEAR, b.level());
        assertEquals(0, b.value);
    }

    @Test
    void biteNeverPassesMaxAndRisesWithStage() {
        assertTrue(BloomInfection.bite(0) < BloomInfection.bite(1));
        assertTrue(BloomInfection.bite(1) < BloomInfection.bite(2) && BloomInfection.bite(2) < BloomInfection.bite(3));
        BloomInfection b = new BloomInfection();
        for (int i = 0; i < 30; i++) b.gain(BloomInfection.bite(3), 0);
        assertEquals(BloomInfection.MAX, b.value);
    }

    @Test
    void coughsComeByLevelAndQuietSkipsThem() {
        BloomInfection b = new BloomInfection();
        assertFalse(b.coughDue(0, 0.5));
        b.gain(50, 0);
        int coughs = 0;
        for (long t = 0; t < 1200 * 10; t += 20) if (b.coughDue(t, 0.5)) coughs++;
        assertTrue(coughs >= 8 && coughs <= 10, "about one a minute while Taking: " + coughs);
        b.quiet(12000, 6000);
        int quiet = 0;
        for (long t = 12000; t < 18000; t += 20) if (b.coughDue(t, 0.5)) quiet++;
        assertEquals(0, quiet);
        b.value = BloomInfection.ROOTING_FROM;
        int rooting = 0;
        for (long t = 18000; t < 18000 + 12000; t += 20) if (b.coughDue(t, 0.5)) rooting++;
        assertTrue(rooting > 18, "often while Rooting: " + rooting);
    }

    @Test
    void savesAndLoads() {
        BloomInfection b = new BloomInfection();
        b.gain(42.5f, 0);
        b.antifungal(100, 500);
        b.quiet(100, 50);
        BloomInfection c = BloomInfection.load(b.save());
        assertEquals(b.value, c.value);
        assertEquals(b.antifungalUntil, c.antifungalUntil);
        assertEquals(b.quietUntil, c.quietUntil);
        assertEquals(Level.CLEAR, BloomInfection.load(null).level());
    }
}
