package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.fight.BossSpoils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Nether/End step 8: the Dragon's and the Wither's rules (spoils, the cage check, the Knot step). */
class NetherEndBossesTest {

    @Test
    void aCageGetsNoRolls() {
        assertFalse(BossSpoils.real(2, true, 400), "a Wither that never moved");
        assertTrue(BossSpoils.real(40, true, 20));
        assertFalse(BossSpoils.real(40, false, 20), "moved, never reached anyone, over in seconds");
        assertTrue(BossSpoils.real(40, false, BossSpoils.LONG_ENOUGH), "a careful Crew that kept out of its way");
    }

    @Test
    void repeatsHalveTheRolls() {
        assertEquals(1, BossSpoils.chance(0));
        assertEquals(0.5, BossSpoils.chance(1));
        assertEquals(0.125, BossSpoils.chance(3));
        assertTrue(BossSpoils.material(0, 0.99), "the first fight always pays its material");
        assertFalse(BossSpoils.material(2, 0.3));
        assertEquals(BossSpoils.FABLED_BASE, BossSpoils.fabled(0), 1e-9);
        assertEquals(BossSpoils.FABLED_BASE + BossSpoils.FABLED_TOP, BossSpoils.fabled(500), 1e-9);
    }

    @Test
    void theKnotIsASideDoor() {
        assertTrue(Step.KNOT.side());
        assertEquals(Step.KNOT, Step.byId("knot"));
        assertEquals(10, SpineRules.mentorRenown(Step.KNOT));
        assertTrue(SpineRules.mentorWords(Step.KNOT).contains("Dragon"));
    }
}
