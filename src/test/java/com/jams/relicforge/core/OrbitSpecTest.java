package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.conjure.OrbitSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Orbiting constructs as real objects (rf89): forms, positions, damage spread and the hurl binding. */
class OrbitSpecTest {

    @Test
    void everyOrbitFormIsInThePoolAndOnlyOrbitsRollIt() {
        var pool = DefaultAxisPool.create();
        for (String f : OrbitSpec.FORMS) {
            var e = pool.get(AxisType.FORM, f).orElseThrow(() -> new AssertionError("missing form " + f));
            assertEquals(java.util.Set.of("orbiting"), e.requiresAny());
        }
        assertTrue(pool.get(AxisType.DELIVERY, "orbiting_constructs").orElseThrow().provides().contains("orbiting"));
        // An old formless orbit is a ring of blades.
        assertEquals(OrbitSpec.BLADES, OrbitSpec.of("", 0).form());
        assertEquals(0, OrbitSpec.index(""));
    }

    @Test
    void aCreatureOnTheRingTakesWhatThePulseUsedToDeal() {
        for (String f : OrbitSpec.FORMS) {
            for (int rarity = 0; rarity < 5; rarity++) {
                OrbitSpec o = OrbitSpec.of(f, rarity);
                assertEquals(1.0, o.hitShare() * o.passesPerSecond(), 1e-9, f);
                assertTrue(o.count() >= 2 && o.count() <= 6, f);
            }
        }
        // Slow heavy stones land far bigger blows than a fast swarm of shards.
        assertTrue(OrbitSpec.of("boulders", 0).hitShare() > 3 * OrbitSpec.of("shards", 0).hitShare());
        assertTrue(OrbitSpec.of("boulders", 0).knockback() > OrbitSpec.of("blades", 0).knockback());
    }

    @Test
    void constructsAreEvenlySpacedAndTheNearestOneIsPicked() {
        OrbitSpec o = OrbitSpec.of("blades", 2);
        assertEquals(4, o.count());
        double t = 37;
        for (int i = 1; i < o.count(); i++) {
            assertEquals(Math.PI / 2, o.angle(i, t) - o.angle(i - 1, t), 1e-9);
        }
        boolean[] all = {true, true, true, true};
        assertEquals(2, o.nearest(o.angle(2, t) + 0.2, t, all));
        boolean[] gone = {true, true, false, true};
        int n = o.nearest(o.angle(2, t) + 0.2, t, gone);
        assertTrue(n == 1 || n == 3);
        assertEquals(-1, o.nearest(0, t, new boolean[4]));
        assertTrue(OrbitSpec.flightTicks(24) <= 16);
        assertEquals(2, OrbitSpec.flightTicks(0.5));
    }

    @Test
    void hurlingTakesSneakCastOverTheSecondaryWhileTheOrbitIsUp() {
        var b = CastBindings.assign(List.of(
                Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST),
                Action.of(OrbitSpec.LOOSE_ACTION, OrbitSpec.LOOSE_PRIORITY, Input.SNEAK_CAST)));
        assertEquals(OrbitSpec.LOOSE_ACTION, b.idFor(Input.SNEAK_CAST));
        assertNull(b.idFor(Input.CAST), "a plain press still switches the orbit off");
    }
}
