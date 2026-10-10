package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HivePlanTest {
    @Test
    void plansAreSeededAndUseTheOrders() {
        for (long seed = 0; seed < 40; seed++) {
            HivePlan.Plan a = HivePlan.plan(seed), b = HivePlan.plan(seed);
            assertEquals(a, b);
            int order = a.order();
            assertTrue(Arrays.stream(HivePlan.ORDERS).anyMatch(o -> o == order));
            assertEquals(HivePlan.apex(a, 30).cells(), HivePlan.apex(b, 30).cells());
        }
    }

    @Test
    void worksStandOnSpokesAwayFromTheApex() {
        for (long seed = 0; seed < 40; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            HivePlan.Site apex = p.site(HivePlan.Kind.APEX);
            assertEquals(0, apex.x());
            assertEquals(0, apex.z());
            for (HivePlan.Kind k : List.of(HivePlan.Kind.SIPHON, HivePlan.Kind.FOUNDRY)) {
                HivePlan.Site s = p.site(k);
                double a = Math.atan2(s.z(), s.x()), spoke = p.spoke(s.spoke());
                assertTrue(Math.abs(Math.IEEEremainder(a - spoke, 2 * Math.PI)) < 0.06, k + " seed " + seed);
                // Open ground between its terrace and the Apex's apron.
                for (int x = -60; x <= 60; x++)
                    for (int z = -60; z <= 60; z++)
                        if (Shape.poly(x - s.x(), z - s.z(), p.order(), p.turn()) <= s.radius() + 4)
                            assertTrue(Shape.poly(x, z, p.order(), p.turn()) > apex.radius(), k + " seed " + seed);
            }
            assertFalse(p.site(HivePlan.Kind.SIPHON).spoke() == p.site(HivePlan.Kind.FOUNDRY).spoke());
        }
    }

    @Test
    void thePlinthSealsTheHeart() {
        for (long seed = 0; seed < 20; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            Shape s = HivePlan.apex(p, 60);
            // The Heart's own cell is left to the Heart; the chamber round it is open.
            assertEquals(null, s.at(0, 0, 0));
            assertEquals(Part.AIR, s.at(1, 1, 0));
            // Nothing walks out: a flood through every cell not built never gets past the plinth.
            int lim = HivePlan.plinth(p.order(), p.proportion()) + 1;
            java.util.Set<Long> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            todo.add(new int[]{1, 1, 0});
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                Part q = s.at(c[0], c[1], c[2]);
                if ((q != null && q.built) || !seen.add(Shape.key(c[0], c[1], c[2]))) continue;
                assertTrue(Shape.poly(c[0], c[2], p.order(), p.turn()) <= lim && c[1] >= -1 && c[1] <= HivePlan.PLINTH_TOP,
                        "seed " + seed + " escapes at " + Arrays.toString(c));
                for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                    todo.add(new int[]{c[0] + d[0], c[1] + d[1], c[2] + d[2]});
            }
        }
    }

    @Test
    void theApexGrowsWithStrain() {
        HivePlan.Plan p = HivePlan.plan(3);
        int last = 0;
        for (int strain = 0; strain <= 300; strain += 10) {
            int top = maxY(HivePlan.apex(p, strain));
            assertTrue(top >= last, "strain " + strain);
            last = top;
        }
        assertEquals(24, HivePlan.apexHeight(0));
        assertEquals(96, HivePlan.apexHeight(1000));
        assertFalse(HivePlan.crown(49));
        assertTrue(HivePlan.crown(50));
        assertEquals(4, HivePlan.galleries(500));
    }

    @Test
    void conduitsAreUnbroken() {
        for (long seed = 0; seed < 40; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            for (HivePlan.Kind k : List.of(HivePlan.Kind.SIPHON, HivePlan.Kind.FOUNDRY)) {
                List<int[]> c = HivePlan.conduit(p, p.site(k), (int) (seed % 5) - 2, (int) (seed % 7) - 3);
                assertFalse(c.isEmpty());
                for (int i = 1; i < c.size(); i++) {
                    int[] a = c.get(i - 1), b = c.get(i);
                    int dist = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
                    assertEquals(1, dist, k + " seed " + seed + " at " + i);
                }
            }
        }
    }

    @Test
    void siphonAndFoundryHaveTheirParts() {
        HivePlan.Plan p = HivePlan.plan(11);
        Shape si = HivePlan.siphon(p);
        assertEquals(Part.AIR, si.at(0, -HivePlan.BORE_DEPTH, 0));
        assertEquals(Part.COMB, si.at(0, -HivePlan.BORE_DEPTH - 1, 0));
        assertNotNull(si.at(0, 15, 0));
        Shape fo = HivePlan.foundry(p, 0);
        int[] bed = HivePlan.printBed();
        assertEquals(Part.COMB, fo.at(bed[0], bed[1] - 1, bed[2]));
        Part above = fo.at(bed[0], bed[1], bed[2]);
        assertTrue(above == null || !above.built);
        assertEquals(Part.ROTOR, fo.at(0, 10, 0));
    }

    @Test
    void worksStartInOrderAndPrintingIsCapped() {
        assertTrue(HivePlan.mayStart(HivePlan.Kind.APEX, false, false, 0));
        assertFalse(HivePlan.mayStart(HivePlan.Kind.SIPHON, false, false, 100));
        assertTrue(HivePlan.mayStart(HivePlan.Kind.SIPHON, true, false, 0));
        assertFalse(HivePlan.mayStart(HivePlan.Kind.FOUNDRY, true, true, HivePlan.FOUNDRY_FOOD - 1));
        assertTrue(HivePlan.mayStart(HivePlan.Kind.FOUNDRY, true, true, HivePlan.FOUNDRY_FOOD));
        assertEquals(6, HivePlan.printCap(0));
        assertEquals(20, HivePlan.printCap(1000));
        // The Apex regrows only when its shape would change.
        assertEquals(HivePlan.apexStage(1), HivePlan.apexStage(3));
        assertTrue(HivePlan.apexStage(4) != HivePlan.apexStage(3));
    }

    @Test
    void layoutSitsTerracesOnTheMiddleOfTheGround() {
        HivePlan.Plan p = HivePlan.plan(5);
        HivePlan.Site s = p.site(HivePlan.Kind.SIPHON);
        assertEquals(7, HiveLayout.terraceY(p, s, (x, z) -> 7));
        assertEquals(0, HiveLayout.terraceY(p, p.site(HivePlan.Kind.APEX), (x, z) -> 7));
        // A slope: the middle of it.
        int y = HiveLayout.terraceY(p, s, (x, z) -> x - s.x());
        assertTrue(Math.abs(y) <= 1, "" + y);
        List<int[]> c = HiveLayout.conduit(p, s, 4);
        assertEquals(0, c.get(0)[1]);
        assertEquals(5, c.get(c.size() - 1)[1]);
    }

    private static int maxY(Shape s) {
        int m = Integer.MIN_VALUE;
        for (Shape.Cell c : s.cells()) if (c.part().built) m = Math.max(m, c.y());
        return m;
    }
}
