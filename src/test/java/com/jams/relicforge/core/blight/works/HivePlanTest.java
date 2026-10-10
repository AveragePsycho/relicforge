package com.jams.relicforge.core.blight.works;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
    void conduitsPlugIntoTheApexAndTheirWork() {
        // rf215: each end runs on until it touches a built block of the Apex or its Work, unbroken all the way.
        for (long seed = 0; seed < 40; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            Shape apex = HivePlan.apex(p, 0);
            for (HivePlan.Kind k : HivePlan.Kind.values()) {
                if (k == HivePlan.Kind.APEX) continue;
                HivePlan.Site s = p.site(k);
                int y = (int) (seed % 7) - 3;
                List<int[]> c = HiveLayout.conduit(p, s, y);
                for (int i = 1; i < c.size(); i++) {
                    int[] a = c.get(i - 1), b = c.get(i);
                    assertEquals(1, Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]), k + " seed " + seed + " at " + i);
                }
                assertTrue(touches(apex, c.get(0), 0, 0, 0), "loose at the Apex, " + k + " seed " + seed);
                assertTrue(touches(HiveLayout.shape(p, k, 0), c.get(c.size() - 1), s.x(), y, s.z()), "loose at the " + k + ", seed " + seed);
            }
        }
    }

    private static boolean touches(Shape w, int[] c, int ox, int oy, int oz) {
        int[][] ds = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : ds) {
            Part at = w.at(c[0] + d[0] - ox, c[1] - oy, c[2] + d[2] - oz);
            if (at != null && at.built) return true;
        }
        return false;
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
    void everyWorkStandsClearOfTheOthers() {
        // rf216: six Works, none on another's ground, for every symmetry.
        for (long seed = 0; seed < 60; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            assertEquals(HivePlan.Kind.values().length, p.sites().size());
            for (HivePlan.Site a : p.sites())
                for (HivePlan.Site b : p.sites()) {
                    if (a == b) continue;
                    double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
                    assertTrue(d >= Shape.reach(p.order(), a.radius()) + Shape.reach(p.order(), b.radius()) + 3,
                            a.kind() + " on " + b.kind() + ", seed " + seed);
                }
        }
    }

    @Test
    void theRefineryIndexAndMastHaveTheirParts() {
        for (long seed = 0; seed < 12; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            Shape re = HivePlan.refinery(p);
            assertEquals(Part.ROTOR, re.at(0, 4, 0), "agitator, seed " + seed);
            assertTrue(re.cells().stream().anyMatch(c -> c.part() == Part.MEMBRANE));
            assertEquals(Part.LENS, re.at(0, HivePlan.TANK_TOP + 2, 0));
            Shape ix = HivePlan.index(p, 0);
            long shelves = ix.cells().stream().filter(c -> HivePlan.shelf(ix, c.x(), c.y(), c.z())).count();
            assertTrue(shelves >= 20, "shelves " + shelves + ", seed " + seed);
            assertEquals(Part.LENS, ix.at(0, 4, 0));
            Shape ma = HivePlan.mast(p);
            int top = HivePlan.mastHeight(p);
            assertEquals(Part.PIPE, ma.at(0, top / 2, 0));
            assertEquals(Part.LENS, ma.at(0, top + 5, 0));
            assertTrue(ma.cells().stream().filter(c -> c.part() == Part.TURRET).count() >= 2, "turrets, seed " + seed);
        }
    }

    @Test
    void theIndexHasAWayIn() {
        // A walk from outside its walls reaches the court at its floor (y 1 and 2 clear), through its gate.
        for (long seed = 0; seed < 20; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            Shape ix = HivePlan.index(p, 0.3);
            int lim = HivePlan.siteRadius(HivePlan.Kind.INDEX, p.order(), p.proportion()) + 2;
            java.util.Set<Long> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            todo.add(new int[]{lim * 2, 0});
            boolean court = false;
            while (!todo.isEmpty() && !court) {
                int[] c = todo.poll();
                if (Math.abs(c[0]) > lim * 2 || Math.abs(c[1]) > lim * 2 || !seen.add(Shape.key(c[0], 0, c[1]))) continue;
                Part a = ix.at(c[0], 1, c[1]), b = ix.at(c[0], 2, c[1]);
                if ((a != null && a.built) || (b != null && b.built)) continue;
                if (Shape.poly(c[0], c[1], p.order(), p.turn()) < 2) court = true;
                todo.add(new int[]{c[0] + 1, c[1]});
                todo.add(new int[]{c[0] - 1, c[1]});
                todo.add(new int[]{c[0], c[1] + 1});
                todo.add(new int[]{c[0], c[1] - 1});
            }
            assertTrue(court, "no way in, seed " + seed);
        }
    }

    @Test
    void pulsesRunAlongTheirPath() {
        int[] xs = {0, 1, 1}, ys = {0, 0, 1}, zs = {0, 0, 0};
        assertArrayEquals(new double[]{0.5, 0.5, 0.5}, Flow.at(xs, ys, zs, 0), 1e-9);
        assertArrayEquals(new double[]{1.0, 0.5, 0.5}, Flow.at(xs, ys, zs, 0.5), 1e-9);
        assertArrayEquals(new double[]{1.5, 1.5, 0.5}, Flow.at(xs, ys, zs, 9), 1e-9);
        assertArrayEquals(new double[]{0, 1, 0}, Flow.heading(xs, ys, zs, 1.2), 1e-9);
        assertFalse(Flow.body(new double[]{0, 1, 0}, 0).isEmpty());
        assertTrue(HivePlan.inward(HivePlan.Kind.SIPHON) && !HivePlan.inward(HivePlan.Kind.MAST));
    }

    @Test
    void worksStartInOrderAndPrintingIsCapped() {
        java.util.function.Predicate<HivePlan.Kind> none = k -> false, apex = k -> k == HivePlan.Kind.APEX, all = k -> true;
        assertTrue(HivePlan.mayStart(HivePlan.Kind.APEX, none, 0));
        assertFalse(HivePlan.mayStart(HivePlan.Kind.SIPHON, none, 100));
        assertTrue(HivePlan.mayStart(HivePlan.Kind.SIPHON, apex, 0));
        assertFalse(HivePlan.mayStart(HivePlan.Kind.FOUNDRY, all, HivePlan.FOUNDRY_FOOD - 1));
        assertTrue(HivePlan.mayStart(HivePlan.Kind.FOUNDRY, all, HivePlan.FOUNDRY_FOOD));
        // rf216: each later Work waits on the one before it and its food.
        assertFalse(HivePlan.mayStart(HivePlan.Kind.REFINERY, k -> k != HivePlan.Kind.FOUNDRY, 100));
        assertFalse(HivePlan.mayStart(HivePlan.Kind.INDEX, all, HivePlan.INDEX_FOOD - 1));
        assertTrue(HivePlan.mayStart(HivePlan.Kind.MAST, all, HivePlan.MAST_FOOD));
        assertEquals(1, HivePlan.buildPace(false, false));
        assertTrue(HivePlan.buildPace(true, true) > 1 && HivePlan.buildPace(true, false) < 1);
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

    @Test
    void theWardRingsThePlinthWithPylonsAndAWall() {
        for (long seed = 0; seed < 30; seed++) {
            HivePlan.Plan p = HivePlan.plan(seed);
            Shape s = HivePlan.apex(p, 10);
            int n = p.order(), r0 = HivePlan.plinth(n, p.proportion()), apron = HivePlan.apexApron(n, p.proportion());
            List<int[]> pylons = HivePlan.wardPylons(p);
            assertEquals(n, pylons.size());
            java.util.Set<Long> wall = new java.util.HashSet<>();
            for (int[] c : pylons) {
                double d = Shape.poly(c[0], c[1], n, p.turn());
                assertTrue(d > r0 && d <= apron, "pylon off the apron, seed " + seed);
                assertEquals(Part.WARD, s.at(c[0], HivePlan.WARD_CORE, c[1]));
                assertEquals(Part.TURRET, s.at(c[0], HivePlan.WARD_TURRET, c[1]));
                assertEquals(Part.PILLAR, s.at(c[0], 0, c[1]));
            }
            for (int i = 0; i < n; i++) {
                int[] prev = pylons.get(i);
                List<int[]> cells = HivePlan.wardWall(p, i);
                assertFalse(cells.isEmpty());
                for (int[] c : cells) {
                    // Every cell touches the last along a face, so the wall has no gaps to slip through.
                    assertEquals(1, Math.abs(c[0] - prev[0]) + Math.abs(c[1] - prev[1]), "gap in the wall, seed " + seed);
                    double d = Shape.poly(c[0], c[1], n, p.turn());
                    assertTrue(d > r0 && d <= apron, "wall off the apron, seed " + seed);
                    // Open ground for the shield to stand in.
                    for (int y = 0; y <= HivePlan.SHIELD_TOP; y++) assertEquals(Part.CUT, s.at(c[0], y, c[1]), "seed " + seed);
                    wall.add(Shape.key(c[0], 0, c[1]));
                    prev = c;
                }
                int[] next = pylons.get((i + 1) % n);
                assertEquals(1, Math.abs(next[0] - prev[0]) + Math.abs(next[1] - prev[1]), "wall misses its pylon, seed " + seed);
            }
            // Outside it, thorn cells in a checker in the apron's floor.
            int thorns = 0;
            for (Shape.Cell c : s.cells()) {
                if (c.part() != Part.THORN) continue;
                thorns++;
                assertEquals(-1, c.y());
                assertTrue(HivePlan.thornCell(c.x(), c.z()));
                assertTrue(Shape.poly(c.x(), c.z(), n, p.turn()) > HivePlan.wardRadius(n, p.proportion()));
                assertFalse(wall.contains(Shape.key(c.x(), 0, c.z())));
            }
            assertTrue(thorns >= n * 3, "seed " + seed + ": " + thorns);
        }
    }

    @Test
    void galleriesMountMortarsAndPortsAndTheCrownTurrets() {
        HivePlan.Plan p = HivePlan.plan(3);
        Shape young = HivePlan.apex(p, 10);
        assertEquals(0, count(young, Part.MORTAR) + count(young, Part.PORT));
        assertEquals(p.order(), count(young, Part.TURRET)); // the pylons' only
        Shape strong = HivePlan.apex(p, 60);
        int tiers = HivePlan.galleries(60), n = p.order();
        assertEquals(tiers * ((n + 1) / 2), count(strong, Part.MORTAR));
        assertEquals(tiers * (n / 2), count(strong, Part.PORT));
        assertEquals(2 * n, count(strong, Part.TURRET)); // the pylons' and the Crown's
        assertEquals(Part.LENS, strong.at(0, HivePlan.crownLens(60), 0));
        // Siphon and Foundry terraces carry a thorn band.
        assertTrue(count(HivePlan.siphon(p), Part.THORN) > 10);
    }

    @Test
    void tethersStandOnLevelRunsOfConduit() {
        List<int[]> pipe = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) pipe.add(new int[]{i, i < 12 ? 0 : i == 12 ? 1 : 2, 0});
        int k = 0;
        for (int i = 0; i < pipe.size(); i++) {
            if (!HivePlan.tether(pipe, i)) continue;
            k++;
            assertEquals(pipe.get(i)[1], pipe.get(i - 1)[1]);
            assertEquals(pipe.get(i)[1], pipe.get(i + 1)[1]);
        }
        assertEquals(2, k); // the ninth cells, 4 and 22; 13 sits on the climb
        assertFalse(HivePlan.tether(pipe, 13));
    }

    @Test
    void defencesKeepTheirTellsAndLeadAlongTheGround() {
        // Strain adds damage, never a shorter tell.
        assertTrue(Defence.turretDamage(500) > Defence.turretDamage(0));
        assertTrue(Defence.TURRET_CHARGE >= 20 && Defence.TURRET_HOLD < Defence.TURRET_CHARGE);
        assertTrue(Defence.tetherHold(1000) <= 100);
        double[] at = Defence.lead(new double[]{0, 64, 0}, new double[]{0.2, -0.5, 0}, 10);
        assertEquals(2, at[0], 1e-9);
        assertEquals(64, at[1], 1e-9);
        // A shard lobs: over both ends at the middle, on them at the ends.
        double[] a = {0, 80, 0}, b = {20, 64, 0};
        assertEquals(80, Defence.arc(a, b, 0)[1], 1e-9);
        assertEquals(64, Defence.arc(a, b, 1)[1], 1e-9);
        assertTrue(Defence.arc(a, b, 0.5)[1] > 80);
        // The Pulse on the eighth beat; the three before it count up.
        assertEquals(0, Defence.pulseCount(16));
        assertTrue(Defence.counting(15) && Defence.counting(13) && !Defence.counting(12) && !Defence.counting(16));
        assertFalse(Defence.sentry(0, 1, 0).isEmpty());
        assertFalse(Defence.turretHead(0.3, 0.5).isEmpty());
    }

    private static int count(Shape s, Part part) {
        int k = 0;
        for (Shape.Cell c : s.cells()) if (c.part() == part) k++;
        return k;
    }

    private static int maxY(Shape s) {
        int m = Integer.MIN_VALUE;
        for (Shape.Cell c : s.cells()) if (c.part().built) m = Math.max(m, c.y());
        return m;
    }
}
