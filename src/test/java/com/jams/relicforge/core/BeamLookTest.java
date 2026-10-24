package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.BeamLook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BeamLookTest {

    /** Base damage per tier (CastProfile.BASE_DAMAGE): Common to Mythic. */
    private static final double[] TIERS = {15, 25, 40, 70, 110};

    @Test
    void widerWithEveryTier() {
        for (int i = 1; i < TIERS.length; i++) {
            assertTrue(BeamLook.width(TIERS[i]) > BeamLook.width(TIERS[i - 1]), "tier " + i);
            assertTrue(BeamLook.rayWidth(TIERS[i]) > BeamLook.rayWidth(TIERS[i - 1]), "tier " + i);
        }
        // A Mythic beam is at least twice as thick as a Common one, and a levelled one thicker still.
        assertTrue(BeamLook.width(110) >= 1.8 * BeamLook.width(15));
        assertTrue(BeamLook.width(400) > BeamLook.width(110));
        assertTrue(BeamLook.width(1e6) <= 2.0f);
        assertTrue(BeamLook.width(0) >= 0.2f);
    }

    @Test
    void hitsAsWideAsItsDrawn() {
        // rf518: no beam hits narrower than the old fixed pad, and every tier past it reaches further.
        for (double d : new double[]{0, 15, 25}) assertEquals(BeamLook.HIT_PAD, BeamLook.rayReach(d, false), 1e-9);
        assertEquals(BeamLook.HIT_PAD, BeamLook.heldReach(0), 1e-9);
        for (int i = 1; i < TIERS.length; i++) {
            assertTrue(BeamLook.heldReach(TIERS[i]) > BeamLook.heldReach(TIERS[i - 1]), "tier " + i);
            assertTrue(BeamLook.rayReach(TIERS[i], true) >= BeamLook.rayReach(TIERS[i - 1], true), "tier " + i);
        }
        // Half the coloured body: a Rare channel half a block out, a levelled Mythic pillar 1.4 at most.
        assertEquals(BeamLook.width(110) * 0.7, BeamLook.heldReach(110), 1e-6);
        assertEquals(1.4, BeamLook.heldReach(1e6), 1e-6);
        assertTrue(BeamLook.rayReach(110, true) > BeamLook.rayReach(110, false));
    }

    @Test
    void onlyHeavyBeamsShake() {
        for (double d : new double[]{15, 25, 40, 55}) assertEquals(0, BeamLook.channelShake(d), "dps " + d);
        assertTrue(BeamLook.channelShake(110) > 0);
        assertTrue(BeamLook.channelShake(300) > BeamLook.channelShake(110));
        assertTrue(BeamLook.channelShake(1e6) <= 0.35f);
        assertEquals(0, BeamLook.rayKick(70));
        assertTrue(BeamLook.rayKick(200) > 0);
    }

    @Test
    void framesGrowWithPower() {
        assertEquals(0, BeamLook.frames(25));
        assertTrue(BeamLook.frames(40) >= 1);
        assertTrue(BeamLook.frames(110) > BeamLook.frames(40));
        assertEquals(6, BeamLook.frames(1e6));
    }

    @Test
    void channelPowerIsPerSecond() {
        // A 5-tick pulse at intensity 0.25 (a quarter second) is the relic's full damage per second.
        assertEquals(40, BeamLook.channelPower(40, 0.25, 5), 1e-9);
        assertEquals(60, BeamLook.channelPower(40, 1.5, 0), 1e-9);
    }

    @Test
    void packRoundTrips() {
        for (int power : new int[]{0, 1, 40, 333, BeamLook.MAX_POWER}) {
            for (int index = 0; index <= BeamLook.MAX_INDEX; index++) {
                for (int style = 0; style < 4; style++) {
                    float packed = BeamLook.pack(power, index, style);
                    assertEquals(power, BeamLook.power(packed));
                    assertEquals(index, BeamLook.index(packed));
                    assertEquals(style, BeamLook.style(packed));
                }
            }
        }
        assertEquals(BeamLook.MAX_POWER, BeamLook.power(BeamLook.pack(1e9, 0, 0)));
        assertEquals(BeamLook.MAX_INDEX, BeamLook.index(BeamLook.pack(10, 99, 0)));
    }
}
