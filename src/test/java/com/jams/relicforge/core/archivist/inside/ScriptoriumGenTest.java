package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Fold;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Gate;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Leaf;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Pages;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;

import java.util.function.LongPredicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Ring three's generator against its seeded layout (G1A-G3A), for a few world seeds: every column's blocks are the
 * layout's ground (pages, the drop, quill shafts, each obstacle in each of its states), the organs stand in the layout's
 * sockets as the features say, and the ground's clocks turn as they should.
 */
class ScriptoriumGenTest {
    static final long[] SEEDS = {0, 42, 20261020L, -7_123_456_789L};
    static final int F = RingPlan.FLOOR;

    private long seedWas;

    @BeforeEach
    void keep() {
        seedWas = RingLayouts.seed();
    }

    @AfterEach
    void restore() {
        RingLayouts.seed(seedWas);
    }

    /** Ring three at tick {@code t}, its seal gates open or shut. */
    static InsidePlan.View at(long t, boolean gatesOpen) {
        ScriptoriumPlan.View three = new ScriptoriumPlan.View() {
            public long time() { return t; }
            public boolean gateOpen(int d, int i) { return gatesOpen; }
        };
        return new InsidePlan.View() {
            public boolean clean(int d) { return false; }
            public boolean doorOpen(int d) { return false; }
            public int battery(int d, int i) { return 0; }
            public boolean spawnerClean(int d, int i) { return false; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return false; }
            public ScriptoriumPlan.View three() { return three; }
        };
    }

    /** The first tick from 0 that {@code want} holds. */
    static long first(LongPredicate want) {
        for (long t = 0; t < 20 * 60 * 10; t++) if (want.test(t)) return t;
        throw new AssertionError("never");
    }

    static Fill[] column(int d, int l, int zl, InsidePlan.View v) {
        Fill[] out = new Fill[ScriptoriumPlan.WAX_H + 40];
        int x = ScriptoriumPlan.start(d) + l, z = Bands.THREE_Z + zl;
        InsidePlan.fill(x, z, 1, 1, F - 2, F - 2 + out.length, v, (bx, by, bz, f, t) -> out[by - (F - 2)] = f);
        return out;
    }

    /** The fill at height {@code y} in a column. */
    static Fill y(Fill[] c, int y) {
        return c[y - (F - 2)];
    }

    @Test
    void everyColumnIsTheLayoutsGround() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                final int dd = d;
                Pages P = ScriptoriumPlan.pages(d);
                DistrictLayout L = P.layout;
                assertTrue(L == RingLayouts.current(3, d), "the plan reads this world's layout");
                long low = first(t -> !ScriptoriumPlan.inkDeep(dd, t) && ScriptoriumPlan.fold(dd, t) == Fold.FLAT
                        && !ScriptoriumPlan.blotBack(dd, 0, t) && !ScriptoriumPlan.blotBack(dd, 1, t));
                long deep = first(t -> ScriptoriumPlan.inkDeep(dd, t));
                InsidePlan.View rest = at(low, false), tide = at(deep, false), open = at(low, true);
                for (int l = 3; l < L.len; l++) {
                    for (int zl = -L.half; zl < L.half; zl++) {
                        String where = "seed " + seed + " district " + d + " (" + l + ", " + zl + ") " + L.ground(0, l, zl);
                        Fill[] c = column(d, l, zl, rest);
                        switch (L.ground(0, l, zl)) {
                            case GAP, VOID -> {
                                assertNull(y(c, F), where);
                                assertNull(y(c, F - 1), where);
                            }
                            case SHAFT -> assertEquals(Fill.QUILL, y(c, F), where);
                            case BLOT -> assertNull(y(c, F), where + ": an erased word has nothing to stand on");
                            case INK -> {
                                assertEquals(Fill.INK, y(c, F - 1), where);
                                assertNull(y(c, F), where + ": the gutter is sunk while the ink is low");
                                Fill[] t = column(d, l, zl, tide);
                                assertEquals(Fill.INK_FLOOD, y(t, F), where);
                                assertEquals(Fill.INK_FLOOD, y(t, F + 1), where);
                            }
                            case WAX -> {
                                for (int k = 1; k <= ScriptoriumPlan.WAX_H; k++) assertEquals(Fill.WAX, y(c, F + k), where);
                            }
                            case SEAL_GATE -> {
                                Gate g = P.gate(l, zl);
                                assertNotNull(g, where);
                                boolean jamb = zl == g.z0() || zl == g.z1() - 1;
                                assertEquals(jamb ? Fill.PLATE_RIB : Fill.WAX, y(c, F + 1), where);
                                assertEquals(jamb ? Fill.PLATE_RIB : null, y(column(d, l, zl, open), F + 1), where + ": poured open");
                                assertNotNull(y(c, F + ScriptoriumPlan.WAX_H), where + ": no way over it");
                            }
                            case STEM -> assertEquals(Fill.QUILL, y(c, F + 1), where);
                            case THICKET -> assertEquals(Fill.QUILL, y(c, F), where);
                            case CREASE -> assertEquals(Fill.SHELF, y(c, F), where);
                            case FOLD -> {
                                assertEquals(Fill.VELLUM, y(c, F), where);
                                if (InsidePlan.across(zl) < ScriptoriumPlan.PAGE_HALF - ScriptoriumPlan.CURL - 1) assertNull(y(c, F + 1), where);
                            }
                            default -> {
                                assertNotNull(y(c, F), where + ": a page to stand on");
                                assertTrue(ScriptoriumPlan.footing(d, l, zl), where);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void organsStandInTheLayoutsSockets() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            InsidePlan.View v = at(0, false);
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                DistrictLayout L = RingLayouts.current(3, d);
                for (Spot s : L.spots) {
                    String where = "seed " + seed + " district " + d + " " + s;
                    Kind kind = s.thing().kind;
                    Feature f = ScriptoriumPlan.feature(kind, d, s.index());
                    assertNotNull(f, where);
                    if (s.thing() == Thing.DOOR) continue;
                    assertEquals(ScriptoriumPlan.wrap(ScriptoriumPlan.start(d) + s.l()), f.r(), where);
                    assertEquals(s.z(), f.z(), where);
                    Fill[] c = column(d, s.l(), s.z(), v);
                    switch (s.thing()) {
                        case BATTERY -> assertEquals(Fill.BATTERY_CORE, y(c, F + 1), where);
                        case SPAWNER -> assertEquals(Fill.MARROW_CORE, y(c, F + 2), where);
                        case WELL -> assertEquals(Fill.FONT, y(c, F + 1), where);
                        case INDEX -> assertEquals(Fill.WAX, y(c, F + 1), where);
                        case PAD -> assertEquals(Fill.PAD_CORE, y(c, F), where);
                        case EYE -> assertTrue(y(c, F) == Fill.SOCKET_LID || y(c, F) == Fill.SOCKET_SEAM, where + ": " + y(c, F));
                        default -> {}
                    }
                    // and the server finds it standing there
                    assertEquals(f, ScriptoriumPlan.at(f.r() + 0.5, ScriptoriumPlan.STAND, Bands.THREE_Z + f.z() + 0.5, 0.5, 2), where);
                }
                // lecterns stand on open page, their posts up
                for (int[] k : ScriptoriumPlan.pages(d).canopies) {
                    Fill[] post = column(d, k[0] + ScriptoriumPlan.CANOPY, k[1] + ScriptoriumPlan.CANOPY, v);
                    assertEquals(Fill.PLATE_RIB, y(post, F + 1), "seed " + seed + " lectern " + k[0] + "," + k[1]);
                }
            }
        }
    }

    @Test
    void featureIdsAndCountsHoldAcrossSeeds() {
        RingLayouts.seed(1);
        java.util.Map<Integer, Kind> ids = new java.util.HashMap<>();
        for (Feature f : ScriptoriumPlan.features()) ids.put(f.id(), f.kind());
        RingLayouts.seed(2);
        assertEquals(ids.size(), ScriptoriumPlan.features().size());
        for (Feature f : ScriptoriumPlan.features()) assertEquals(ids.get(f.id()), f.kind(), "id " + f.id() + " keeps its kind");
        RingProgress g = RingProgress.scriptorium();
        assertEquals(ScriptoriumPlan.INKWELLS, g.BATTERIES);
        assertEquals(ScriptoriumPlan.RACKS, g.SPAWNERS);
        assertEquals(ScriptoriumPlan.WELLS, g.WELLS);
    }

    @Test
    void leavesLiftIntoARampAndAWallAndLieDown() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
                final int dd = d;
                for (Leaf f : ScriptoriumPlan.pages(d).leaves) {
                    long ramp = first(t -> ScriptoriumPlan.fold(dd, t) == Fold.RAMP), wall = first(t -> ScriptoriumPlan.fold(dd, t) == Fold.WALL);
                    int zl = (f.z0() + f.z1()) / 2;
                    for (int k = 1; k <= f.length(); k++) {
                        int l = f.at(k);
                        Fill[] r = column(d, l, zl, at(ramp, false)), w = column(d, l, zl, at(wall, false));
                        assertNull(y(r, F), "lifted off the page");
                        assertNull(y(w, F), "lifted off the page");
                        if (k <= f.rampReach()) assertEquals(Fill.FOLD_STAIR, y(r, F + k), "the ramp climbs from the crease");
                        if (k == 1) for (int h = 1; h <= f.length(); h++) assertEquals(Fill.VELLUM, y(w, F + h), "the wall stands at the crease");
                        else assertNull(y(w, F + 1));
                        assertEquals(k == 1 ? F + f.length() : -1, ScriptoriumPlan.leafTop(f, l, Fold.WALL));
                    }
                    assertEquals(Fill.SHELF, y(column(d, f.crease(), zl, at(wall, false)), F), "the crease stays");
                }
            }
        }
    }

    @Test
    void theGroundsClocksTurn() {
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            int deep = 0, back0 = 0, back1 = 0, both = 0, flat = 0, wall = 0;
            for (long t = 0; t < 20 * 60 * 6; t++) {
                if (ScriptoriumPlan.inkDeep(d, t)) deep++;
                boolean a = ScriptoriumPlan.blotBack(d, 0, t), b = ScriptoriumPlan.blotBack(d, 1, t);
                if (a) back0++;
                if (b) back1++;
                if (a && b) both++;
                Fold f = ScriptoriumPlan.fold(d, t);
                if (f == Fold.FLAT) flat++;
                if (f == Fold.WALL) wall++;
                // a warning always comes before the change it warns of
                if (!ScriptoriumPlan.inkDeep(d, t) && ScriptoriumPlan.inkDeep(d, t + 1)) assertTrue(ScriptoriumPlan.inkRising(d, t));
                if (ScriptoriumPlan.blotBack(d, 0, t) && !ScriptoriumPlan.blotBack(d, 0, t + 1)) assertTrue(ScriptoriumPlan.blotFading(d, 0, t));
                if (ScriptoriumPlan.fold(d, t) == Fold.FLAT && ScriptoriumPlan.fold(d, t + 1) != Fold.FLAT) assertTrue(ScriptoriumPlan.foldStirring(d, t));
                // a leaf never jumps from flat to standing
                assertFalse(ScriptoriumPlan.fold(d, t) == Fold.FLAT && ScriptoriumPlan.fold(d, t + 1) == Fold.WALL);
                assertFalse(ScriptoriumPlan.fold(d, t) == Fold.WALL && ScriptoriumPlan.fold(d, t + 1) == Fold.FLAT);
            }
            assertTrue(deep > 0 && deep < 20 * 60 * 6 / 2, "the ink rises, and mostly lies low");
            assertTrue(back0 > 0 && back1 > 0 && both == 0, "the blots' two sets are written back by turns");
            assertTrue(flat > wall && wall > 0, "the leaf stands sometimes, lies flat mostly");
        }
    }

    @Test
    void sealGatesTakeFontAndStayOpen() {
        RingProgress g = RingProgress.scriptorium();
        assertEquals(RingProgress.Outcome.POURED, g.pourGate(3, 1, ScriptoriumPlan.GATE / 2).outcome());
        assertFalse(g.gateOpen(3, 1));
        assertEquals(RingProgress.Outcome.OPENED, g.pourGate(3, 1, 1).outcome());
        assertTrue(g.gateOpen(3, 1));
        assertFalse(g.gateOpen(3, 0));
        assertEquals(RingProgress.Outcome.FULL, g.pourGate(3, 1, 1).outcome());
        RingProgress c = g.copy();
        assertTrue(c.gateOpen(3, 1), "a copy (the generator's view) keeps it");
        RingProgress.copyInto(g.fresh(), g);
        assertFalse(g.gateOpen(3, 1), "a new fight shuts them");
    }
}
