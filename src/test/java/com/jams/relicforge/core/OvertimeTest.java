package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.Overtime;
import com.jams.relicforge.core.bearer.MobScaling;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf473: the Backrooms' Overtime clock and what each shift does. */
class OvertimeTest {
    private static final long MIN = 1200;

    @Test
    void shiftsStartAtTenTwentyThirtyFiveAndFiftyMinutes() {
        assertEquals(Overtime.CLOCKED_IN, Overtime.shift(0));
        assertEquals(Overtime.CLOCKED_IN, Overtime.shift(10 * MIN - 1));
        assertEquals(Overtime.LATE, Overtime.shift(10 * MIN));
        assertEquals(Overtime.AFTER_HOURS, Overtime.shift(20 * MIN));
        assertEquals(Overtime.NIGHT_SHIFT, Overtime.shift(35 * MIN));
        assertEquals(Overtime.LIGHTS_OUT, Overtime.shift(50 * MIN));
        assertEquals(Overtime.LIGHTS_OUT, Overtime.shift(500 * MIN));
    }

    @Test
    void tenMinutesOutClearsTwentyIn() {
        assertEquals(10 * MIN, Overtime.drain(30 * MIN, 10 * MIN));
        assertEquals(0, Overtime.drain(20 * MIN, 10 * MIN));
        assertEquals(0, Overtime.drain(5 * MIN, 60 * MIN));
        assertEquals(7 * MIN, Overtime.drain(7 * MIN, 0));
    }

    @Test
    void facsimilesTrailThenCatchUpThenPass() {
        int met = 41; // a level 41 player: rf382 trail 30
        assertEquals(MobScaling.level(met), Overtime.mobLevel(Overtime.CLOCKED_IN, met, 1));
        assertEquals(MobScaling.level(met) + 4, Overtime.mobLevel(Overtime.LATE, met, 1));
        assertEquals(40, Overtime.mobLevel(Overtime.AFTER_HOURS, met, 1));
        assertEquals(44, Overtime.mobLevel(Overtime.NIGHT_SHIFT, met, 1));
        assertEquals(48, Overtime.mobLevel(Overtime.LIGHTS_OUT, met, 1));
        assertEquals(MobScaling.CEILING, Overtime.mobLevel(Overtime.LIGHTS_OUT, 60, 1), "never past the ceiling");
        assertEquals(MobScaling.CEILING, Overtime.mobLevel(Overtime.LIGHTS_OUT, 200, 1));
    }

    @Test
    void neverEasierOnALaterShift() {
        for (int met = 1; met <= 70; met++) {
            for (double strength : new double[]{0, 0.5, 1}) {
                for (int s = 1; s < Overtime.SHIFTS; s++) {
                    assertTrue(Overtime.mobLevel(s, met, strength) >= Overtime.mobLevel(s - 1, met, strength), "met " + met + " shift " + s);
                }
            }
        }
        assertEquals(4, Overtime.mobLevel(Overtime.AFTER_HOURS, 1, 1), "a new player's After hours keeps Late's +4");
        assertEquals(8, Overtime.mobLevel(Overtime.LIGHTS_OUT, 1, 1));
    }

    @Test
    void pressureOnlyGrows() {
        for (int s = 1; s < Overtime.SHIFTS; s++) {
            assertTrue(Overtime.near(s, false) >= Overtime.near(s - 1, false));
            assertTrue(Overtime.near(s, true) >= Overtime.near(s - 1, true));
            assertTrue(Overtime.spawnEvery(s) < Overtime.spawnEvery(s - 1));
            assertEquals(0, Overtime.spawnEvery(s) % 20, "the spawner looks once a second");
            assertTrue(Overtime.eliteChance(s, 0.1) > Overtime.eliteChance(s - 1, 0.1));
            assertTrue(Overtime.damage(s) >= Overtime.damage(s - 1));
            assertTrue(Overtime.cuts(s) > Overtime.cuts(s - 1));
        }
        assertEquals(0.1, Overtime.eliteChance(0, 0.1), 1e-12, "shift 0 keeps the server's own");
        assertEquals(1, Overtime.damage(Overtime.AFTER_HOURS), 1e-12, "damage only from Night shift (O4A)");
        assertEquals(0, Overtime.mutantChance(Overtime.NIGHT_SHIFT), 1e-12);
        assertTrue(Overtime.mutantChance(Overtime.LIGHTS_OUT) > 0);
    }

    @Test
    void rematchRelicsComeARankDown() {
        assertEquals(Rarity.RARE, Overtime.rematchRarity(Rarity.RARE, 0.1));
        assertEquals(Rarity.UNCOMMON, Overtime.rematchRarity(Rarity.RARE, 0.9));
        assertEquals(Rarity.COMMON, Overtime.rematchRarity(Rarity.UNCOMMON, 0.9));
        assertEquals(Rarity.COMMON, Overtime.rematchRarity(Rarity.COMMON, 0.9));
    }
}
