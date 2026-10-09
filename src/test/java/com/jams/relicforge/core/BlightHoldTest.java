package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.HoldPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, part 2 step 1: a Hold's floors. */
class BlightHoldTest {

    @Test
    void floorsAreConnectedWithTheKnotFarthestAndTheOssuaryADeadEnd() {
        for (long seed = 1; seed <= 60; seed++) {
            for (int index = 0; index < 5; index++) {
                HoldPlan.Floor f = HoldPlan.floor(seed, index, 40);
                assertEquals(f, HoldPlan.floor(seed, index, 40), "seeded");
                assertEquals(HoldPlan.Room.ENTRY, f.entry().type());
                assertTrue(f.chambers().size() >= 5, "rooms: " + f.chambers().size());
                int[] d = f.depths();
                for (int i = 0; i < d.length; i++) assertTrue(d[i] >= 0, "every room reachable");
                int knot = f.knot();
                assertTrue(knot > 0);
                int oss = f.ossuary();
                for (int i = 0; i < d.length; i++) assertTrue(i == oss || d[i] <= d[knot], "the Knot is the farthest (its Ossuary aside)");
                assertTrue(oss > 0, "every floor has its Ossuary");
                assertEquals(1, f.links(oss).size(), "the Ossuary is a dead end");
                assertTrue(f.chambers().stream().anyMatch(c -> c.type() == HoldPlan.Room.NEST), "it has a population");
                List<HoldPlan.Chamber> cs = f.chambers();
                for (int i = 0; i < cs.size(); i++) {
                    for (int j = i + 1; j < cs.size(); j++) {
                        HoldPlan.Chamber a = cs.get(i), b = cs.get(j);
                        double h = Math.hypot(a.x() - b.x(), a.z() - b.z());
                        assertTrue(h >= a.rx() + b.rx() || Math.abs(a.y() - b.y()) >= a.ry() + b.ry(), "rooms don't overlap");
                    }
                }
            }
        }
    }

    @Test
    void holdsDeepenWithStrain() {
        assertEquals(1, HoldPlan.floors(0));
        assertEquals(5, HoldPlan.floors(1000));
        assertTrue(HoldPlan.rooms(4, 200) <= 12);
        assertTrue(HoldPlan.floorStrain(10, 2) > HoldPlan.floorStrain(10, 0));
        HoldPlan.Chamber c = new HoldPlan.Chamber(HoldPlan.Room.NEST, 0, 0, 0, 5, 4);
        assertTrue(HoldPlan.inside(c, 0, 1, 0));
        assertFalse(HoldPlan.inside(c, 0, -1, 0), "the floor is solid");
        assertFalse(HoldPlan.inside(c, 6, 1, 0));
        assertFalse(HoldPlan.inside(c, 0, 5.5, 0));
    }
}
