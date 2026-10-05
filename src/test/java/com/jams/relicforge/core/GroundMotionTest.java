package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.GroundMotion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Physical rubble numbers: the heave ring and chunk bounces (rf73). */
class GroundMotionTest {

    @Test
    void theHeaveIsARingThatTravelsOutAndSettles() {
        float radius = 4;
        // The block that was hit breaks, it doesn't heave.
        for (float age = 0; age < 20; age++) assertEquals(0, GroundMotion.lift(0.3, age, radius, 1));
        // A block 2 out rises after one 1 out, and both are down again by the end.
        float firstNear = -1, firstFar = -1;
        for (float age = 0; age < 30; age += 0.5f) {
            if (firstNear < 0 && GroundMotion.lift(1, age, radius, 1) > 0) firstNear = age;
            if (firstFar < 0 && GroundMotion.lift(2, age, radius, 1) > 0) firstFar = age;
        }
        assertTrue(firstNear >= 0 && firstFar > firstNear);
        for (double d = 0; d <= radius; d += 0.25) assertEquals(0, GroundMotion.lift(d, GroundMotion.heaveLife(radius), radius, 1));
        // Nothing beyond the radius, and nearer blocks lift higher at their peak.
        assertEquals(0, GroundMotion.lift(radius + 0.5, 8, radius, 1));
        assertTrue(peak(1, radius) > peak(3, radius));
        assertTrue(peak(1, radius) <= GroundMotion.HEAVE_LIFT + 1e-6);
    }

    private static float peak(double d, float radius) {
        float best = 0;
        for (float age = 0; age < 30; age += 0.1f) best = Math.max(best, GroundMotion.lift(d, age, radius, 1));
        return best;
    }

    @Test
    void chunksBounceLowerEachTimeThenRest() {
        double vy = -0.6;
        int bounces = 0;
        while (vy != 0 && bounces < 20) {
            double up = GroundMotion.bounce(vy);
            if (up == 0) break;
            assertTrue(up > 0 && up < -vy);
            vy = -up; // falls back from the same height at the same speed
            bounces++;
        }
        assertTrue(bounces >= 1 && bounces < 5, "bounces " + bounces);
        assertEquals(0, GroundMotion.bounce(-0.05));
        assertEquals(0.2, GroundMotion.bounce(0.2)); // rising: not a landing
    }

    @Test
    void earthHeavesForceHeavesLessNecroticThrowsBone() {
        assertEquals(1f, GroundMotion.of(List.of("earth")).heave());
        assertTrue(GroundMotion.of(List.of("force")).heave() < 1f);
        assertTrue(GroundMotion.of(List.of("necrotic")).bone());
        assertEquals(0f, GroundMotion.of(List.of("fire")).heave());
        assertTrue(GroundMotion.of(List.of("fire")).chunks() > 0);
        assertEquals(1f, GroundMotion.of(List.of("fire", "earth")).heave());
    }
}
