package com.jams.relicforge.core;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.form.MeshSink;
import com.jams.relicforge.core.nav.Clew;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.nav.Sense;
import com.jams.relicforge.core.nav.SurveyRules;
import com.jams.relicforge.core.nav.Trail;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NavTest {
    /** Flat ground at y = 64 (blocks y <= 63 solid). */
    private static final Trail.Ground FLAT = (x, y, z) -> y <= 63;

    @Test
    void theTrailWalksStraightOverOpenGround() {
        Trail.Route r = Trail.find(FLAT, new int[]{0, 64, 0}, new int[]{20, 64, 0});
        assertTrue(r.arrives());
        assertTrue(r.points().size() >= 20 && r.points().size() <= 23, "size " + r.points().size());
        for (int[] p : r.points()) assertEquals(64, p[1]);
    }

    @Test
    void theTrailGoesRoundAWallAndNeverThroughIt() {
        // A wall at x = 10 from z = -15 to 15, three high.
        Trail.Ground walled = (x, y, z) -> y <= 63 || (x == 10 && z >= -15 && z <= 15 && y <= 66);
        Trail.Route r = Trail.find(walled, new int[]{0, 64, 0}, new int[]{20, 64, 0});
        assertTrue(r.arrives());
        for (int[] p : r.points()) assertFalse(walled.solid(p[0], p[1], p[2]), "inside the wall");
        assertTrue(r.points().stream().anyMatch(p -> Math.abs(p[2]) > 15), "went round the end");
    }

    @Test
    void theTrailClimbsStairsButNotCliffs() {
        // Steps up one block every two blocks east.
        Trail.Ground stairs = (x, y, z) -> y <= 63 + Math.max(0, Math.min(10, x / 2));
        Trail.Route r = Trail.find(stairs, new int[]{0, 64, 0}, new int[]{20, 74, 0});
        assertTrue(r.arrives(), "climbed the steps");
        // A sheer cliff of 5 blocks it can only drop down, not climb.
        Trail.Ground cliff = (x, y, z) -> y <= (x >= 10 ? 68 : 63);
        Trail.Route up = Trail.find(cliff, new int[]{0, 64, 0}, new int[]{15, 69, 0});
        assertFalse(up.arrives());
        Trail.Route down = Trail.find(cliff, new int[]{15, 69, 0}, new int[]{0, 64, 0});
        assertFalse(down.arrives(), "a 5 block drop is too far");
    }

    @Test
    void aFarWaymarkGetsTheRouteToTheClosestReachedSpot() {
        Trail.Route r = Trail.find(FLAT, new int[]{0, 64, 0}, new int[]{1000, 64, 300});
        assertFalse(r.arrives());
        int[] end = r.points().get(r.points().size() - 1);
        assertTrue(end[0] >= Trail.REACH - 2, "led out toward it: " + end[0]);
        assertTrue(end[2] > 0, "and the right way round");
        for (int[] p : r.points()) assertTrue(Math.abs(p[0]) <= Trail.REACH && Math.abs(p[2]) <= Trail.REACH);
    }

    @Test
    void aFlyerStartsFromTheGroundUnderThem() {
        Trail.Route r = Trail.find(FLAT, new int[]{0, 69, 0}, new int[]{8, 64, 0});
        assertTrue(r.arrives());
        assertEquals(64, r.points().get(0)[1]);
    }

    @Test
    void theMapRisesFromTheMiddleStandsAndSlumpsAway() {
        int n = SandTable.CELLS * SandTable.CELLS;
        int[] heights = new int[n], colours = new int[n];
        for (int k = 0; k < n; k++) {
            heights[k] = 60 + (k % SandTable.CELLS) / 2;
            colours[k] = 0x7FB238;
        }
        SandTable t = new SandTable(new double[]{0, 64, 0}, 0, 0, SandTable.span(32), heights, colours,
                List.of(new SandTable.Pin(SandTable.PinKind.SELF, 1, 0, 0), new SandTable.Pin(SandTable.PinKind.HOSTILE, 2, 20, -10)),
                new double[]{500, 64, 0}, SurveyRules.TABLE_TICKS, 3L);
        double[] lowest = {Double.MAX_VALUE}, highest = {-Double.MAX_VALUE};
        int[] quads = new int[1];
        MeshSink sink = new MeshSink() {
            public void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
                quads[0]++;
                for (double[] p : new double[][]{a, b, c, d}) {
                    lowest[0] = Math.min(lowest[0], p[1]);
                    highest[0] = Math.max(highest[0], p[1]);
                    assertTrue(Math.abs(p[0]) < 2 && Math.abs(p[2]) < 2, "stays on its square");
                }
            }

            public void puff(double[] c, double r, int rgb, float alpha) {}
        };
        int peak = 0;
        for (int k = 0; k < SurveyRules.TABLE_TICKS + 200 && !t.gone(); k++) {
            t.tick();
            quads[0] = 0;
            t.draw(sink, 1.0);
            peak = Math.max(peak, quads[0]);
        }
        assertTrue(t.gone(), "it goes");
        assertTrue(peak > n, "stood up as columns: " + peak);
        assertTrue(lowest[0] >= 64 - 0.01, "never under the ground: " + lowest[0]);
        assertTrue(highest[0] < 64 + 1.0, "no taller than a low table: " + highest[0]);
    }

    @Test
    void theClewUnrollsToTheEndThenIsReeledIn() {
        Trail.Route r = Trail.find(FLAT, new int[]{0, 64, 0}, new int[]{30, 64, 10});
        Clew c = new Clew(r.points(), r.arrives(), SurveyRules.CLEW_TICKS, 0xB02828);
        assertTrue(c.length() > 28);
        boolean drew = false;
        while (!c.gone()) {
            c.tick();
            int[] q = new int[1];
            c.draw(new MeshSink() {
                public void quad(double[] a, double[] b, double[] cc, double[] d, int rgb, float alpha) {
                    q[0]++;
                    for (double[] p : new double[][]{a, b, cc, d}) assertTrue(p[1] > 63.9 && p[1] < 64.6, "lies on the ground: " + p[1]);
                }

                public void puff(double[] cc, double rr, int rgb, float alpha) {}
            }, 1.0);
            drew |= q[0] > 0;
        }
        assertTrue(drew);
    }

    @Test
    void sneakCastDrivesTheWaymarkAboveTheSecondary() {
        CastBindings.Bindings b = CastBindings.assign(List.of(
                CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST),
                CastBindings.Action.of(SurveyRules.WAYMARK_ACTION, SurveyRules.WAYMARK_PRIORITY, CastBindings.Input.SNEAK_CAST)));
        assertEquals(SurveyRules.WAYMARK_ACTION, b.idFor(CastBindings.Input.SNEAK_CAST));
        assertNull(b.idFor(CastBindings.Input.CAST), "a plain cast still surveys");
        assertTrue(SurveyRules.radius(Rarity.MYTHIC) > SurveyRules.radius(Rarity.COMMON));
    }

    @Test
    void sensesPickWhereTheThreadLeadsAndHowFarItReaches() {
        List<Sense> s = Sense.of(List.of("farsight", "grave", "quarry"));
        assertEquals(List.of(Sense.FARSIGHT, Sense.GRAVE, Sense.QUARRY), s);
        assertEquals(Sense.GRAVE, Sense.destination(s), "first destination in the relic's order");
        assertNull(Sense.destination(List.of(Sense.FARSIGHT)), "far sight alone still goes to your stake");
        assertEquals(2, Sense.rangeScale(s));
        assertEquals(1, Sense.rangeScale(List.of(Sense.QUARRY)));
        assertTrue(Sense.oreRank("deepslate_diamond_ore") < Sense.oreRank("iron_ore"));
        assertEquals(-1, Sense.oreRank("diamond_block"));
        assertEquals(-1, Sense.oreRank("stone"));
        // A far waymark reaches twice as far out with far sight.
        Trail.Route far = Trail.find(FLAT, new int[]{0, 64, 0}, new int[]{1000, 64, 0}, Trail.REACH * 2);
        assertTrue(far.points().get(far.points().size() - 1)[0] > Trail.REACH + 10);
    }

    @Test
    void anOrePinKeepsItsOwnColour() {
        assertEquals(0x5CDBD5, new SandTable.Pin(SandTable.PinKind.ORE, -1, 0, 0, 0x5CDBD5).colour());
        assertEquals(SandTable.PinKind.CACHE.colour, new SandTable.Pin(SandTable.PinKind.CACHE, -1, 0, 0).colour());
    }

    @Test
    void worldShaperAimsAtTheColumnYouLookAtAndMoundsTaper() {
        int n = SandTable.CELLS * SandTable.CELLS;
        int[] heights = new int[n], colours = new int[n];
        java.util.Arrays.fill(heights, 64);
        heights[5 * SandTable.CELLS + 20] = 74; // a hill at column (20, 5)
        SandTable t = new SandTable(new double[]{0, 64, 0}, 100, 200, SandTable.span(SurveyRules.SHAPER_RADIUS), heights, colours,
                List.of(), null, SurveyRules.SHAPER_TICKS, 1L);
        // Straight down onto the middle of the model.
        int[] hit = t.aim(new double[]{0.01, 66, 0.01}, new double[]{0, -1, 0}, SurveyRules.SHAPE_AIM);
        assertNotNull(hit);
        assertArrayEquals(new int[]{12, 12}, hit);
        // Looking out past the model misses it.
        assertNull(t.aim(new double[]{0, 66, 0}, new double[]{0, 1, 0}, SurveyRules.SHAPE_AIM));
        // Column (i, j) shows land at the right patch: (20, 5) is east and north of the middle.
        double[] land = t.landAt(20, 5);
        assertTrue(land[0] > 100 && land[1] < 200);
        // A mound: highest in the middle, tapering to nothing at its reach.
        double reach = t.span() * SurveyRules.SHAPE_SPREAD;
        assertEquals(SurveyRules.SHAPE_STEP, SurveyRules.shapeAmount(0, 0, reach));
        assertEquals(0, SurveyRules.shapeAmount(reach, 0, reach));
        assertTrue(SurveyRules.shapeAmount(reach * 0.5, 0, reach) <= SurveyRules.SHAPE_STEP);
        // Reshaping heaves a column without moving the others.
        int[] after = heights.clone();
        after[12 * SandTable.CELLS + 12] = 66;
        t.reshape(after, colours);
        for (int k = 0; k < 40; k++) t.tick();
        assertNotNull(t.aim(new double[]{0.01, 66, 0.01}, new double[]{0, -1, 0}, SurveyRules.SHAPE_AIM));
    }
}
