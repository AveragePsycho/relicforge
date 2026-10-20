package com.jams.relicforge.core.archivist.inside.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** The seeded layouts (G1A-G4A), walked for many world seeds: every organ reached, nothing overlapping, counts kept. */
class RingLayoutTest {
    static final int SEEDS = 200;

    static long seed(int k) {
        return k == 0 ? 0 : new Random(k * 7919L).nextLong();
    }

    /** RingProgress's counts for each ring: batteries, spawners, wells. */
    static RingProgress progress(int ring) {
        return ring == 1 ? new RingProgress() : ring == 2 ? RingProgress.stacks() : RingProgress.scriptorium();
    }

    @Test
    void everyDistrictIsWalkableFromDoorToEveryOrganAndTheEye() {
        for (int k = 0; k < SEEDS; k++) {
            for (int ring = 1; ring <= 3; ring++) {
                RingProgress p = progress(ring);
                for (int d = 0; d < RingLayouts.DISTRICTS; d++) {
                    DistrictLayout L = RingLayouts.of(seed(k), ring, d);
                    String at = "seed " + k + " ring " + ring + " district " + d;
                    // counts as RingProgress has them
                    assertEquals(1, L.count(Thing.DOOR), at);
                    assertEquals(1, L.count(Thing.EYE), at);
                    assertEquals(1, L.count(Thing.PAD), at);
                    assertEquals(p.BATTERIES, L.count(Thing.BATTERY), at);
                    assertEquals(p.SPAWNERS, L.count(Thing.SPAWNER), at);
                    assertEquals(p.WELLS, L.count(Thing.WELL), at);
                    assertEquals(ring == 1 ? 0 : 1, L.count(Thing.INDEX), at);
                    assertEquals(ring == 1 ? RingPlan.GRAFTS.length : 0, L.count(Thing.GRAFT), at);
                    // a chain of 3 to 5 pool segments, one fork
                    Set<String> pool = new HashSet<>(Arrays.asList(ring == 1 ? RingOneLayout.POOL : ring == 2 ? StacksLayout.POOL : ScriptoriumLayout.POOL));
                    int chain = 0, shorts = 0, longs = 0;
                    for (Segment s : L.segments) {
                        if (s.lane() == Lane.MAIN && pool.contains(s.type())) chain++;
                        if (s.lane() == Lane.SHORT) shorts++;
                        if (s.lane() == Lane.LONG) longs++;
                    }
                    assertTrue(chain >= 3 && chain <= 5, at + ": " + chain + " segments");
                    assertEquals(1, shorts, at);
                    assertEquals(1, longs, at);
                    // walked from the door: every organ and the eye
                    int[] all = L.fromDoor(true);
                    for (Spot s : L.spots) {
                        int l = s.thing() == Thing.DOOR ? 3 : s.l();
                        assertTrue(L.dist(all, s.floor(), l, s.z()) >= 0, at + ": can't reach " + s);
                    }
                    // the long way round the fork's guard still gets to the eye; past the fork, it is the longer way
                    Spot eye = L.spot(Thing.EYE, 0);
                    int[] safe = L.fromDoor(false);
                    assertTrue(L.dist(safe, 0, eye.l(), eye.z()) >= 0, at + ": no safe way to the eye");
                    Segment sh = null;
                    for (Segment s : L.segments) if (s.lane() == Lane.SHORT) sh = s;
                    int pz = (sh.z0() + sh.z1()) / 2;
                    int brave = L.dist(L.reach(0, sh.l0() - 1, pz, true), 0, sh.l1() + 1, pz);
                    int slow = L.dist(L.reach(0, sh.l0() - 1, pz, false), 0, sh.l1() + 1, pz);
                    assertTrue(brave >= 0 && slow > brave, at + ": across the fork the long way (" + slow + ") isn't longer than the short (" + brave + ")");
                    for (Spot s : L.spots) {
                        if (s.thing() == Thing.DOOR || L.guarded(s.floor(), s.l(), s.z())) continue;
                        assertTrue(L.dist(safe, s.floor(), s.l(), s.z()) >= 0, at + ": only the short way reaches " + s);
                    }
                    // nothing overlaps, and every organ stands on plain floor
                    for (int i = 0; i < L.spots.size(); i++) {
                        Spot a = L.spots.get(i);
                        if (a.thing() != Thing.DOOR) assertTrue(L.clear(a.floor(), a.l(), a.z(), a.radius()), at + ": not on plain floor " + a);
                        for (int j = i + 1; j < L.spots.size(); j++) {
                            Spot b = L.spots.get(j);
                            assertTrue(DistrictLayout.apart(a, b, 1), at + ": " + a + " overlaps " + b);
                        }
                    }
                }
            }
        }
    }

    @Test
    void theSameSeedGivesTheSameDistrictsAndAnotherSeedOthers() {
        for (int ring = 1; ring <= 3; ring++) {
            for (int d = 0; d < RingLayouts.DISTRICTS; d++) {
                DistrictLayout a = RingLayouts.of(42, ring, d), b = RingLayouts.of(42, ring, d), c = RingLayouts.of(43, ring, d);
                assertEquals(a.spots, b.spots);
                assertEquals(a.segments, b.segments);
                assertEquals(a.links, b.links);
                assertEquals(picture(a), picture(b));
                assertNotEquals(picture(a), picture(c), "ring " + ring + " district " + d);
            }
            // the districts of one world aren't copies of each other
            Set<String> seen = new HashSet<>();
            for (int d = 0; d < RingLayouts.DISTRICTS; d++) seen.add(picture(RingLayouts.of(42, ring, d)));
            assertEquals(RingLayouts.DISTRICTS, seen.size());
        }
    }

    static String picture(DistrictLayout L) {
        StringBuilder s = new StringBuilder();
        for (int f = 0; f < L.floors; f++) for (int l = 0; l < L.len; l++) for (int z = -L.half; z < L.half; z++) s.append((char) ('A' + L.ground(f, l, z).ordinal()));
        return s.toString();
    }

    @Test
    void districtsKeepTheirRingsLengthsAndWidths() {
        int sum = 0;
        for (int d = 0; d < RingLayouts.DISTRICTS; d++) {
            DistrictLayout one = RingLayouts.of(7, 1, d), two = RingLayouts.of(7, 2, d), three = RingLayouts.of(7, 3, d);
            assertEquals(Math.floorMod(RingPlan.start((d + 1) % 6) - RingPlan.start(d), RingPlan.LEN), one.len);
            assertEquals(RingPlan.HALF, one.half);
            assertEquals(StacksPlan.DLEN, two.len);
            assertEquals(4, two.floors);
            assertEquals(ScriptoriumPlan.DLEN, three.len);
            sum += one.len;
        }
        assertEquals(RingPlan.LEN, sum);
    }

    @Test
    void ringTwoSpreadsItsBatteriesOverFloorsAndHidesTheIndexDeepInTheMaze() {
        for (int k = 0; k < SEEDS; k++) {
            for (int d = 0; d < RingLayouts.DISTRICTS; d++) {
                DistrictLayout L = StacksLayout.build(seed(k), d);
                String at = "seed " + k + " district " + d;
                Set<Integer> floors = new HashSet<>();
                for (Spot s : L.spots(Thing.BATTERY)) floors.add(s.floor());
                assertEquals(3, floors.size(), at + ": batteries on three floors");
                // every floor is walked on
                int[] reach = L.fromDoor(true);
                for (int f = 0; f < 4; f++) {
                    boolean any = false;
                    for (int l = 0; l < L.len && !any; l++) for (int z = -L.half; z < L.half && !any; z++) any = L.dist(reach, f, l, z) >= 0;
                    assertTrue(any, at + ": floor " + f + " reached");
                }
                // the index stone in the nave's maze, further from the door than most of it
                Spot index = L.spot(Thing.INDEX, 0);
                assertEquals(0, index.floor());
                assertTrue(Math.abs(index.z() + 0.5) > StacksLayout.NAVE, at + ": index in a wing");
                int far = L.dist(reach, 0, index.l(), index.z());
                List<Integer> maze = new ArrayList<>();
                for (int l = 0; l < L.len; l++) {
                    for (int z = -L.half; z < L.half; z++) {
                        if (Math.abs(z + 0.5) <= StacksLayout.NAVE) continue;
                        int dd = L.dist(reach, 0, l, z);
                        if (dd >= 0) maze.add(dd);
                    }
                }
                maze.sort(null);
                assertTrue(far >= maze.get(maze.size() * 3 / 4), at + ": index at " + far + " steps");
                // stairs, ladders and a book lift
                Set<String> ways = new HashSet<>();
                for (DistrictLayout.Link link : L.links) ways.add(link.way().name());
                assertTrue(ways.containsAll(List.of("STAIRS", "LADDER", "LIFT")), at);
            }
        }
    }

    @Test
    void theMazeSpansEveryCellAndHasLoops() {
        Random rnd = new Random(5);
        Maze tree = new Maze(30, 8);
        tree.room(4, 2, 2, 2);
        tree.carve(rnd, 0);
        Maze loopy = new Maze(30, 8);
        loopy.carve(rnd, 0.15);
        // a tree has cells - 1 passages (a room's insides count as passages too, and close one loop); loops add more
        assertEquals(30 * 8 - 1 + 1, passages(tree));
        assertTrue(passages(loopy) > 30 * 8 - 1 + 10);
        for (Maze m : new Maze[] {tree, loopy}) {
            boolean[] seen = new boolean[m.w * m.h];
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            q.add(new int[] {0, 0});
            seen[0] = true;
            int count = 1;
            while (!q.isEmpty()) {
                int[] c = q.poll();
                int[][] n = {{c[0] + 1, c[1]}, {c[0] - 1, c[1]}, {c[0], c[1] + 1}, {c[0], c[1] - 1}};
                for (int[] x : n) {
                    if (!m.on(x[0], x[1]) || seen[m.at(x[0], x[1])] || !m.open(c[0], c[1], x[0], x[1])) continue;
                    seen[m.at(x[0], x[1])] = true;
                    count++;
                    q.add(x);
                }
            }
            assertEquals(m.w * m.h, count);
        }
    }

    static int passages(Maze m) {
        int n = 0;
        for (int i = 0; i < m.w; i++) for (int j = 0; j < m.h; j++) { if (m.east[m.at(i, j)]) n++; if (m.south[m.at(i, j)]) n++; }
        return n;
    }
}
