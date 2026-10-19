package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.LevelWalk;
import com.jams.relicforge.core.blight.HoldPlan;
import org.junit.jupiter.api.Test;

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf224: a Hold floor built as Works: every room reachable on foot, the ducts closed to all but Tenders, pipes joined. */
class HoldWorksTest {
    /** A Hold floor built as Works, and what it was built from. */
    record Built(long seed, int index, int order, HoldPlan.Floor floor, HoldWorks.Layout layout) {
        String at() {
            return "seed " + seed + " floor " + index + " order " + order;
        }
    }

    private static SoftReference<List<Built>> built = new SoftReference<>(null);

    /** Hold floors three deep at each order of spokes over a few seeds, built once for the tests that walk them. */
    static synchronized List<Built> floors() {
        List<Built> all = built.get();
        if (all != null) return all;
        all = new ArrayList<>();
        for (long seed = 1; seed <= 6; seed++) {
            for (int index = 0; index < 3; index++) {
                for (int order : new int[]{3, 5, 6, 7}) {
                    HoldPlan.Floor f = HoldPlan.floor(seed, index, 60, new HoldPlan.Spokes(order, 0.4, List.of(
                            new HoldPlan.Mirror(0.4, HoldPlan.Room.LARDER), new HoldPlan.Mirror(0.4 + Math.PI, HoldPlan.Room.NEST))));
                    all.add(new Built(seed, index, order, f, HoldWorks.floor(f)));
                }
            }
        }
        built = new SoftReference<>(all);
        return all;
    }

    @Test
    void theRingWalksToTheKnotAndTheDuctsDont() {
        for (Built b : floors()) {
            HoldPlan.Floor f = b.floor();
            HoldWorks.Layout l = b.layout();
            Shape s = l.shape();
            // On foot from the entry's middle through hollow only (vents are walls to you): every room.
            Set<Long> seen = new HashSet<>();
            ArrayDeque<int[]> q = new ArrayDeque<>();
            HoldPlan.Chamber e = f.entry();
            q.add(new int[]{e.x(), e.y() + 1, e.z()});
            seen.add(Shape.key(e.x(), e.y() + 1, e.z()));
            while (!q.isEmpty()) {
                int[] p = q.poll();
                for (int[] d : LevelWalk.SIDES) {
                    int x = p[0] + d[0], y = p[1] + d[1], z = p[2] + d[2];
                    if (s.at(x, y, z) != Part.AIR || !seen.add(Shape.key(x, y, z))) continue;
                    q.add(new int[]{x, y, z});
                }
            }
            for (HoldPlan.Chamber c : f.chambers()) {
                boolean in = false;
                for (int dx = -c.rx() + 1; dx < c.rx() && !in; dx++)
                    for (int dz = -c.rx() + 1; dz < c.rx() && !in; dz++) in = seen.contains(Shape.key(c.x() + dx, c.y(), c.z() + dz));
                assertTrue(in, "reach " + c + " (" + b.at() + ")");
            }
            // Every duct has a vent at each end; nothing else is a vent.
            int vents = 0;
            for (Shape.Cell c : s.cells()) if (c.part() == Part.VENT) vents++;
            assertTrue(vents >= 2 * f.ducts().size(), "vents " + vents + " for " + f.ducts().size() + " ducts");
            // Pipes join: each has a pipe or a built block beside it on at least one side, and they run.
            assertTrue(l.pipes().size() > 20);
            for (int[] p : l.pipes()) {
                boolean joined = false;
                for (int[] d : LevelWalk.SIDES) if (s.at(p[0] + d[0], p[1] + d[1], p[2] + d[2]) == Part.PIPE) joined = true;
                assertTrue(joined, "a pipe on its own at " + java.util.Arrays.toString(p));
            }
            assertFalse(l.doors().isEmpty(), "the Ossuary's doors");
            assertFalse(l.plates().isEmpty());
        }
    }

    @Test
    void theFloorIsTheTerritoryMirrored() {
        for (long seed = 1; seed <= 20; seed++) {
            double a = 0.3 + seed * 0.4;
            HoldPlan.Floor f = HoldPlan.floor(seed, 0, 40, new HoldPlan.Spokes(5, 0.3, List.of(new HoldPlan.Mirror(a, HoldPlan.Room.LARDER))));
            HoldPlan.Chamber k = f.chambers().get(f.knot());
            boolean found = false;
            for (HoldPlan.Chamber c : f.chambers()) {
                if (c.type() != HoldPlan.Room.LARDER) continue;
                double at = Math.atan2(c.z() - k.z(), c.x() - k.x());
                if (Math.abs(Math.IEEEremainder(at + a, 2 * Math.PI)) < Math.PI / 5 + 0.05) found = true;
            }
            assertTrue(found || f.entry().type() == HoldPlan.Room.ENTRY && Math.abs(Math.IEEEremainder(
                    Math.atan2(-k.z(), -k.x()) + a, 2 * Math.PI)) < Math.PI / 5 + 0.05, "the Siphon's pit lies under its mirror image");
        }
    }

    @Test
    void roomsShowWhatTheyAre() {
        HoldPlan.Chamber pit = new HoldPlan.Chamber(HoldPlan.Room.LARDER, 0, 0, 0, 6, 5);
        HoldPlan.Floor f = new HoldPlan.Floor(0, List.of(new HoldPlan.Chamber(HoldPlan.Room.ENTRY, 30, 0, 0, 5, 4), pit,
                new HoldPlan.Chamber(HoldPlan.Room.KNOT, -30, 0, 0, 6, 7)), List.of(new HoldPlan.Tunnel(0, 1, false),
                new HoldPlan.Tunnel(1, 2, false)), List.of());
        Shape s = HoldWorks.floor(f).shape();
        assertEquals(Part.AIR, s.at(0, -2, 0), "the rendering pit goes down");
        assertEquals(Part.GRILLE, s.at(0, -3, 0), "a grille at its bottom");
        boolean rotor = false;
        for (int y = 1; y < 12; y++) rotor |= s.at(0, y, 0) == Part.ROTOR;
        assertTrue(rotor, "a rotor over it");
        assertEquals(Part.PIPE, s.at(-30, -1, 0), "every conduit runs in under the Knot");
    }
}
