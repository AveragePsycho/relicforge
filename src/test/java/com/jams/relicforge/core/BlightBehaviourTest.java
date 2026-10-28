package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.core.blight.Rot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 3: what each mutation does, the shim's attack, the Hive's alert and wound spread. */
class BlightBehaviourTest {

    @Test
    void mutationsGrowWithStrainButStayInBounds() {
        for (int s = 0; s < 2000; s++) {
            assertTrue(Behaviour.power(s + 1) > Behaviour.power(s), "power keeps growing at " + s);
            assertTrue(Behaviour.baseMelee(s + 1) > Behaviour.baseMelee(s));
            assertTrue(Behaviour.senseRange(s) >= 12 && Behaviour.senseRange(s) <= 32);
            assertTrue(Behaviour.combCells(s) >= 3 && Behaviour.combCells(s) <= 8);
            assertTrue(Behaviour.reach(s) >= 4.5 && Behaviour.reach(s) <= 7);
            assertTrue(Behaviour.buds(s) >= 2 && Behaviour.buds(s) <= 4);
            assertTrue(Behaviour.resinSlow(s) >= 0 && Behaviour.resinSlow(s) <= 3);
            assertTrue(Behaviour.tetherSpeed(s) <= 0.26);
            assertTrue(Behaviour.budStrain(s) < Math.max(1, s), "a bud is weaker than its parent");
            assertTrue(Behaviour.woundStrain(s) <= s, "an infection from a wound is never stronger");
        }
        assertEquals(1, Behaviour.power(0), 1e-9);
        assertEquals(2, Behaviour.power(50), 1e-9);
        assertEquals(2, Behaviour.baseMelee(0), 1e-9, "a blighted cow hits like a weak zombie at strain 0");
    }

    @Test
    void combStopsHealingWhenItsCellsAreBroken() {
        assertEquals(0, Behaviour.combHeal(0, 100), 1e-9);
        assertTrue(Behaviour.combHeal(3, 0) > Behaviour.combHeal(2, 0));
        assertTrue(Behaviour.combHeal(3, 60) > Behaviour.combHeal(3, 0));
    }

    @Test
    void theBloomGuardsOnlyItsFront() {
        // yaw 0 faces +z
        assertTrue(Behaviour.inFront(0, 0, 5));
        assertFalse(Behaviour.inFront(0, 0, -5), "behind");
        assertFalse(Behaviour.inFront(0, 5, 0), "to the side, past the arc");
        // yaw 90 faces -x
        assertTrue(Behaviour.inFront(90, -5, 0));
        assertFalse(Behaviour.inFront(90, 5, 0));
        assertTrue(Behaviour.inFront(0, Math.sin(Math.toRadians(60)) * 3, Math.cos(Math.toRadians(60)) * 3), "inside 70 degrees");
    }

    @Test
    void theAlertRipplesOutAndThreadsCarryItFarther() {
        assertEquals(0, Behaviour.alertDelay(0, false));
        assertTrue(Behaviour.alertDelay(20, false) > Behaviour.alertDelay(10, false), "farther flares later");
        assertEquals(0, Behaviour.alertDelay(30, true), "along threads it arrives at once");
        assertTrue(Behaviour.alertRadius(true) > Behaviour.alertRadius(false));
        assertTrue(Behaviour.alertDelay(Behaviour.alertRadius(false), false) < Behaviour.FREEZE,
                "the edge of the Hive flares while the nearest are still frozen");
        assertEquals(Rot.BEAT, Behaviour.FREEZE, "frozen for one beat");
        assertTrue(Behaviour.ALERT_COOLDOWN > Behaviour.FREEZE + Behaviour.alertDelay(Behaviour.alertRadius(false), false),
                "one alert finishes before the next can start");
    }

    @Test
    void attacksGiveYouTimeToSeeThemComing() {
        assertTrue(Behaviour.CORE_LOCK > 0 && Behaviour.CORE_LOCK < Behaviour.CORE_CHARGE, "the aim locks before the shot, after the tell starts");
        assertTrue(Behaviour.CORE_CHARGE + Behaviour.CORE_BEAM < Behaviour.CORE_COOLDOWN, "one charge at a time");
        assertTrue(Behaviour.REACH_OUT + 1 + Behaviour.REACH_BACK <= Behaviour.REACH_COOLDOWN, "the limb is back before it strikes again");
        assertTrue(Behaviour.TETHER_SHOT + Behaviour.TETHER_HOLD < Behaviour.TETHER_COOLDOWN);
        assertTrue(Behaviour.CORE_BEAM_RANGE > Behaviour.CORE_RANGE && Behaviour.TETHER_SNAP > Behaviour.TETHER_RANGE);
        for (int s = 0; s <= 300; s += 10) {
            assertTrue(Behaviour.tetherDrag(s) >= 2 && Behaviour.tetherDrag(s) <= 4, "the reel drags a few blocks, never a fling");
        }
        assertTrue(Behaviour.REEL_GRACE > Behaviour.TETHER_SHOT + Behaviour.TETHER_HOLD, "a pack can't hand you from thread to thread");
        assertTrue(Behaviour.SHOVE_DAMP < 0.5 && Behaviour.SHOVE_GRACE > 0);
        assertEquals(0, Behaviour.resinLift(0), 1e-9);
        assertTrue(Behaviour.resinLift(16) > Behaviour.resinLift(4), "farther throws arc higher");
    }
}
