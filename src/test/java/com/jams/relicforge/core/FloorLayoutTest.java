package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The unstable Research Floor (Jams 2026-11-02, step 2): every roll docks the four fixed wings and two to four
 * department wings, packs every department cell into a room, and builds a floor you can walk from the lift to every
 * wing, room, cell valve, cabinet and dock.
 */
class FloorLayoutTest {
    @Test
    void everyRollDocksTheFixedWingsAndSomeDepartments() {
        for (long seed = 1; seed <= 200; seed++) {
            FloorLayout l = FloorLayout.roll(seed * 7717, (int) (seed % 5));
            assertEquals(8, l.sockets.size());
            for (FloorLayout.Wing w : new FloorLayout.Wing[] {FloorLayout.Wing.CONTAINMENT, FloorLayout.Wing.SECURITY, FloorLayout.Wing.ARCHIVE, FloorLayout.Wing.OFFICE})
                assertNotNull(l.socket(w), w + " docked, seed " + seed);
            Set<FloorLayout.Department> depts = new HashSet<>();
            for (FloorLayout.Socket s : l.sockets) if (s.wing() == FloorLayout.Wing.DEPARTMENT) assertTrue(depts.add(s.department()), "no department twice");
            assertTrue(depts.size() >= 2 && depts.size() <= 4, "two to four departments: " + depts.size());
            for (FloorLayout.Socket s : l.sockets) if (s.wing() == FloorLayout.Wing.DEPARTMENT) packed(s);
        }
    }

    /** Every off-corridor cell is in exactly one room, and every room's door opens onto a cell beside it. */
    private static void packed(FloorLayout.Socket s) {
        int[][] owner = new int[FloorLayout.CELLS][FloorLayout.CELLS];
        for (int i = 0; i < s.rooms().size(); i++) {
            FloorLayout.Room r = s.rooms().get(i);
            for (int c = r.c0(); c <= r.c1(); c++) for (int w = r.r0(); w <= r.r1(); w++) {
                assertFalse(FloorLayout.corridor(c, w), "a room over the corridor");
                assertEquals(0, owner[c][w], "rooms overlap");
                owner[c][w] = i + 1;
            }
            assertTrue(r.has(r.doorC(), r.doorR()), "door cell in its room");
            assertFalse(r.has(r.intoC(), r.intoR()), "door opens out of its room");
            assertEquals(1, Math.abs(r.intoC() - r.doorC()) + Math.abs(r.intoR() - r.doorR()), "door between neighbours");
        }
        // (The alien lab, step 2: the rest is left to the maze, but most of the wing is still rooms.)
        int rooms = 0;
        for (int c = 0; c < FloorLayout.CELLS; c++) for (int w = 0; w < FloorLayout.CELLS; w++) if (owner[c][w] > 0) rooms++;
        assertTrue(rooms >= 25, "rooms cover " + rooms + " cells");
    }

    @Test
    void theFloorCanBeWalked() {
        for (long seed : new long[] {3, 41, 977, 20261102, 5, 66, 1234, 99991, 31337, 8}) {
            FloorLayout l = FloorLayout.roll(seed, 0);
            ResearchPlan p = ResearchPlan.of(l);
            boolean[] r = reach(p);
            int n = FloorLayout.SIZE;
            assertTrue(p.standable(p.arrival[0], p.arrival[1], p.arrival[2]), "arrival");
            assertTrue(beside(p, r, p.lift), "the lift back");
            assertTrue(beside(p, r, p.serviceLift), "the service lift");
            assertEquals(Kind.CHAIR, p.at(p.chair[0], p.chair[1], p.chair[2]));
            assertTrue(beside(p, r, p.chair), "the office chair, seed " + seed);
            assertNotNull(p.checkpoint, "Security has its checkpoint");
            assertTrue(r[idx(p.catwalk[0], p.catwalk[1], p.catwalk[2])], "up onto the catwalk, seed " + seed);
            // Down to the plant storey: under every street, and in every boiler hall.
            int mid = FloorLayout.TILE + 2, far = 2 * FloorLayout.TILE + FloorLayout.STREET + 2;
            assertTrue(r[idx(mid, ResearchPlan.PLANT + 1, 10)] && r[idx(far, ResearchPlan.PLANT + 1, 280)], "the galleries, seed " + seed);
            for (int[] c : new int[][] {{0, 0}, {2, 0}, {0, 2}, {2, 2}})
                assertTrue(r[idx(c[0] * (FloorLayout.TILE + FloorLayout.STREET) + 30, ResearchPlan.PLANT + 1, c[1] * (FloorLayout.TILE + FloorLayout.STREET) + 30)], "boiler hall " + c[0] + "," + c[1]);
            assertTrue(r[idx(p.cradle[0], p.cradle[1], p.cradle[2])], "under the Head's cradle, seed " + seed);
            assertEquals(6, p.cells.size());
            for (ResearchPlan.Cell c : p.cells) if (c.valve() != null) {
                assertEquals(Kind.VALVE, p.at(c.valve()[0], c.valve()[1], c.valve()[2]));
                assertTrue(beside(p, r, c.valve()), "valve " + c.index() + ", seed " + seed);
            }
            for (int[] cab : p.cabinets) assertTrue(beside(p, r, cab), "cabinet " + cab[0] + "," + cab[1] + "," + cab[2] + ", seed " + seed);
            for (ResearchPlan.Dock d : p.docks) assertTrue(r[idx(d.x(), d.y(), d.z())], "dock " + d + ", seed " + seed);
            // Every department room: somewhere in it can be stood on.
            for (FloorLayout.Socket s : l.sockets) for (FloorLayout.Room room : s.rooms()) {
                int c = FloorLayout.CELL, wx = s.x0() + FloorLayout.MARGIN, wz = s.z0() + FloorLayout.MARGIN;
                boolean any = false;
                for (int x = wx + room.c0() * c + 1; x <= wx + (room.c1() + 1) * c - 2 && !any; x++)
                    for (int z = wz + room.r0() * c + 1; z <= wz + (room.r1() + 1) * c - 2 && !any; z++) any = r[idx(x, ResearchPlan.FLOOR + 1, z)];
                assertTrue(any, s.department() + " " + room.template() + " at " + room.c0() + "," + room.r0() + ", seed " + seed);
            }
            for (ResearchPlan.HouseSign sg : p.signs) assertEquals(Kind.HOUSE_SIGN, p.at(sg.x(), sg.y(), sg.z()));
            assertTrue(p.signs.size() > 30, "signs: " + p.signs.size());
            assertTrue(n > 0);
        }
    }

    static final int LOW = ResearchPlan.PLANT - 1, H = ResearchPlan.Y - LOW;

    static int idx(int x, int y, int z) {
        return ((y - LOW) * FloorLayout.SIZE + z) * FloorLayout.SIZE + x;
    }

    static boolean beside(ResearchPlan p, boolean[] r, int[] at) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy = -1; dy <= 0; dy++) {
            int x = at[0] + d[0], y = at[1] + dy, z = at[2] + d[1];
            if (x >= 0 && z >= 0 && y >= LOW && x < FloorLayout.SIZE && z < FloorLayout.SIZE && y < ResearchPlan.Y && r[idx(x, y, z)]) return true;
        }
        return false;
    }

    /** Every standable spot a walker reaches from the arrival (steps up or down one). */
    static boolean[] reach(ResearchPlan p) {
        int n = FloorLayout.SIZE;
        boolean[] seen = new boolean[n * H * n];
        Deque<int[]> q = new ArrayDeque<>();
        q.add(p.arrival.clone());
        seen[idx(p.arrival[0], p.arrival[1], p.arrival[2])] = true;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy = -1; dy <= 1; dy++) {
                int x = c[0] + d[0], y = c[1] + dy, z = c[2] + d[1];
                if (x < 0 || z < 0 || y <= LOW || x >= n || z >= n || y >= ResearchPlan.Y - 1) continue;
                if (seen[idx(x, y, z)] || !p.standable(x, y, z)) continue;
                if (dy == 1 && !(p.at(c[0], c[1] + 2, c[2]) == Kind.AIR)) continue;
                seen[idx(x, y, z)] = true;
                q.add(new int[] {x, y, z});
            }
        }
        return seen;
    }

    @Test
    void theFirstFloorIsUnchanged() {
        assertNull(ResearchPlan.FIRST.layout);
        assertEquals(ResearchPlan.X, ResearchPlan.FIRST.xs);
        assertTrue(EnumSet.allOf(FloorLayout.Department.class).size() == 6);
    }

    /** Step 4, the building's shift: kept wings stay exactly as they were, the rest move or re-roll, nothing twice. */
    @Test
    void reFilingKeepsOccupiedWingsAndMovesTheRest() {
        for (long seed = 1; seed <= 120; seed++) {
            FloorLayout was = FloorLayout.roll(seed * 131, 0);
            boolean[] keep = new boolean[8];
            for (int s = 0; s < 8; s++) keep[s] = seed % 3 == 0 ? (seed >> s & 3) == 0 : seed % 9 == s;
            int free = 0;
            for (boolean k : keep) if (!k) free++;
            FloorLayout now = FloorLayout.refile(was, was.seed, 1, keep);
            assertEquals(1, now.shift);
            Set<FloorLayout.Department> depts = new HashSet<>();
            for (FloorLayout.Socket s : now.sockets) {
                if (keep[s.index()]) assertFalse(was.changed(now, s.index()), "kept socket " + s.index() + " unchanged, seed " + seed);
                if (s.wing() == FloorLayout.Wing.DEPARTMENT) {
                    assertTrue(depts.add(s.department()), "no department twice");
                    packed(s);
                }
            }
            assertTrue(depts.size() >= 2 && depts.size() <= 4, "two to four departments: " + depts.size());
            for (FloorLayout.Wing w : new FloorLayout.Wing[] {FloorLayout.Wing.CONTAINMENT, FloorLayout.Wing.SECURITY, FloorLayout.Wing.ARCHIVE, FloorLayout.Wing.OFFICE}) {
                FloorLayout.Socket a = was.socket(w), b = now.socket(w);
                assertNotNull(b, w + " still docked");
                if (!keep[a.index()] && free >= 5) assertNotEquals(a.index(), b.index(), w + " moved off its socket, seed " + seed);
            }
            // Saved and loaded, the same layout.
            FloorLayout back = FloorLayout.load(now.seed, now.shift, now.wings(), now.roomSeeds());
            assertNotNull(back);
            for (int s = 0; s < 8; s++) assertFalse(now.changed(back, s), "round trip");
        }
    }

    /** Whoever is in a kept wing sees nothing change round them; the new floor can still be walked everywhere. */
    @Test
    void aKeptWingIsLeftAsItWas() {
        for (long seed : new long[] {3, 977, 20261102}) {
            FloorLayout was = FloorLayout.roll(seed, 0);
            boolean[] keep = new boolean[8];
            keep[(int) (seed % 8)] = true;
            FloorLayout now = FloorLayout.refile(was, seed, 1, keep);
            ResearchPlan a = ResearchPlan.of(was), b = ResearchPlan.of(now);
            FloorLayout.Socket s = was.sockets.get((int) (seed % 8));
            for (int y = a.bottom; y < ResearchPlan.Y; y++)
                for (int x = s.x0(); x < s.x0() + FloorLayout.TILE; x++)
                    for (int z = s.z0(); z < s.z0() + FloorLayout.TILE; z++) {
                        if (x >= b.model[0] - 1 && x <= b.model[0] + ResearchPlan.MODEL && z >= b.model[2] - 1 && z <= b.model[2] + ResearchPlan.MODEL) continue;
                        assertEquals(a.at(x, y, z), b.at(x, y, z), "kept socket " + s.index() + " at " + x + "," + y + "," + z + ", seed " + seed);
                    }
            boolean[] r = reach(b);
            assertTrue(beside(b, r, b.chair), "the office chair after the shift, seed " + seed);
            for (ResearchPlan.Cell c : b.cells) if (c.valve() != null) assertTrue(beside(b, r, c.valve()), "valve after the shift");
        }
    }

    /** The departures board names every socket, the lift shows the floor's number, and the model sits on its plinth. */
    @Test
    void theBoardAndTheModel() {
        FloorLayout l = FloorLayout.roll(41, 3);
        ResearchPlan p = ResearchPlan.of(l);
        int words = 0, numbers = 0;
        for (ResearchPlan.HouseSign sg : p.signs) {
            if (sg.kind().equals("NUMBER") && sg.text().equals(Integer.toString(l.floorNumber()))) numbers++;
            if (sg.kind().equals("WORD")) words++;
        }
        assertTrue(numbers >= 1, "the lift's floor number");
        assertTrue(words >= 8, "a word for every socket: " + words);
        assertNotNull(p.model);
        assertEquals(Kind.PILLAR, p.at(p.model[0] + 5, p.model[1], p.model[2] + 5), "the Core in the middle of the model");
        for (int f = 10; f < 99; f++) assertTrue(FloorLayout.roll(f, f).floorNumber() >= 10 && FloorLayout.roll(f, f).floorNumber() <= 98);
    }
}
