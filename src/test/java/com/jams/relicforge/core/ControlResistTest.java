package com.jams.relicforge.core;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.ControlResist;
import com.jams.relicforge.core.stats.ControlResist.Control;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Stats resist crowd control (rf81). */
class ControlResistTest {

    @Test
    void eachControlHasItsAttribute() {
        assertEquals(Attribute.RESOLVE, Control.FEAR.attribute);
        assertEquals(Attribute.MIGHT, Control.ROOT.attribute);
        assertEquals(Attribute.INTELLECT, Control.CONFUSION.attribute);
        assertEquals(Attribute.VITALITY, Control.STUN.attribute);
    }

    @Test
    void everyPointHelpsAndNothingIsEverImmune() {
        assertEquals(0, ControlResist.shrugChance(0));
        assertEquals(1, ControlResist.durationFactor(0));
        double lastChance = 0, lastFactor = 1;
        for (int p = 1; p <= 177; p++) { // a whole level-60 build in one attribute
            double c = ControlResist.shrugChance(p), f = ControlResist.durationFactor(p);
            assertTrue(c > lastChance && c < ControlResist.MAX_SHRUG);
            assertTrue(f < lastFactor && f > 1 - ControlResist.MAX_CUT);
            lastChance = c;
            lastFactor = f;
        }
        // A real investment is felt: 30 points is about a one-in-five shrug and a fifth off.
        assertTrue(ControlResist.shrugChance(30) > 0.18 && ControlResist.shrugChance(30) < 0.3);
        assertTrue(ControlResist.durationFactor(30) < 0.85);
        assertEquals(1, ControlResist.ticks(500, 1), "never shorter than a tick");
    }

    @Test
    void theRollAndTheGrace() {
        assertTrue(ControlResist.shrugs(60, 0.0));
        assertFalse(ControlResist.shrugs(60, 0.99));
        assertFalse(ControlResist.shrugs(0, 0.0), "no points, no shrug");
        assertEquals(10, ControlResist.graceTicks(2));
        assertEquals(60, ControlResist.graceTicks(60));
        assertEquals(ControlResist.MAX_GRACE, ControlResist.graceTicks(10_000));
    }

    @Test
    void facsimilesReadTheirBodies() {
        Map<Attribute, Double> plain = ControlResist.facsimile(44, 6, 2, 0, 1.9, 1, false);
        Map<Attribute, Double> brute = ControlResist.facsimile(160, 16, 16, 1, 3.4, 5, false);
        for (Control c : Control.values()) {
            assertTrue(brute.get(c.attribute) > plain.get(c.attribute), c + " grows with the body");
            assertTrue(plain.get(c.attribute) > 0);
        }
        Map<Attribute, Double> mutant = ControlResist.facsimile(160, 16, 16, 1, 3.4, 5, true);
        assertEquals(brute.get(Attribute.MIGHT) * 1.5, mutant.get(Attribute.MIGHT), 1e-9);
        // An ordinary one is resistant, not immune: under one in five for any control.
        for (Control c : Control.values()) assertTrue(ControlResist.shrugChance(plain.get(c.attribute)) < 0.2);
    }
}
