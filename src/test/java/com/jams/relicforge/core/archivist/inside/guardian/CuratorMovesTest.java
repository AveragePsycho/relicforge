package com.jams.relicforge.core.archivist.inside.guardian;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves.Edge;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves.Maze;
import org.junit.jupiter.api.Test;

import java.util.List;

/** The Curator's rules (G6A): telegraphed moves, its drawer as the weak point, its gaze, and the walls it may reshelve. */
class CuratorMovesTest {
    @Test
    void volleyIsTelegraphedAndLetsGoAtTheModelsRelease() {
        int n = CuratorMoves.TOSS_THROWS;
        int released = 0;
        for (int age = 0; age < CuratorMoves.len(CuratorMoves.TOSS, false); age++) {
            if (!CuratorMoves.releases(age, n)) continue;
            released++;
            assertTrue(age % CuratorMoves.TOSS_CYCLE >= 15, "every throw winds up at least 15 ticks");
            float pose = CuratorMoves.tossPose(age, n);
            assertTrue(pose > 0.6f && pose < 0.66f, "the book leaves the hand where the model lets go (0.62): " + pose);
        }
        assertEquals(n, released, "one book a throw");
        assertEquals(0.5f, CuratorMoves.tossPose(CuratorMoves.TOSS_WIND, n), 1e-4, "wound back to 0.5 at the end of the wind-up");
        assertEquals(0, CuratorMoves.tossPose(n * CuratorMoves.TOSS_CYCLE + 1, n), "still once the volley's thrown");
        assertEquals(CuratorMoves.TOSS_THROWS + 1, CuratorMoves.throwsFor(true), "a book more once it hurries");
    }

    @Test
    void attacksAlternateWithGlidesAndOpenTheDrawer() {
        assertEquals(CuratorMoves.TOSS, CuratorMoves.next(CuratorMoves.GLIDE, 0, 0.0), "reshelving waits its cooldown");
        assertEquals(CuratorMoves.RESHELVE, CuratorMoves.next(CuratorMoves.GLIDE, CuratorMoves.RESHELVE_EVERY, 0.1));
        assertEquals(CuratorMoves.TOSS, CuratorMoves.next(CuratorMoves.GLIDE, CuratorMoves.RESHELVE_EVERY, 0.9));
        assertEquals(CuratorMoves.DRAWER, CuratorMoves.next(CuratorMoves.TOSS, 0, 0.5), "a volley leaves the drawer open");
        assertEquals(CuratorMoves.DRAWER, CuratorMoves.next(CuratorMoves.RESHELVE, 0, 0.5), "so does reshelving");
        assertEquals(CuratorMoves.GLIDE, CuratorMoves.next(CuratorMoves.DRAWER, 0, 0.5));
        assertEquals(CuratorMoves.GLIDE, CuratorMoves.next(CuratorMoves.RIDE, 0, 0.5));
        assertTrue(CuratorMoves.RESHELVE_EVERY >= 400, "at most every 20 s");
        assertTrue(CuratorMoves.RESHELVE_ACT >= 15, "the shelves grind before they move");
        assertTrue(CuratorMoves.DRAWER_T >= 60 && CuratorMoves.DRAWER_T <= 80);
    }

    @Test
    void posesStayInRange() {
        for (float a = -2; a < 90; a += 0.5f) {
            float r = CuratorMoves.reshelvePose(a), d = CuratorMoves.drawerPose(a);
            assertTrue(r >= 0 && r <= 1 && d >= 0 && d <= 1);
        }
        assertEquals(1, CuratorMoves.reshelvePose(CuratorMoves.RESHELVE_ACT), 1e-6, "arms swung back when the shelves move");
        assertEquals(1, CuratorMoves.drawerPose(CuratorMoves.DRAWER_T / 2f), 1e-6);
        assertEquals(0, CuratorMoves.drawerPose(CuratorMoves.DRAWER_T), 1e-6, "shut again at the end");
    }

    @Test
    void theDrawerIsTheWeakPoint() {
        assertEquals(10, CuratorMoves.taken(10, true, false), 1e-9, "open, any hit lands in full");
        assertEquals(15, CuratorMoves.taken(10, true, true), 1e-9, "open, on the drawer, more");
        assertEquals(10, CuratorMoves.taken(10, false, true), 1e-9, "shut, a hit on the drawer still lands");
        assertTrue(CuratorMoves.taken(10, false, false) < 2, "shut, anything else is mostly refused");
        assertEquals(1000, CuratorMoves.health(1), 1e-9);
        assertEquals(1500, CuratorMoves.health(2), 1e-9);
        assertEquals(2500, CuratorMoves.health(4), 1e-9);
        assertTrue(CuratorMoves.BOOK_HIT >= 4 && CuratorMoves.BOOK_HIT <= 10 && CuratorMoves.SHOVE_HIT >= 4 && CuratorMoves.SHOVE_HIT <= 10);
    }

    @Test
    void drawerAndLampSitInItsBoxAsItRides() {
        for (double r = 0; r <= 1; r += 0.1) {
            double[] d = CuratorMoves.drawer(r), l = CuratorMoves.lamp(r);
            assertTrue(Math.abs(d[1]) < 1.5, "the drawer's front is inside its 3-wide box at rail " + r + ": " + d[1]);
            assertTrue(l[0] > d[0] && l[0] < 9.5 + 1.5, "the lamp over the drawer");
        }
        assertTrue(CuratorMoves.drawer(0)[0] < 4, "low on its ladder the drawer is within a sword's reach");
        assertTrue(CuratorMoves.drawer(1)[0] > 6, "high on it, out of reach");
        assertTrue(CuratorMoves.railFor(CuratorMoves.DRAWER) == 0, "the drawer opens low");
    }

    @Test
    void gazeCone() {
        assertTrue(CuratorMoves.inCone(0, 0, 0, 0, 0, 1, 0, 0, 10, CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE));
        assertTrue(CuratorMoves.inCone(0, 0, 0, 0, 0, 1, 2, 0, 10, CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE), "within its edge");
        assertFalse(CuratorMoves.inCone(0, 0, 0, 0, 0, 1, 6, 0, 10, CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE), "outside it");
        assertFalse(CuratorMoves.inCone(0, 0, 0, 0, 0, 1, 0, 0, -3, CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE), "behind it");
        assertFalse(CuratorMoves.inCone(0, 0, 0, 0, 0, 1, 0, 0, 25, CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE), "past its reach");
        assertEquals(0.5, CuratorMoves.rayGap(0, 0, 0, 1, 0, 0, 3, 0.5, 0), 1e-9);
        assertEquals(0.1, CuratorMoves.turn(0, 1, 0.1), 1e-9);
        assertTrue(CuratorMoves.turn(3.1, -3.1, 0.1) > 3.1, "the short way round, across the back");
    }

    /** A little maze on the grid (lines every 4): from a picture, '#' shelf, '.' floor, anything else other. */
    static Maze maze(String... rows) {
        return new Maze() {
            public int at(int x, int z) {
                if (z < 0 || z >= rows.length || x < 0 || x >= rows[z].length()) return OTHER;
                char c = rows[z].charAt(x);
                return c == '#' ? SHELF : c == '.' ? OPEN : OTHER;
            }

            public boolean lineX(int x) {
                return Math.floorMod(x, 4) == 0;
            }

            public boolean lineZ(int z) {
                return Math.floorMod(z, 4) == 0;
            }
        };
    }

    @Test
    void reshelvingShutsDoorwaysThatLeaveAWayOutAndOpensWalls() {
        Maze m = maze(
                "#############",
                "#...#.......#",
                "#...#.......#",
                "#...#.......#",
                "#...#...#...#",
                "#...........#",
                "#...........#",
                "#...........#",
                "#############");
        List<Edge> e = CuratorMoves.edges(m, 6, 4, 12);
        // the doorway from the top-left cell down is its only way out: never shut
        assertFalse(e.stream().anyMatch(x -> x.shut() && x.x0() == 1 && x.z0() == 4), "never seals a dead end");
        // the doorway between the top middle and top right cells: both keep another way out
        assertTrue(e.stream().anyMatch(x -> x.shut() && x.alongZ() && x.x0() == 8 && x.z0() == 1), "shuts a doorway with ways round it");
        // the wall between the top left and top middle cells slides open
        assertTrue(e.stream().anyMatch(x -> !x.shut() && x.alongZ() && x.x0() == 4 && x.z0() == 1), "opens a wall between open cells");
        // the band's outer wall (no open cell past it) never moves
        assertFalse(e.stream().anyMatch(x -> x.z0() == 0 || x.z0() == 8), "the outer shelves stay");
        assertTrue(CuratorMoves.edges(m, 6, 4, 1).size() < e.size(), "only near where it looks");
    }
}
