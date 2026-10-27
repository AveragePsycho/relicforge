package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.SpirePlan;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonSpawn;
import com.jams.relicforge.core.blight.hegemon.V3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, step 6: where and when Hegemons appear (Ascension, Convergence and its Spire, the Underbelly). */
class BlightHegemonSpawnTest {
    @Test
    void aHoldAscendsWhenLeftAloneForAWeekOrStrongEnough() {
        long week = HegemonSpawn.ASCEND_AFTER;
        assertFalse(HegemonSpawn.ascends(week - 1, 0, -1, 60, false), "not yet a week");
        assertTrue(HegemonSpawn.ascends(week, 0, -1, 60, false), "a week alone");
        assertFalse(HegemonSpawn.ascends(week, 0, 10, 60, false), "someone went down: the week starts again");
        assertTrue(HegemonSpawn.ascends(5, 0, 4, HegemonSpawn.ASCEND_STRAIN, false), "strong enough at once");
        assertFalse(HegemonSpawn.ascends(week * 3, 0, -1, 400, true), "never with someone down there");
        assertEquals(Hegemon.MIN_STRAIN, HegemonSpawn.ascensionStrain(10));
        assertEquals(170, HegemonSpawn.ascensionStrain(150));
    }

    @Test
    void threeFedHivesCloseTogetherConverge() {
        var a = new HegemonSpawn.HiveAt(1, 0, 0, 50, 80);
        var b = new HegemonSpawn.HiveAt(2, 300, 0, 40, 90);
        var c = new HegemonSpawn.HiveAt(3, 0, 300, 35, 70);
        assertEquals(3, HegemonSpawn.converge(List.of(a, b, c)).size());
        // Not fed enough between them.
        var thin = new HegemonSpawn.HiveAt(3, 0, 300, 5, 70);
        assertTrue(HegemonSpawn.converge(List.of(a, b, thin)).isEmpty());
        // One too far away.
        var far = new HegemonSpawn.HiveAt(3, 2000, 2000, 90, 70);
        assertTrue(HegemonSpawn.converge(List.of(a, b, far)).isEmpty());
        // Only two.
        assertTrue(HegemonSpawn.converge(List.of(a, b)).isEmpty());
        // Many: the best fed few, the one looked round among them.
        List<HegemonSpawn.HiveAt> many = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) many.add(new HegemonSpawn.HiveAt(10 + i, i * 20, 0, 10 + i * 5, 60 + i));
        var group = HegemonSpawn.converge(many);
        assertEquals(HegemonSpawn.CONVERGE_MOST, group.size());
        assertTrue(group.stream().mapToInt(HegemonSpawn.HiveAt::food).sum() >= HegemonSpawn.CONVERGE_FOOD);
        double[] mid = HegemonSpawn.centre(List.of(a, b, c));
        assertEquals(100, mid[0], 1e-9);
        assertEquals(100, mid[1], 1e-9);
        assertEquals(120, HegemonSpawn.convergenceStrain(90));
    }

    @Test
    void theRulesKeepThemAwayFromSpawnAndEachOther() {
        assertTrue(HegemonSpawn.allowed(true, false, true, 2000, Double.POSITIVE_INFINITY));
        assertFalse(HegemonSpawn.allowed(false, false, true, 2000, Double.POSITIVE_INFINITY), "game rule off");
        assertFalse(HegemonSpawn.allowed(true, true, true, 2000, Double.POSITIVE_INFINITY), "Peaceful");
        assertFalse(HegemonSpawn.allowed(true, false, false, 2000, Double.POSITIVE_INFINITY), "no Sovereign dethroned yet");
        assertFalse(HegemonSpawn.allowed(true, false, true, 900, Double.POSITIVE_INFINITY), "too near spawn");
        assertFalse(HegemonSpawn.allowed(true, false, true, 2000, 700), "another live one too near");
    }

    @Test
    void filamentsArcHighBetweenHearts() {
        V3 a = new V3(0, 70, 0), b = new V3(400, 64, 0);
        assertEquals(0, HegemonSpawn.arc(a, b, 0).sub(a).length(), 1e-9);
        assertEquals(0, HegemonSpawn.arc(a, b, 1).sub(b).length(), 1e-9);
        V3 mid = HegemonSpawn.arc(a, b, 0.5);
        assertTrue(mid.y() > 70 + 60, "high over its ends: " + mid.y());
        double was = Double.NaN;
        for (int k = 0; k <= 20; k++) {
            V3 p = HegemonSpawn.arc(a, b, k / 20.0);
            if (!Double.isNaN(was)) assertTrue(Math.abs(p.y() - was) < 30, "smooth");
            was = p.y();
        }
    }

    @Test
    void everyTenthUnderbellyFloorIsACrucible() {
        assertFalse(HegemonSpawn.underbellyCrucible(0));
        assertFalse(HegemonSpawn.underbellyCrucible(5));
        assertTrue(HegemonSpawn.underbellyCrucible(10));
        assertTrue(HegemonSpawn.underbellyCrucible(20));
        assertEquals(Aspect.HOLLOW, HegemonSpawn.underbellyAspect(List.of()));
        Aspect x = Aspect.values()[1], y = Aspect.values()[2];
        assertEquals(y, HegemonSpawn.underbellyAspect(List.of(x, y, y, x, y)));
        assertEquals(x, HegemonSpawn.underbellyAspect(List.of(x, y)), "a tie goes to the nearest");
    }

    @Test
    void aSpireTapersUpFromItsPlinthWithAWayIn() {
        for (long seed = 1; seed <= 20; seed++) {
            int strain = 100 + (int) seed * 15;
            SpirePlan.Plan p = SpirePlan.plan(seed, strain);
            assertTrue(p.height() >= 40 && p.height() <= 80, "height " + p.height());
            assertTrue(p.veins().size() >= 3 && p.veins().size() <= 5);
            assertTrue(p.radiusAt(p.height()) < p.radiusAt(SpirePlan.BASE + 1));
            // Its seal's place is open, with the base hall's air over it, and the arch east is open.
            int[] s = p.seal();
            assertEquals(SpirePlan.Block.AIR, p.block(s[0], s[1], s[2]));
            for (int y = 0; y < 3; y++) assertNotEquals(SpirePlan.Block.SHELL, p.block(0, y, 0));
            int[] land = p.landing();
            assertEquals(SpirePlan.Block.AIR, p.block(land[0], land[1], land[2]));
            assertEquals(SpirePlan.Block.AIR, p.block(p.radius() - 1, 1, 0), "the arch");
            assertEquals(SpirePlan.Block.SHELL, p.block(-p.radius() + 1, 1, 0), "the wall opposite it");
            // It has lit pipes up its faces, a crown over its top, and nothing above that.
            int conduits = 0, crown = 0;
            java.util.Set<java.util.List<Integer>> pipes = new java.util.HashSet<>();
            for (int y = SpirePlan.BASE; y <= p.height() + 8; y++) {
                for (int x = -12; x <= 12; x++) {
                    for (int z = -12; z <= 12; z++) {
                        SpirePlan.Block b = p.block(x, y, z);
                        if (b == SpirePlan.Block.PIPE) {
                            conduits++;
                            pipes.add(java.util.List.of(x, y, z));
                        }
                        if (y > p.height() && b != SpirePlan.Block.NONE) crown++;
                    }
                }
            }
            assertTrue(conduits > 20, "pipes " + conduits);
            // rf590: they wind up face to face, two whole pipes (not a flight of cells touching only at their edges).
            assertTrue(runs(pipes) <= 2, "pipes in " + runs(pipes) + " pieces, seed " + seed);
            assertTrue(crown > 0, "a crown");
            assertEquals(SpirePlan.Block.NONE, p.block(0, p.height() + 9, 0));
            // Its veins run unbroken out from its foot.
            for (SpirePlan.Vein v : p.veins()) {
                for (int i = 1; i < v.cells().size(); i++) {
                    int[] a = v.cells().get(i - 1), b = v.cells().get(i);
                    assertEquals(1, Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]), "a vein touches on a side");
                }
                int[] end = v.cells().get(v.cells().size() - 1);
                assertTrue(Math.hypot(end[0], end[1]) > p.radius() + 10);
            }
            SpirePlan.Plan again = SpirePlan.plan(seed, strain);
            assertEquals(p.height(), again.height(), "the same for the same seed");
            assertEquals(p.twist(), again.twist());
            assertEquals(p.veins().size(), again.veins().size());
        }
    }

    /** How many face-joined pieces {@code cells} fall into. */
    private static int runs(java.util.Set<java.util.List<Integer>> cells) {
        java.util.Set<java.util.List<Integer>> left = new java.util.HashSet<>(cells);
        int n = 0;
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!left.isEmpty()) {
            n++;
            java.util.ArrayDeque<java.util.List<Integer>> q = new java.util.ArrayDeque<>();
            java.util.List<Integer> first = left.iterator().next();
            left.remove(first);
            q.add(first);
            while (!q.isEmpty()) {
                java.util.List<Integer> c = q.poll();
                for (int[] st : steps) {
                    java.util.List<Integer> nb = java.util.List.of(c.get(0) + st[0], c.get(1) + st[1], c.get(2) + st[2]);
                    if (left.remove(nb)) q.add(nb);
                }
            }
        }
        return n;
    }
}
