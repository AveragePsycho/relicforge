package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.AirWave;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Bent-air shockwave timing (rf79). */
class AirWaveTest {

    @Test
    void theShellRacesOutAndReachesItsRadius() {
        float r = 6;
        float life = AirWave.life(r);
        assertEquals(AirWave.START_RADIUS, AirWave.radius(0, r), 1e-6);
        assertEquals(r, AirWave.radius(life, r), 1e-5);
        float last = -1, lastStep = Float.MAX_VALUE;
        for (float age = 0; age <= life; age += 1) {
            float now = AirWave.radius(age, r);
            assertTrue(now >= last);
            if (last >= 0) {
                assertTrue(now - last <= lastStep + 1e-5, "it eases out, never speeds up");
                lastStep = now - last;
            }
            last = now;
        }
        // Bigger blasts take longer, and the band widens as it spreads.
        assertTrue(AirWave.life(10) > AirWave.life(3));
        assertTrue(AirWave.thickness(life, r) > AirWave.thickness(0, r));
    }

    @Test
    void itSnapsInThenFadesToNothing() {
        float r = 5, life = AirWave.life(r);
        assertEquals(0, AirWave.strength(-1, r, 1));
        assertEquals(0, AirWave.strength(life, r, 1));
        assertTrue(AirWave.done(life, r));
        assertFalse(AirWave.done(life - 0.5f, r));
        float peakAge = 0, peak = 0;
        for (float age = 0; age < life; age += 0.25f) {
            float s = AirWave.strength(age, r, 1);
            assertTrue(s >= 0 && s <= 1);
            if (s > peak) { peak = s; peakAge = age; }
        }
        assertTrue(peakAge <= AirWave.ATTACK_TICKS + 0.25f, "strongest right after the blast");
        assertTrue(AirWave.strength(life * 0.8f, r, 1) < peak * 0.25f);
        assertEquals(2 * AirWave.strength(3, r, 1), AirWave.strength(3, r, 2), 1e-6);
    }
}
