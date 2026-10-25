package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.HitCap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf557: a full-health player never dies to one Facsimile blow; a wounded one gets no grace. */
class HitCapTest {
    @Test
    void aFullHealthPlayerKeepsAThird() {
        assertEquals(14f, HitCap.capped(45f, 20f, 20f), 1e-4);
        assertEquals(14f, HitCap.capped(45f, 18.5f, 20f), 1e-4, "above 90%");
        assertEquals(6f, HitCap.capped(6f, 20f, 20f), 1e-4, "a small blow is untouched");
    }

    @Test
    void aWoundedPlayerTakesTheWholeBlow() {
        assertEquals(45f, HitCap.capped(45f, 18f, 20f), 1e-4);
        assertEquals(45f, HitCap.capped(45f, 5f, 20f), 1e-4);
    }
}
