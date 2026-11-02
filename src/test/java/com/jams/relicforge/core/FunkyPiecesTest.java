package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Research Floor's funky pieces (Jams 2026-11-02, step 5): every fold lands you on your feet, and the pieces that
 * fold (the ring, the Penrose stair, the bigger-inside store, the observation gallery, the lagging door) can be walked to.
 */
class FunkyPiecesTest {
    /** Floors with a Physics wing (where the funky pieces live). */
    static List<FloorLayout> physics(int want) {
        List<FloorLayout> out = new ArrayList<>();
        for (long seed = 1; out.size() < want && seed < 2000; seed++) {
            FloorLayout l = FloorLayout.roll(seed * 911, 0);
            for (FloorLayout.Socket s : l.sockets) if (s.department() == FloorLayout.Department.PHYSICS) { out.add(l); break; }
        }
        return out;
    }

    @Test
    void physicsHasItsPieces() {
        int penrose = 0, observation = 0, turned = 0, bigger = 0;
        for (FloorLayout l : physics(12)) {
            ResearchPlan p = ResearchPlan.of(l);
            for (FloorLayout.Socket s : l.sockets) if (s.department() == FloorLayout.Department.PHYSICS)
                for (FloorLayout.Room r : s.rooms()) switch (r.template()) {
                    case "penrose" -> penrose++;
                    case "observation" -> observation++;
                    case "turned_lab" -> turned++;
                    case "bigger" -> bigger++;
                    default -> {}
                }
            assertNotNull(p);
        }
        assertTrue(penrose >= 8 && observation >= 5 && turned >= 3 && bigger >= 8, penrose + " " + observation + " " + turned + " " + bigger);
    }

    @Test
    void everyFoldLandsYouOnYourFeet() {
        int folds = 0, deep = 0, up = 0;
        for (FloorLayout l : physics(10)) {
            ResearchPlan p = ResearchPlan.of(l);
            boolean[] r = FloorLayoutTest.reach(p);
            for (ResearchPlan.Fold f : p.folds) {
                folds++;
                if (f.dy() < 0 && f.y0() < ResearchPlan.FLOOR + 2) deep++;
                if (f.dy() < 0 && f.y0() > ResearchPlan.FLOOR + 2) up++;
                boolean any = false;
                for (int x = f.x0(); x <= f.x1(); x++) for (int z = f.z0(); z <= f.z1(); z++) for (int y = f.y0(); y <= f.y1(); y++) {
                    if (!p.standable(x, y, z)) continue;
                    any = true;
                    double[] to = f.to(x + 0.5, y, z + 0.5);
                    assertTrue(p.standable((int) Math.floor(to[0]), (int) Math.floor(to[1]), (int) Math.floor(to[2])),
                            "fold " + f + " from " + x + "," + y + "," + z + " lands in " + p.at((int) Math.floor(to[0]), (int) Math.floor(to[1]), (int) Math.floor(to[2])));
                    // ...and wherever it's taken from can be walked to (but the way back up out of a store under the floor).
                    if (f.dy() <= 0) assertTrue(r[FloorLayoutTest.idx(x, y, z)], "fold reachable " + f + " at " + x + "," + y + "," + z);
                }
                assertTrue(any, "somewhere to stand in " + f);
            }
        }
        assertTrue(folds > 20 && deep >= 5 && up >= 5, folds + " folds, " + deep + " stores, " + up + " stairs");
    }

    /** The bottom of every Penrose stair is on the plant floor and walks out to a gallery. */
    @Test
    void thePenroseStairGoesDownToThePlant() {
        int stairs = 0;
        for (FloorLayout l : physics(10)) {
            ResearchPlan p = ResearchPlan.of(l);
            boolean[] r = FloorLayoutTest.reach(p);
            for (ResearchPlan.Fold f : p.folds) {
                if (f.dy() >= 0 || f.y0() < ResearchPlan.FLOOR + 2) continue;   // (the stair's seam: high up, dropping one round)
                stairs++;
                // One round under the stair's foot (below its seam by two rounds) is the plant floor.
                int x = f.x0(), z = f.z0(), y = f.y0() + 1 + 2 * (int) f.dy();
                assertEquals(ResearchPlan.PLANT + 1, y);
                assertTrue(p.standable(x, y, z) && r[FloorLayoutTest.idx(x, y, z)], "down to the plant at " + x + "," + z);
            }
        }
        assertTrue(stairs >= 6, "stairs: " + stairs);
    }

    /** The lagging door: a way in at the socket a wing left, opening on its way in where it went, both stood on. */
    @Test
    void theLaggingDoorOpensOntoLastShiftsWing() {
        int doors = 0;
        for (long seed = 1; seed <= 40; seed++) {
            FloorLayout was = FloorLayout.roll(seed * 37, 0);
            FloorLayout now = FloorLayout.refile(was, was.seed, 1, new boolean[8]);
            ResearchPlan p = ResearchPlan.of(now);
            for (FloorLayout.Socket s : was.sockets) {
                if (!s.wing().fixed() || now.sockets.get(s.index()).wing() == FloorLayout.Wing.SEALED) continue;
                ResearchPlan.Fold f = p.doorFold(s.index(), now.socket(s.wing()).index());
                assertNotNull(f, "a door at " + s.index());
                doors++;
                int mx = (f.x0() + f.x1()) / 2, mz = (f.z0() + f.z1()) / 2, y = ResearchPlan.FLOOR + 1;
                assertTrue(p.standable(mx, y, mz), "the way in at " + mx + "," + mz);
                double[] to = f.to(mx + 0.5, y, mz + 0.5);
                assertTrue(p.standable((int) Math.floor(to[0]), y, (int) Math.floor(to[2])), "lands in a way in, seed " + seed);
            }
        }
        assertTrue(doors > 40);
    }
}
