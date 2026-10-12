package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.UnderbellyPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Underbelly's floor numbering, Crucible stretches and aspects (part 5, step 6). */
class UnderbellyPlanTest {
    @Test
    void floorsAndStretchesRoundTrip() {
        for (int n = 1; n <= 200; n++) {
            int k = UnderbellyPlan.stretch(n);
            int i = n - UnderbellyPlan.floor(k, 0);
            assertTrue(i >= 0 && i < UnderbellyPlan.STRETCH, "floor " + n);
            assertEquals(n, UnderbellyPlan.floor(k, i));
        }
        assertEquals(1, UnderbellyPlan.floor(1, 0));
        assertEquals(5, UnderbellyPlan.floor(1, 4));
        assertEquals(6, UnderbellyPlan.floor(2, 0));
    }

    @Test
    void everyOtherStretchEndsInACrucible() {
        for (int k = 1; k <= 20; k++)
            assertEquals(UnderbellyPlan.floor(k, UnderbellyPlan.STRETCH - 1) % 10 == 0, UnderbellyPlan.crucible(k), "stretch " + k);
    }

    @Test
    void aspectsComeFromEatenPlacesNeverTheAnnex() {
        List<Aspect> eaten = List.of(Aspect.ANNEX, Aspect.CINDER);
        for (int k = 1; k <= 30; k++) assertEquals(Aspect.CINDER, UnderbellyPlan.aspect(7, k, eaten));
        for (int k = 1; k <= 30; k++) assertNotEquals(Aspect.ANNEX, UnderbellyPlan.aspect(7, k, List.of(Aspect.ANNEX)));
        assertEquals(UnderbellyPlan.aspect(42, 3, List.of()), UnderbellyPlan.aspect(42, 3, List.of()));
    }

    @Test
    void strainClimbsAFloorAtATime() {
        assertEquals(201, UnderbellyPlan.strain(200, 1));
        assertEquals(250, UnderbellyPlan.strain(200, 50));
    }
}
