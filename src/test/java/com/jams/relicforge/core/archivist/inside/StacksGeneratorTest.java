package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Way;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;

/**
 * Ring two's generator draws its seeded layout (blight/archivist-inside-design.md G4A): column by column, the blocks
 * stand where the layout's ground says, on every floor, for several world seeds; its organs on their Spots and floors;
 * its stairs, ladders and book lift as blocks; its obstacles as their state says (falling stacks, reshelving, catalogue
 * locks, pulled shelves); and the nave's maze can be walked from the door to every cell the layout reaches.
 */
class StacksGeneratorTest {
    static final long[] SEEDS = {20261020L, 8675309L, 1L};
    static final int LO = RingPlan.FLOOR - 1, HI = RingPlan.FLOOR + RingPlan.WALL;
    static final Set<Fill> SHELVES = EnumSet.of(Fill.SHELF, Fill.BOOKS, Fill.SPECIMEN, Fill.LAMP, Fill.INDEX);

    @AfterAll
    static void back() {
        RingLayouts.seed(0);
    }

    /** One column's fills from LO to HI. */
    static Fill[] column(int d, int l, int zl, StacksPlan.View v) {
        Fill[] out = new Fill[HI - LO + 1];
        int x = StacksPlan.start(d) + l, z = Bands.TWO_Z + zl;
        StacksPlan.column(x, z, LO, HI + 1, v, (bx, by, bz, f, t) -> out[by - LO] = f);
        return out;
    }

    static Fill at(Fill[] c, int y) {
        return c[y - LO];
    }

    /** Whether something other than the plain ground stands at (f, l, zl): an organ, a link, falling stacks, a margin note, the eye. */
    static boolean busy(StacksPlan.Parts P, int f, int l, int zl) {
        if (P.spotAt(f, l, zl) != null || P.link[StacksPlan.idx(l, zl)] >= 0) return true;
        // a ladder's shelf (role 1) sits on a cell's wall; a link's cell is busy on every floor it joins
        for (Link k : P.links) {
            if (Math.abs(l - k.la()) <= 1 && Math.abs(Math.abs(zl + 0.5) - Math.abs(k.za() + 0.5)) <= 2 && (zl >= 0) == (k.za() >= 0)) return true;
        }
        if (f == 0 && (P.fallAt(l, zl) >= 0 || P.markAt(l, zl) >= 0 || Math.hypot(l + 0.5 - StacksPlan.EYE_AT, zl + 0.5) < StacksPlan.SOCKET_R + 1.5)) return true;
        return f == 3 && (P.pullAt(l, zl) >= 0 || P.bridgeAt(l, zl) >= 0);
    }

    @Test
    void columnsDrawTheLayoutsGround() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d : new int[] {0, 2, 5}) {
                DistrictLayout L = StacksPlan.layout(d);
                StacksPlan.Parts P = StacksPlan.parts(d);
                int checked = 0;
                for (int l = 3; l < StacksPlan.DLEN; l++) {
                    for (int zl = -Bands.TWO_HALF; zl < Bands.TWO_HALF; zl++) {
                        // a pier (the nave's wall ground) rises through every floor, ribbed at each deck
                        if (L.ground(0, l, zl) == Ground.WALL) continue;
                        Fill[] c = column(d, l, zl, StacksPlan.FRESH);
                        String at = "seed " + seed + " district " + d + " (" + l + ", " + zl + ")";
                        for (int f = 0; f < StacksPlan.FLOORS; f++) {
                            if (busy(P, f, l, zl)) continue;
                            Ground g = L.ground(f, l, zl);
                            int y = StacksPlan.levelY(f);
                            switch (g) {
                                case FLOOR, READING, RESHELF -> {
                                    assertNotNull(at(c, y), at + " floor " + f + ": a deck");
                                    assertNull(at(c, y + 1), at + " floor " + f + ": room to stand");
                                    assertNull(at(c, y + 2), at + " floor " + f + ": headroom");
                                }
                                case SHELF -> {
                                    int top = f == 3 ? RingPlan.FLOOR + RingPlan.WALL - 1 : y + 10;
                                    for (int yy = y + 1; yy <= top; yy++) assertTrue(SHELVES.contains(at(c, yy)), at + " floor " + f + ": a bookcase at " + yy + ", not " + at(c, yy));
                                    if (f > 0) assertEquals(Fill.PLATE, at(c, y), at + " floor " + f + ": its deck");
                                }
                                case RAIL -> assertEquals(Fill.RAIL, at(c, y + 1), at + " floor " + f + ": a rail");
                                case VOID, HOLE -> {
                                    if (f > 0) assertNull(at(c, y), at + " floor " + f + ": open air");
                                }
                                case LOCK -> assertEquals(Fill.SPECIMEN, at(c, y + 1), at + ": a locked passage");
                                default -> { }
                            }
                            checked++;
                        }
                    }
                }
                assertTrue(checked > 40000, "checked " + checked);
            }
        }
    }

    @Test
    void organsStandOnTheirSpotsAndFloors() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                DistrictLayout L = StacksPlan.layout(d);
                for (Spot s : L.spots) {
                    Fill[] c = column(d, s.l(), s.z(), StacksPlan.FRESH);
                    int y = StacksPlan.levelY(s.floor());
                    String at = "seed " + seed + " district " + d + " " + s;
                    switch (s.thing()) {
                        case BATTERY -> assertEquals(Fill.BATTERY_CORE, at(c, y + 3), at);
                        case SPAWNER -> assertEquals(Fill.MARROW_CORE, at(c, y + 2), at);
                        case WELL -> assertEquals(Fill.FONT, at(c, y + 1), at);
                        case PAD -> assertEquals(Fill.PAD_CORE, at(c, y), at);
                        case INDEX -> assertEquals(Fill.INDEX, at(c, y + 1), at);
                        default -> { }
                    }
                }
                // and the features are those Spots
                for (Feature f : StacksPlan.features()) {
                    if (f.district() != d || f.kind() == Kind.DOOR || f.kind() == Kind.SOCKET) continue;
                    Thing t = f.kind() == Kind.SPAWNER ? Thing.SPAWNER : Thing.valueOf(f.kind().name());
                    Spot s = L.spot(t, f.index());
                    assertEquals(StacksPlan.wrap(StacksPlan.start(d) + s.l()), f.r());
                    assertEquals(s.z(), f.z());
                    assertEquals(s.floor(), StacksPlan.level(f));
                }
            }
        }
    }

    @Test
    void stairsLaddersAndTheLiftAreBlocks() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                DistrictLayout L = StacksPlan.layout(d);
                for (Link k : L.links) {
                    int ya = StacksPlan.levelY(Math.min(k.floorA(), k.floorB())), yb = StacksPlan.levelY(Math.max(k.floorA(), k.floorB()));
                    int side = k.za() >= 0 ? 1 : 0, uc = k.za() >= 0 ? k.za() : -k.za() - 1;
                    String at = "seed " + seed + " district " + d + " " + k;
                    if (k.way() == Way.LIFT) {
                        Fill[] c = column(d, k.la(), k.za(), StacksPlan.FRESH);
                        assertEquals(Fill.LAMP, at(c, RingPlan.FLOOR), at + ": the lift's platform below");
                        assertEquals(Fill.LAMP, at(c, StacksPlan.G3), at + ": and above");
                        for (int y = RingPlan.FLOOR + 1; y < StacksPlan.G3; y++) assertNull(at(c, y), at + ": an open shaft at " + y);
                        continue;
                    }
                    if (k.way() == Way.LADDER) {
                        Fill[] c = column(d, k.la(), StacksLayout.zOf(side, uc - 1), StacksPlan.FRESH);
                        Fill[] back = column(d, k.la(), StacksLayout.zOf(side, uc - 2), StacksPlan.FRESH);
                        for (int y = ya + 1; y <= yb; y++) {
                            assertEquals(Fill.LADDER, at(c, y), at + ": a ladder at " + y);
                            assertNotNull(back[y - LO], at + ": something to lean on at " + y);
                        }
                        assertNull(at(c, yb + 1), at + ": a way off the top");
                        continue;
                    }
                    // a spiral stair: a step a block up each place round, the top one in the upper deck, room over each
                    int steps = 0;
                    for (int dl = 0; dl < 3; dl++) {
                        for (int du = 0; du < 3; du++) {
                            Fill[] c = column(d, k.la() - 1 + dl, StacksLayout.zOf(side, uc - 1 + du), StacksPlan.FRESH);
                            for (int y = ya + 1; y <= yb; y++) if (at(c, y) == Fill.STAIR) {
                                steps++;
                                assertNull(at(c, y + 1), at + ": room on the step at " + y);
                                assertNull(at(c, y + 2), at + ": headroom over the step at " + y);
                            }
                        }
                    }
                    assertEquals(yb - ya, steps, at + ": a step for every block up");
                }
            }
        }
    }

    /** The nave floor's walkable blocks reached from the door: air at feet and head over something solid, a step up
     *  of one block (onto a desk, a well's rim) as a player takes it. */
    static boolean[] walk(int d, StacksPlan.View v) {
        int W = 2 * Bands.TWO_HALF;
        int[] stand = new int[StacksPlan.DLEN * W];
        boolean[] seen = new boolean[stand.length];
        java.util.Arrays.fill(stand, -1);
        for (int l = 3; l < StacksPlan.DLEN; l++) {
            for (int zl = -Bands.TWO_HALF; zl < Bands.TWO_HALF; zl++) {
                Fill[] c = new Fill[4];
                int x = StacksPlan.start(d) + l, z = Bands.TWO_Z + zl;
                StacksPlan.column(x, z, RingPlan.FLOOR, RingPlan.FLOOR + 3, v, (bx, by, bz, f, t) -> c[by - RingPlan.FLOOR] = f);
                // feet one above the floor, or one higher on something a block tall
                stand[l * W + zl + Bands.TWO_HALF] = c[0] != null && c[1] == null && c[2] == null ? 1
                        : c[1] != null && c[2] == null && c[3] == null ? 2 : -1;
            }
        }
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {3, 0});
        seen[3 * W + Bands.TWO_HALF] = true;
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] dd : dirs) {
                int l = p[0] + dd[0], zl = p[1] + dd[1];
                if (l < 3 || l >= StacksPlan.DLEN || zl < -Bands.TWO_HALF || zl >= Bands.TWO_HALF) continue;
                int i = l * W + zl + Bands.TWO_HALF;
                if (seen[i] || stand[i] < 0 || Math.abs(stand[i] - stand[p[0] * W + p[1] + Bands.TWO_HALF]) > 1) continue;
                seen[i] = true;
                q.add(new int[] {l, zl});
            }
        }
        return seen;
    }

    /** Locks open (a wrong order is a puzzle, not a wall), the reshelving section in arrangement {@code k}. */
    static StacksPlan.View opened(int k) {
        return new StacksPlan.View() {
            public boolean lockOpen(int d) { return true; }
            public int reshelved(int d) { return k; }
        };
    }

    @Test
    void theNaveMazeIsWalkedToEveryCellTheLayoutReachesInEveryArrangement() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d : new int[] {1, 3, 4}) {
                DistrictLayout L = StacksPlan.layout(d);
                StacksPlan.Parts P = StacksPlan.parts(d);
                int[] reach = L.fromDoor(true);
                for (int k = 0; k < StacksPlan.ARRANGEMENTS; k++) {
                    boolean[] seen = walk(d, opened(k));
                    int cells = 0;
                    for (int s = 0; s < 2; s++) {
                        for (int i = 0; i < StacksLayout.NI; i++) {
                            for (int J = 0; J < StacksLayout.NJ; J++) {
                                int l = StacksLayout.cellL(i), zl = StacksLayout.zOf(s, StacksLayout.cellU(J));
                                if (L.dist(reach, 0, l, zl) < 0 || busyCell(P, l, zl)) continue;
                                cells++;
                                assertTrue(seen[l * 2 * Bands.TWO_HALF + zl + Bands.TWO_HALF],
                                        "seed " + seed + " district " + d + " arrangement " + k + ": cell (" + l + ", " + zl + ") walked to");
                            }
                        }
                    }
                    assertTrue(cells > 150, "cells " + cells);
                }
            }
        }
    }

    /** A cell whose middle is taken (an organ, a stair's newel, the lift's lamp, falling stacks). */
    static boolean busyCell(StacksPlan.Parts P, int l, int zl) {
        for (int dl = -1; dl <= 1; dl++) for (int dz = -1; dz <= 1; dz++) if (P.spotAt(0, l + dl, zl + dz) != null) return true;
        return P.link[StacksPlan.idx(l, zl)] >= 0 || P.fallAt(l, zl) >= 0;
    }

    @Test
    void theGroundsStateShowsInItsBlocks() {
        boolean sawShelfGap = false, sawLock = false, sawFall = false, sawReshelf = false;
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                DistrictLayout L = StacksPlan.layout(d);
                StacksPlan.Parts P = StacksPlan.parts(d);
                // reshelving: another arrangement moves some shelves
                if (P.reW > 0) {
                    int moved = 0;
                    for (int l = 0; l < StacksPlan.DLEN; l++) for (int zl = -Bands.TWO_HALF; zl < Bands.TWO_HALF; zl++) {
                        if (!P.inReshelf(l, zl)) continue;
                        Fill a = at(column(d, l, zl, opened(0)), RingPlan.FLOOR + 1), b = at(column(d, l, zl, opened(1)), RingPlan.FLOOR + 1);
                        if ((a == null) != (b == null)) moved++;
                    }
                    assertTrue(moved > 4, "reshelving moved " + moved);
                    sawReshelf = true;
                }
                // falling stacks: standing, the stack leans; fallen, the books lie in the way
                for (int g = 0; g < P.groups.size(); g++) {
                    int[] G = P.groups.get(g);
                    final int gg = g;
                    StacksPlan.View down = new StacksPlan.View() {
                        public boolean fallen(int dd, int i) { return dd == P.district && i == gg; }
                    };
                    int zone = G[4] == 1 ? 0 : G[6] == 0 ? -StacksPlan.NAVE + 3 : StacksPlan.NAVE - 4;
                    int l = (G[0] + G[1]) / 2;
                    if (P.spotAt(0, l, zone) != null) continue;
                    assertNull(at(column(d, l, zone, StacksPlan.FRESH), RingPlan.FLOOR + 1), "the way clear under standing stacks");
                    assertEquals(Fill.BOOKS, at(column(d, l, zone, down), RingPlan.FLOOR + 1), "books fallen across the way");
                    sawFall = true;
                }
                // catalogue locks: shut, a wall of glass cases; open, a way through; notes on the nave's edge
                if (P.locks) {
                    assertEquals(StacksPlan.MARKS, P.marks.size());
                    for (int l = 0; l < StacksPlan.DLEN; l++) for (int zl = -Bands.TWO_HALF; zl < Bands.TWO_HALF; zl++) {
                        if (L.ground(0, l, zl) != Ground.LOCK || P.fallAt(l, zl) >= 0) continue;
                        assertEquals(Fill.SPECIMEN, at(column(d, l, zl, StacksPlan.FRESH), RingPlan.FLOOR + 1));
                        assertNull(at(column(d, l, zl, opened(0)), RingPlan.FLOOR + 1));
                        sawLock = true;
                    }
                    for (int[] m : P.marks) {
                        assertEquals(Fill.INDEX, at(column(d, m[0], m[1], StacksPlan.FRESH), RingPlan.FLOOR + 2), "a margin note");
                    }
                }
                // a shelf gap: open air until the shelf's pulled, then a shelf to walk over
                for (int b = 0; b < P.bridges.size(); b++) {
                    int l = P.bridges.get(b) + 2;
                    final int bb = b;
                    StacksPlan.View pulled = new StacksPlan.View() {
                        public boolean pulled(int dd, int i) { return dd == P.district && i == bb; }
                    };
                    assertNull(at(column(d, l, 0, StacksPlan.FRESH), StacksPlan.G3));
                    assertEquals(Fill.SHELF, at(column(d, l, 0, pulled), StacksPlan.G3));
                    assertEquals(Fill.PLATE, at(column(d, l, 10, StacksPlan.FRESH), StacksPlan.G3), "the bridge's stub");
                    sawShelfGap = true;
                }
            }
        }
        assertTrue(sawShelfGap && sawLock && sawFall && sawReshelf, "gap " + sawShelfGap + " lock " + sawLock + " fall " + sawFall + " reshelf " + sawReshelf);
    }

    @Test
    void reshelvingMovesOnOnceAPagePass() {
        RingLayouts.seed(SEEDS[0]);
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            if (StacksPlan.parts(d).reW <= 0) continue;
            long start = InsideRules.PAGE_OFFSET;
            int before = StacksPlan.reshelvedAt(d, start - 1), changes = 0, last = before;
            for (long t = start; t < start + InsideRules.PAGE_EVERY; t++) {
                int k = StacksPlan.reshelvedAt(d, t);
                if (k != last) changes++;
                last = k;
            }
            assertEquals(1, changes, "district " + d);
            assertNotEquals(before, last);
        }
    }
}
