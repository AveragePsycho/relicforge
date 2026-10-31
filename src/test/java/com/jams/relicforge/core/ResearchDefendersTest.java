package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.secret.DefenderBodies;
import com.jams.relicforge.core.secret.DefenderBodies.Role;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.SecurityRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plan 3: the Research Floor's robot defenders. Each kind is its own silhouette in the floor's own parts, plated and
 * never grown; the same seed builds the same robot; none of their parts turn up on an ordinary Facsimile; every dock has
 * a kind, and the hall is where the alarm is.
 */
class ResearchDefendersTest {

    @Test
    void eachKindIsItsOwnRobot() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (Role role : Role.values()) {
            int planned = 0;
            for (long seed = 1; seed <= 40; seed++) {
                BodyGenome g = DefenderBodies.body(pool, role, seed * 7919);
                assertEquals(g, DefenderBodies.body(pool, role, seed * 7919), "same seed, same robot");
                assertEquals(role.head, g.head(), role + " head");
                assertEquals(DefenderBodies.SKIN, g.skin());
                assertEquals(role.gait, g.gait());
                assertTrue(g.growths().isEmpty(), "plated, never grown: " + g.growths());
                assertTrue(g.quirks().isEmpty());
                if (g.plan().equals(role.plan)) planned++;
                for (String id : new String[] {g.head(), g.armL(), g.armR(), g.legL()}) {
                    if (id == null) continue;
                    BodyPart p = pool.get(BodyPart.Slot.HEAD, id).or(() -> pool.get(BodyPart.Slot.ARM, id)).or(() -> pool.get(BodyPart.Slot.LEG, id))
                            .orElseThrow();
                    assertTrue(p.requiresAny().contains(DefenderBodies.TAG), id + " is the floor's own");
                }
                Set<String> worn = new HashSet<>();
                g.fixtures().forEach(f -> worn.add(f.part()));
                for (String k : role.kit) assertTrue(worn.contains(k), role + " wears its " + k + ": " + worn);
                assertNotNull(BodyAssembly.assemble(pool, g));
            }
            assertTrue(planned >= 38, role + " stands as a " + role.plan + ": " + planned);
        }
    }

    @Test
    void ordinaryBodiesNeverRollThem() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> theirs = new HashSet<>();
        for (Role r : Role.values()) theirs.addAll(java.util.List.of(r.head, r.armL, r.armR, r.leg));
        theirs.add(DefenderBodies.SKIN);
        theirs.add("security_head");
        for (long seed = 1; seed <= 400; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 31 + 5);
            for (String id : new String[] {g.head(), g.armL(), g.armR(), g.legL(), g.skin()}) assertFalse(theirs.contains(id), id);
            g.fixtures().forEach(f -> assertFalse(Set.of("power_cell", "sensor_mast", "chest_plate", "shoulder_lamp", "blast_shutter",
                    "searchlight", "arc_coils", "turret_pod", "alarm_beacon").contains(f.part()), f.part()));
        }
    }

    @Test
    void everyDockHasAKindAndTheHallIsGuarded() {
        ResearchPlan p = ResearchPlan.PLAN;
        EnumSet<Role> seen = EnumSet.noneOf(Role.class);
        for (int i = 0; i < p.docks.size(); i++) seen.add(DefenderBodies.forDock(p.docks.get(i).zone(), i));
        assertEquals(EnumSet.allOf(Role.class), seen, "every kind stands somewhere");
        assertTrue(SecurityRules.inHall(p, p.cradle[0], p.cradle[1], p.cradle[2]), "the cradle is in the hall");
        assertFalse(SecurityRules.inHall(p, p.arrival[0], p.arrival[1], p.arrival[2]), "arriving sets nothing off");
        // Only the hall's own docks stand in it or in its walls' alcoves; walking past any other sets nothing off.
        for (ResearchPlan.Dock d : p.docks) {
            boolean near = d.x() >= p.hall[0] - 2 && d.x() <= p.hall[3] + 2 && d.z() >= p.hall[2] - 2 && d.z() <= p.hall[5] + 2;
            assertEquals(d.zone().equals("security"), near, "dock " + d);
            if (!d.zone().equals("security")) assertFalse(SecurityRules.inHall(p, d.x(), d.y(), d.z()), "dock " + d);
        }
        assertTrue(SecurityRules.HEAD_REST > SecurityRules.DOCK_REST && SecurityRules.DOCK_REST > SecurityRules.ALARM_TICKS);
    }
}
