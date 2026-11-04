package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Secrets step 4 and plan 3 (the grand floor): the Research Floor can be walked from the lift to every room, valve,
 * cabinet, tag and dock, up the stairs to the gallery, the office and the catwalk; nobody walks into a cell.
 */
class ResearchPlanTest {
    static final ResearchPlan P = ResearchPlan.FIRST;

    /** Every standable (x, y, z) a walker can reach from the arrival: a step sideways, up or down one block. */
    static boolean[][][] reach() {
        boolean[][][] seen = new boolean[ResearchPlan.X][ResearchPlan.Y][ResearchPlan.Z];
        Deque<int[]> q = new ArrayDeque<>();
        q.add(P.arrival.clone());
        seen[P.arrival[0]][P.arrival[1]][P.arrival[2]] = true;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                for (int dy = -1; dy <= 1; dy++) {
                    int x = c[0] + d[0], y = c[1] + dy, z = c[2] + d[1];
                    if (x < 0 || z < 0 || y < 1 || x >= ResearchPlan.X || z >= ResearchPlan.Z || y >= ResearchPlan.Y - 1) continue;
                    if (seen[x][y][z] || !P.standable(x, y, z)) continue;
                    // A step up needs headroom over where you stand.
                    if (dy == 1 && !(P.at(c[0], c[1] + 2, c[2]) == Kind.AIR || P.at(c[0], c[1] + 2, c[2]) == Kind.TAG)) continue;
                    seen[x][y][z] = true;
                    q.add(new int[] {x, y, z});
                }
            }
        }
        return seen;
    }

    static final boolean[][][] R = reach();

    static boolean besideReached(int x, int y, int z) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int a = x + d[0], b = z + d[1];
            for (int dy = -1; dy <= 0; dy++) {
                int yy = y + dy;
                if (a >= 0 && b >= 0 && yy >= 0 && a < ResearchPlan.X && b < ResearchPlan.Z && yy < ResearchPlan.Y && R[a][yy][b]) return true;
            }
        }
        return false;
    }

    @Test
    void everythingCanBeWalkedTo() {
        assertTrue(P.standable(P.arrival[0], P.arrival[1], P.arrival[2]), "arrival");
        assertTrue(besideReached(P.lift[0], P.lift[1], P.lift[2]), "the lift back");
        assertEquals(Kind.SERVICE_LIFT, P.at(P.serviceLift[0], P.serviceLift[1], P.serviceLift[2]));
        assertTrue(besideReached(P.serviceLift[0], P.serviceLift[1], P.serviceLift[2]), "the service lift");
        assertTrue(besideReached(P.chair[0], P.chair[1], P.chair[2]), "the office chair, upstairs");
        assertEquals(Kind.CHAIR, P.at(P.chair[0], P.chair[1], P.chair[2]));
        for (ResearchPlan.Cell c : P.cells) {
            if (c.valve() == null) continue;
            assertEquals(Kind.VALVE, P.at(c.valve()[0], c.valve()[1], c.valve()[2]));
            assertTrue(besideReached(c.valve()[0], c.valve()[1], c.valve()[2]), "valve of cell " + c.index());
            assertEquals(Kind.CELL_GLASS, P.at(c.front(), ResearchPlan.FLOOR + 2, (c.z0() + c.z1()) / 2), "cell " + c.index() + " behind glass");
            assertEquals(Kind.CELL_GLASS, P.at(c.front(), c.top(), (c.z0() + c.z1()) / 2), "glass up to its top");
        }
        for (int[] cab : P.cabinets) assertTrue(besideReached(cab[0], cab[1], cab[2]), "cabinet at " + cab[0] + "," + cab[1] + "," + cab[2]);
        for (ResearchPlan.Tag t : P.tags) {
            assertTrue(besideReached(t.x(), t.y() - 1, t.z()) || R[t.x()][t.y() - 1][t.z()], "tag");
            assertTrue(P.at(t.x() - 1, t.y(), t.z()) == Kind.WALL || P.at(t.x() - 1, t.y(), t.z()) == Kind.ARCHIVE_WALL, "a tag hangs on a wall");
        }
        for (ResearchPlan.Dock d : P.docks) {
            assertTrue(R[d.x()][d.y()][d.z()], "dock " + d);
            assertEquals(Kind.DOCK, P.at(d.x(), d.y() - 1, d.z()), "dock pad " + d);
        }
        // Nobody can walk into a cell.
        for (ResearchPlan.Cell c : P.cells)
            for (int x = c.x0(); x <= c.x1(); x++) for (int z = c.z0(); z <= c.z1(); z++) for (int y = 0; y < ResearchPlan.Y; y++)
                assertFalse(R[x][y][z], "cell " + c.index() + " is shut");
    }

    @Test
    void theGrandRoomsAreThere() {
        int[] a = P.atrium;
        // Up the stairs: the gallery all round the atrium, the catwalk and the office.
        assertTrue(R[a[0] + 1][ResearchPlan.UPPER + 1][(a[1] + a[3]) / 2], "west gallery");
        assertTrue(R[a[2] - 1][ResearchPlan.UPPER + 1][(a[1] + a[3]) / 2], "east gallery");
        assertTrue(R[90][ResearchPlan.UPPER + 1][40], "the catwalk");
        // The atrium is tall, the jar in its middle full of water over its bubbling base.
        assertEquals(Kind.SKY_GLASS, P.at(a[0] + 1, 24, a[1] + 1));
        assertEquals(Kind.BUBBLER, P.at(P.column[0], ResearchPlan.FLOOR, P.column[1]));
        assertEquals(Kind.WATER, P.at(P.column[0], 20, P.column[1]));
        // Security: the hall can be reached through the checkpoint, its docks and its cradle are there.
        int[] h = P.hall;
        assertTrue(R[P.cradle[0]][P.cradle[1]][P.cradle[2]], "under the cradle");
        assertEquals(Kind.ALARM, P.at(P.cradle[0], h[4] - 2, P.cradle[2]));
        assertTrue(P.docks.stream().filter(d -> d.zone().equals("security")).count() >= 4);
        assertTrue(P.docks.size() >= 12, "docks: " + P.docks.size());
        assertTrue(P.alarms.size() >= 20);
        // Walls nobody can see are left out of the build.
        assertTrue(P.buried(0, 13, 0) || P.at(0, 13, 0) != Kind.WALL);
        assertFalse(P.buried(a[0] - 1, 5, a[1] + 5), "a wall facing the atrium is built");
    }

    /**
     * The Archive folds seamlessly: around each middle aisle, everything from the north wall to the turn is the same as
     * a fold on (one aisle over, a stretch south), so stepping through moves nothing you can see; you land past the
     * turn, never in another fold; and you can always walk back out to the cross aisle.
     */
    @Test
    void theArchiveFoldsSeamlessly() {
        assertEquals(4, P.archiveFolds.size());
        for (int[] f : P.archiveFolds) {
            int ax = f[0], dx = f[2], dz = ResearchPlan.ARCHIVE_FOLD;
            for (int x = ax - 2; x <= ax + 3; x++) for (int y = ResearchPlan.FLOOR; y <= 7; y++)
                for (int z = 46; z + dz <= ResearchPlan.ARCHIVE_STACK_END; z++)
                    assertEquals(P.at(x, y, z), P.at(x + dx, y, z + dz), "fold of aisle " + ax + " at " + x + "," + y + "," + z);
            for (double z = ResearchPlan.ARCHIVE_TURN - ResearchPlan.ARCHIVE_FOLD + 0.2; z < ResearchPlan.ARCHIVE_TURN; z += 0.5) {
                int[] m = P.archiveFold(ax + 1.0, ResearchPlan.FLOOR + 1, z);
                assertNotNull(m, "folds at z " + z);
                assertNull(P.archiveFold(ax + 1.0 + m[0], ResearchPlan.FLOOR + 1, z + m[1]), "lands clear of a fold");
            }
            assertNull(P.archiveFold(ax + 1.0, ResearchPlan.FLOOR + 1, ResearchPlan.ARCHIVE_TURN + 0.5), "past the turn: no fold");
            assertTrue(R[ax][ResearchPlan.FLOOR + 1][ResearchPlan.ARCHIVE_TURN], "aisle " + ax + " reached from the door");
        }
        assertNull(P.archiveFold(5.5, ResearchPlan.FLOOR + 1, 50), "the tag aisle doesn't fold");
        assertNull(P.archiveFold(26, ResearchPlan.FLOOR + 1, 50), "the door aisle doesn't fold");
        assertEquals(Kind.ARCHIVE_FLOOR, P.at(15, ResearchPlan.FLOOR, 60));
        assertEquals(Kind.ARCHIVE_WALL, P.at(15, 3, 45));
        assertEquals(Kind.CABINET, P.at(12, 6, 50));
        assertTrue(P.cabinets.size() >= 30, "drawers: " + P.cabinets.size());
    }

    /**
     * Jams 2026-11-02: the floor wears its runes and its House Script. Rune circuits in the floors, a ring round every
     * cell's glass, carved lintels over the doorways; and signs that name real words, each on a wall, never in the way:
     * every cell numbered, every way out of the atrium numbered with an arrow, the lifts' DOOR.
     */
    @Test
    void runesAndHouseScript() {
        int circuits = 0;
        for (int x = 0; x < ResearchPlan.X; x++) for (int z = 0; z < ResearchPlan.Z; z++) if (P.at(x, ResearchPlan.FLOOR, z) == Kind.RUNE_FLOOR) circuits++;
        assertTrue(circuits > 300, "rune circuits: " + circuits);
        // Every cell has its writ on open floor before it, clear of the House's carvings.
        assertEquals(P.cells.size(), P.cellWrits.size());
        for (ResearchPlan.CellWrit w : P.cellWrits) for (int x = w.x0(); x <= w.x1(); x++) for (int z = w.z0(); z <= w.z1(); z++) {
            assertEquals(Kind.FLOOR, P.at(x, ResearchPlan.FLOOR, z), "writ floor " + x + "," + z);
            assertEquals(Kind.AIR, P.at(x, ResearchPlan.FLOOR + 1, z), "over writ " + x + "," + z);
        }
        for (ResearchPlan.Cell c : P.cells) {
            for (int z = c.z0() - 1; z <= c.z1() + 1; z++) assertEquals(Kind.RUNE_RING, P.at(c.front(), c.top() + 1, z), "ring over cell " + c.index());
            for (int y = ResearchPlan.FLOOR + 1; y <= c.top(); y++) {
                assertEquals(Kind.RUNE_RING, P.at(c.front(), y, c.z0() - 1), "ring beside cell " + c.index());
                assertEquals(Kind.RUNE_RING, P.at(c.front(), y, c.z1() + 1), "ring beside cell " + c.index());
            }
        }
        assertEquals(Kind.RUNE, P.at(55, ResearchPlan.UPPER, 35), "a lintel over the way to the concourse");
        // Jams 2026-11-02: every rune is a real carving, cut on a face that looks onto open floor; every role is there.
        java.util.EnumMap<com.jams.relicforge.core.secret.HouseArrays.Role, Integer> roles = new java.util.EnumMap<>(com.jams.relicforge.core.secret.HouseArrays.Role.class);
        int[][] step = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
        for (ResearchPlan.Carving c : P.carvings) {
            int[] d = step[c.face()];
            Kind front = P.at(c.x() + d[0], c.y() + d[1], c.z() + d[2]);
            assertTrue(front == Kind.AIR || front == Kind.HOUSE_SIGN || front == Kind.TAG, "carving " + c + " faces " + front);
            roles.merge(c.role(), 1, Integer::sum);
            if (c.role() == com.jams.relicforge.core.secret.HouseArrays.Role.RING) assertTrue(c.cell() >= 0, "ring " + c + " knows its cell");
        }
        // (all but the mains' conduits and boiler Kilns: the first floor has no plant storey, HouseMainsTest)
        assertEquals(com.jams.relicforge.core.secret.HouseArrays.Role.values().length - 2, roles.size(), "roles: " + roles);
        assertTrue(P.carvings.size() < 1200, "carvings: " + P.carvings.size());
        for (ResearchPlan.Carving c : P.carvings) if (c.role() == com.jams.relicforge.core.secret.HouseArrays.Role.PLATE)
            assertTrue(R[c.x()][c.y() + 1][c.z()], "a plate is walked over: " + c);
        java.util.Set<String> numbers = new java.util.HashSet<>();
        int words = 0;
        for (ResearchPlan.HouseSign sg : P.signs) {
            assertEquals(Kind.HOUSE_SIGN, P.at(sg.x(), sg.y(), sg.z()));
            int bx = sg.x() - (sg.face() == 1 ? 1 : sg.face() == 3 ? -1 : 0), bz = sg.z() - (sg.face() == 2 ? 1 : sg.face() == 0 ? -1 : 0);
            Kind behind = P.at(bx, sg.y(), bz);
            assertTrue(behind != Kind.AIR && behind != Kind.VOID && behind != Kind.GLASS, "sign at " + sg + " hangs on " + behind);
            com.jams.relicforge.core.secret.Signage.Kind.valueOf(sg.kind());
            for (String w : sg.words()) com.jams.relicforge.core.secret.Word.valueOf(w);
            if (sg.kind().equals("NUMBER")) numbers.add(sg.text());
            if (sg.kind().equals("WORD") && sg.words()[0].equals("DOOR")) words++;
        }
        for (int n = 1; n <= 6; n++) assertTrue(numbers.contains(Integer.toString(n)), "number " + n + ": " + numbers);
        assertEquals(2, words, "DOOR over both lifts");
        assertTrue(P.signs.size() >= 25, "signs: " + P.signs.size());
    }
}
