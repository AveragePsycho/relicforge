package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.OffPlanLevel;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side step 4b: strange bosses only hold their own strata and deeper, and only once they're built. */
class StrangeBossesTest {
    @Test
    void onlyDeepAndBuilt() {
        int strange = 0;
        for (long seed = 1; seed <= 300; seed++) {
            assertNull(StrangeBosses.pick(seed, OffPlanLevel.MISFILED - 1), "Annexed floors keep their Acting Heads");
            StrangeBosses.Kind k = StrangeBosses.pick(seed, 25);
            if (k == null) continue;
            strange++;
            assertTrue(k.built);
            assertTrue(25 >= k.from);
        }
        assertTrue(strange > 80 && strange < 160, "about " + StrangeBosses.CHANCE + ": " + strange);
    }

    @Test
    void everyKindHasAName() {
        for (StrangeBosses.Kind k : StrangeBosses.Kind.values()) {
            assertEquals(k, StrangeBosses.Kind.of(k.id()));
            TestLang.assertHas("boss.relicforge.strange." + k.id());
        }
    }

    @Test
    void theCommitteeVotes() {
        assertEquals(3, StrangeBosses.seats(1));
        assertEquals(4, StrangeBosses.seats(4));
        assertEquals(5, StrangeBosses.seats(9));
        java.util.List<String> m = StrangeBosses.members(7, "lobby", 5);
        assertEquals(4, m.size());
        assertFalse(m.contains("lobby"));
        assertEquals(4, new java.util.HashSet<>(m).size(), "each a different level");
        assertEquals("b", StrangeBosses.carried(java.util.Map.of(0, "a", 1, "b", 2, "b"), java.util.Map.of(0, 9.0, 1, 1.0, 2, 1.0)));
        assertEquals("a", StrangeBosses.carried(java.util.Map.of(0, "a", 1, "b"), java.util.Map.of(0, 9.0, 1, 1.0)), "a tie: the healthier side");
        assertNull(StrangeBosses.carried(java.util.Map.of(), java.util.Map.of()));
        assertEquals(StrangeBosses.card("x"), StrangeBosses.card("x"));
    }

    @Test
    void theVacancyOnlyBelowTheUnfinished() {
        for (long seed = 1; seed <= 300; seed++) {
            assertNotEquals(StrangeBosses.Kind.VACANCY, StrangeBosses.pick(seed, OffPlanLevel.UNFINISHED_FROM - 1));
        }
        boolean seen = false;
        for (long seed = 1; seed <= 300 && !seen; seed++) seen = StrangeBosses.pick(seed, OffPlanLevel.UNFINISHED_FROM) == StrangeBosses.Kind.VACANCY;
        assertTrue(seen);
    }

    @Test
    void theVacancysFixturesSitApartOnItsWalls() {
        int[] a = {0, 0, 0, 23, 6, 15};
        assertEquals(3, StrangeBosses.fixtures(1));
        assertEquals(6, StrangeBosses.fixtures(9));
        assertTrue(StrangeBosses.relight(1, 0) > StrangeBosses.relight(3, 0), "longer alone");
        assertTrue(StrangeBosses.relight(3, 2) < StrangeBosses.relight(3, 0), "quicker deeper in");
        assertTrue(StrangeBosses.throwGap(4, 4, 0) < StrangeBosses.throwGap(1, 4, 0), "more lights, more thrown");
        assertTrue(StrangeBosses.slamReach(2) > StrangeBosses.slamReach(0), "the walls close in");
        for (int n = 3; n <= 6; n++) {
            var at = StrangeBosses.fixturePlaces(a, n, 7L * n);
            assertEquals(n, at.size());
            for (double[] p : at) {
                assertTrue(p[0] >= 0.5 && p[0] <= 23.5 && p[1] >= 0.5 && p[1] <= 15.5, "inside");
                boolean onWall = Math.abs(p[0] - 0.55) < 1e-6 || Math.abs(p[0] - 23.45) < 1e-6 || Math.abs(p[1] - 0.55) < 1e-6 || Math.abs(p[1] - 15.45) < 1e-6;
                assertTrue(onWall, "on a wall");
            }
            double round = 2 * (22.9 + 14.9);
            for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
                double d = Math.hypot(at.get(i)[0] - at.get(j)[0], at.get(i)[1] - at.get(j)[1]);
                assertTrue(d > 3, "apart: " + d);
            }
            assertTrue(round / n > 10);
        }
    }

    @Test
    void theFloorPlanDrawsClosedSquaresInsideItsArena() {
        int[] a = {0, 0, 0, 23, 6, 15};
        for (int stage = 0; stage <= 2; stage++) {
            for (long seed = 1; seed <= 30; seed++) {
                int side = StrangeBosses.roomSide(seed, stage);
                assertTrue(side >= 4 && side <= 8, "side " + side);
                int[] r = StrangeBosses.room(a, (int) (seed % 24), (int) (seed % 16), side);
                assertTrue(r[0] >= 0 && r[1] >= 0 && r[2] <= 23 && r[3] <= 15, "inside the arena");
                assertEquals(side - 1, r[2] - r[0]);
                var walls = StrangeBosses.walls(r);
                assertEquals(4 * (side - 1), walls.size(), "every wall cell once");
                java.util.Set<Long> seen = new java.util.HashSet<>();
                for (int[] w : walls) {
                    assertTrue(seen.add(((long) w[0] << 32) | (w[1] & 0xffffffffL)));
                    assertFalse(StrangeBosses.within(r, w[0] + 0.5, w[1] + 0.5), "a wall isn't inside");
                }
                assertTrue(StrangeBosses.within(r, r[0] + 1.5, r[1] + 1.5));
            }
        }
        assertTrue(StrangeBosses.drawGap(2) < StrangeBosses.drawGap(0));
    }

    @Test
    void theNightShiftsGlassSplitsItsRoomInTwoMirroredHalves() {
        int[] a = {10, 0, 0, 33, 6, 15};
        int[] g = StrangeBosses.glass(a);
        assertEquals(0, g[0], "across the longer side");
        assertEquals(21, g[1]);
        assertEquals(0, StrangeBosses.half(g, 12.5, 4));
        assertEquals(1, StrangeBosses.half(g, 30.5, 4));
        assertEquals(-1, StrangeBosses.half(g, 21.5, 4), "in the pane");
        double[] m = StrangeBosses.mirror(g, 12.5, 4);
        assertEquals(1, StrangeBosses.half(g, m[0], m[1]));
        assertEquals(4, m[1]);
        double[] back = StrangeBosses.mirror(g, m[0], m[1]);
        assertEquals(12.5, back[0], 1e-9);
        int[] tall = {0, 0, 0, 7, 6, 30};
        assertEquals(1, StrangeBosses.glass(tall)[0]);
        assertTrue(StrangeBosses.hazardGap(2) < StrangeBosses.hazardGap(0));
    }

    @Test
    void theLiftNeverStopsOnTheSameFloorTwiceRunning() {
        java.util.Set<StrangeBosses.Stop> seen = java.util.EnumSet.noneOf(StrangeBosses.Stop.class);
        for (long seed = 1; seed <= 5; seed++) {
            for (int n = 1; n < 40; n++) {
                assertNotEquals(StrangeBosses.stop(seed, n - 1), StrangeBosses.stop(seed, n));
                seen.add(StrangeBosses.stop(seed, n));
            }
        }
        assertEquals(StrangeBosses.Stop.values().length, seen.size(), "every floor turns up");
        assertTrue(StrangeBosses.DOORS_SHUT < StrangeBosses.PASS_FROM && StrangeBosses.PASS_FROM + StrangeBosses.PASS_TICKS <= StrangeBosses.STOP_TICKS,
                "the counterweight passes between the doors shutting and the next stop");
    }

    @Test
    void theLostAndFoundGrowsWithWhatIsLost() {
        assertTrue(StrangeBosses.clutterRadius(16) > StrangeBosses.clutterRadius(0));
        assertEquals(StrangeBosses.clutterRadius(16), StrangeBosses.clutterRadius(90), 1e-9, "capped at its clutter");
        assertTrue(StrangeBosses.clutterGap(16, 0) < StrangeBosses.clutterGap(0, 0));
        assertTrue(StrangeBosses.clutterGap(16, 2) >= 12);
        assertFalse(StrangeBosses.JUNK.isEmpty());
    }
}
