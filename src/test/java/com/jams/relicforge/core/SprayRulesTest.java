package com.jams.relicforge.core;

import com.jams.relicforge.core.assembly.*;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Assemblies step 5: a Bellows piece's tank, flow, cone and fuels. */
class SprayRulesTest {
    static Assembly sprayer(String nozzle) {
        Mount m = Mount.STANDARD;
        return Assembly.frame(Family.BELLOWS, FrameSize.STANDARD, Rarity.RARE, "minecraft:iron_ingot", 0.5)
                .with("tank", AssembliesCoreTest.part(PartKind.TANK, "standard", m))
                .with("pump", AssembliesCoreTest.part(PartKind.PUMP, "hand", m))
                .with("nozzle", AssembliesCoreTest.part(PartKind.NOZZLE, nozzle, m))
                .with("grip", AssembliesCoreTest.part(PartKind.GRIP, "plain", m));
    }

    @Test
    void aSprayerCompilesToAHeldStreamThatNeedsATankPumpAndNozzle() {
        Profile p = AssemblyCompiler.compile(sprayer("cone"));
        assertTrue(p.ready(), p.missing.toString());
        assertEquals(FireMode.HELD, p.mode);
        assertEquals(2000, p.get("tank"));
        Profile bare = AssemblyCompiler.compile(Assembly.frame(Family.BELLOWS, null, Rarity.COMMON, "", 0.5));
        assertFalse(bare.ready());
        assertTrue(bare.missing.containsAll(java.util.List.of("tank", "pump", "nozzle")));
    }

    @Test
    void thePumpDrawsItsFlowEvenlyOverASecond() {
        int total = 0;
        for (long t = 0; t < 20; t++) total += SprayRules.draw(50, t);
        assertEquals(50, total);
        total = 0;
        for (long t = 0; t < 40; t++) total += SprayRules.draw(70, t);
        assertEquals(140, total);
    }

    @Test
    void aimingNarrowsTheSprayIntoAJetThatReachesFurther() {
        Profile p = AssemblyCompiler.compile(sprayer("cone"));
        assertTrue(SprayRules.cone(p, true) < SprayRules.cone(p, false));
        assertTrue(SprayRules.reach(p, true) > SprayRules.reach(p, false));
        // a point straight ahead is in, one off to the side isn't, one past reach isn't
        assertTrue(SprayRules.inCone(1, 0, 0, 3, 0.2, 0, 30, 6));
        assertFalse(SprayRules.inCone(1, 0, 0, 3, 3, 0, 30, 6));
        assertFalse(SprayRules.inCone(1, 0, 0, 7, 0, 0, 30, 6));
    }

    @Test
    void aTankHoldsOneFuelAndEachFuelHurtsItsOwnWay() {
        assertEquals(SprayRules.Fuel.MOLTEN, SprayRules.Fuel.of("molten:minecraft:iron_ingot"));
        assertEquals(SprayRules.Fuel.LAVA, SprayRules.Fuel.of("lava"));
        assertNull(SprayRules.Fuel.of(""));
        assertTrue(SprayRules.fits("lava", 500, "lava"));
        assertFalse(SprayRules.fits("lava", 500, "water"));
        assertTrue(SprayRules.fits("lava", 0, "water"), "an empty tank takes anything");
        assertTrue(SprayRules.damage(SprayRules.Fuel.MOLTEN, 2, false) > SprayRules.damage(SprayRules.Fuel.LAVA, 2, false));
        assertEquals(0, SprayRules.damage(SprayRules.Fuel.WATER, 2, false));
        assertTrue(SprayRules.damage(SprayRules.Fuel.WATER, 2, true) > 0, "an enderman minds water");
        assertTrue(SprayRules.Fuel.BREW.mist());
    }
}
