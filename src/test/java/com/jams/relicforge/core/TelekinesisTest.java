package com.jams.relicforge.core;

import com.jams.relicforge.core.control.TelekinesisRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The telekinesis delivery's numbers (rf97c). */
class TelekinesisTest {

    @Test
    void heldThingsStayAtAReachableDistance() {
        assertEquals(TelekinesisRules.MIN_HOLD, TelekinesisRules.holdDistance(0.5), 1e-9);
        assertEquals(4, TelekinesisRules.holdDistance(4), 1e-9);
        assertEquals(TelekinesisRules.MAX_HOLD, TelekinesisRules.holdDistance(15), 1e-9);
    }

    @Test
    void steeringSettlesWithoutOvershootAndIsCapped() {
        double gap = 3;
        for (int t = 0; t < 40; t++) gap -= TelekinesisRules.steer(gap);
        assertTrue(gap >= 0 && gap < 0.01, "settles " + gap);
        assertEquals(TelekinesisRules.MAX_SPEED, TelekinesisRules.steer(100), 1e-9);
    }

    @Test
    void slamsHurtOnlyAtSpeed() {
        double thrown = TelekinesisRules.throwSpeed(2);
        assertEquals(0, TelekinesisRules.slam(0.3, thrown), 1e-9);
        assertEquals(TelekinesisRules.SLAM_SHARE, TelekinesisRules.slam(thrown, thrown), 1e-9);
        assertTrue(TelekinesisRules.slam(1, thrown) < TelekinesisRules.SLAM_SHARE);
        assertTrue(TelekinesisRules.throwSpeed(4) > TelekinesisRules.throwSpeed(0));
    }
}
