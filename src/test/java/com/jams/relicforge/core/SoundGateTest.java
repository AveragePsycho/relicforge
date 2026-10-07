package com.jams.relicforge.core;

import com.jams.relicforge.core.sound.SoundGate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Repeated effect sounds don't loop at full volume (rf80). */
class SoundGateTest {

    private static final long CHIME = SoundGate.key("minecraft:block.amethyst_block.chime", 10, 64, 10);

    @Test
    void aBurstInOnePlaceMakesOneSound() {
        SoundGate gate = new SoundGate();
        assertTrue(gate.admit(CHIME, 100).play());
        assertFalse(gate.admit(CHIME, 100).play(), "same tick, same cell");
        assertFalse(gate.admit(CHIME, 102).play(), "inside the gap");
        // The same sound a cell away, or another sound in the same place, is its own sound.
        assertTrue(gate.admit(SoundGate.key("minecraft:block.amethyst_block.chime", 30, 64, 10), 100).play());
        assertTrue(gate.admit(SoundGate.key("minecraft:block.glass.break", 10, 64, 10), 100).play());
    }

    @Test
    void aRepeatingEffectFadesToTheFloorAndAPauseResetsIt() {
        SoundGate gate = new SoundGate();
        SoundGate.Rules r = SoundGate.Rules.DEFAULT;
        double last = 2;
        long t = 0;
        for (int i = 0; i < 12; i++, t += 20) { // a zone repeating every second
            SoundGate.Verdict v = gate.admit(CHIME, t);
            assertTrue(v.play());
            assertTrue(v.volume() <= last + 1e-9, "never louder while it keeps repeating");
            assertTrue(v.volume() >= r.floor() - 1e-9);
            assertTrue(v.pitch() > 0.95 && v.pitch() < 1.05);
            last = v.volume();
        }
        assertEquals(r.floor(), last, 1e-9);
        SoundGate.Verdict fresh = gate.admit(CHIME, t + r.quiet() + 1);
        assertEquals(1.0, fresh.volume(), 1e-9, "after a pause it's a new moment, at full volume");
        assertEquals(0, fresh.streak());
    }

    @Test
    void longSamplesGetTheirOwnGapAndAreNotFaded() {
        SoundGate gate = new SoundGate();
        long rain = SoundGate.key("minecraft:weather.rain.above", 0, 0, 0);
        assertTrue(gate.admit(rain, 0, 60).play());
        assertFalse(gate.admit(rain, 30, 60).play());
        SoundGate.Verdict next = gate.admit(rain, 61, 60);
        assertTrue(next.play());
        assertEquals(1, next.streak(), "just past its own gap still counts as the same storm");
    }

    @Test
    void tooManyRepeatsInOneTickAreCappedButFreshSoundsAlwaysPlay() {
        SoundGate gate = new SoundGate();
        for (int i = 0; i < 40; i++) assertTrue(gate.admit(SoundGate.key("minecraft:entity.generic.explode", i * 8, 64, 0), 5).play());
        int played = 0;
        for (int i = 0; i < 40; i++) {
            if (gate.admit(SoundGate.key("minecraft:entity.generic.explode", i * 8, 64, 0), 15).play()) played++;
        }
        assertEquals(SoundGate.Rules.DEFAULT.perTick(), played);
        assertTrue(gate.admit(CHIME, 15).play(), "a fresh sound in the same tick still plays");
    }

    @Test
    void timeGoingBackwardsStartsFreshAndOldKeysArePruned() {
        SoundGate gate = new SoundGate();
        assertTrue(gate.admit(CHIME, 5000).play());
        assertTrue(gate.admit(CHIME, 10).play(), "a new world's clock starts low");
        for (int i = 0; i < 600; i++) gate.admit(SoundGate.key("s" + i, 0, 0, 0), 20 + i / 8);
        gate.admit(CHIME, 10_000);
        gate.admit(CHIME, 10_001);
        assertTrue(gate.tracked() < 100);
    }
}
