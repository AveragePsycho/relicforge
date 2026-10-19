package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

/** Ring one inside the Archivist (Jams I1-I14 A): its layout fits, its blocks repeat round the seam, and its progress rules hold. */
class RingOneTest {
    @Test
    void everyDistrictHasItsOrgans() {
        assertEquals(RingPlan.DISTRICTS * 10, RingPlan.features().size());
        for (Feature f : RingPlan.features()) {
            assertEquals(f.district(), RingPlan.district(f.r()), f + " sits in its own district");
            assertEquals(f, RingPlan.byId(f.id()));
        }
    }

    @Test
    void organsKeepClearOfEachOtherTheWallsAndTheSeam() {
        List<Feature> all = RingPlan.features();
        for (int i = 0; i < all.size(); i++) {
            Feature a = all.get(i);
            if (a.kind() != Kind.DOOR) assertTrue(Math.abs(a.z()) + a.radius() < RingPlan.HALF - 4, a + " clears the walls");
            assertFalse(RingPlan.nearSeam(a.r(), a.radius() + 8), a + " clears the seam");
            for (int j = i + 1; j < all.size(); j++) {
                Feature b = all.get(j);
                if (a.kind() == Kind.DOOR || b.kind() == Kind.DOOR) continue;
                double d = Math.hypot(RingPlan.toward(a.r(), b.r()), a.z() - b.z());
                assertTrue(d > a.radius() + b.radius() + 4, a + " and " + b + " are " + d + " apart");
            }
        }
    }

    @Test
    void graftSlotsLieInOpenGround() {
        for (int[] g : RingPlan.graftSlots()) {
            assertNull(RingPlan.at(g[0], g[1], 8), "slot " + g[0] + "," + g[1] + " is clear of the organs");
            int l = RingPlan.local(g[0]);
            assertTrue(l > RingPlan.BULKHEAD_THICK + 8, "slot clears its bulkhead");
        }
    }

    @Test
    void blocksRepeatRoundTheRing() {
        for (int x = -40; x < 2100; x += 37) {
            for (int z = -110; z <= 110; z += 13) {
                for (int y = InsidePlan.BASE; y < RingPlan.FLOOR + RingPlan.WALL + 4; y += 3) {
                    assertEquals(InsidePlan.at(x, y, z, InsidePlan.FRESH), InsidePlan.at(x + RingPlan.LEN, y, z, InsidePlan.FRESH),
                            "block " + x + "," + y + "," + z + " meets its copy a ring round");
                }
            }
        }
    }

    @Test
    void wallsAndBarriersHoldEveryoneIn() {
        assertEquals(Fill.PLATE, InsidePlan.at(500, RingPlan.FLOOR + 5, RingPlan.HALF, InsidePlan.FRESH) == Fill.PLATE_RIB ? Fill.PLATE
                : InsidePlan.at(500, RingPlan.FLOOR + 5, RingPlan.HALF, InsidePlan.FRESH));
        assertEquals(Fill.BARRIER, InsidePlan.at(500, 300, RingPlan.HALF + RingPlan.WALL_THICK, InsidePlan.FRESH));
        assertEquals(Fill.BARRIER, InsidePlan.at(500, 300, -RingPlan.HALF - RingPlan.WALL_THICK - 1, InsidePlan.FRESH));
        // over a bulkhead too
        assertEquals(Fill.BARRIER, InsidePlan.at(RingPlan.start(2) + 1, 300, 40, InsidePlan.FRESH));
    }

    @Test
    void doorsOpenAsTheyShow() {
        Feature door = RingPlan.feature(Kind.DOOR, 3, 0);
        int y = RingPlan.FLOOR + 1 + RingPlan.DOOR_R;
        assertEquals(Fill.DOOR_LID, InsidePlan.at(door.r(), y, 2, InsidePlan.FRESH));
        InsidePlan.View open = new Fresh() {
            @Override
            public boolean doorOpen(int d) {
                return d == 3;
            }
        };
        assertNull(InsidePlan.at(door.r(), y, 2, open), "an open iris is a way through");
        assertEquals(Fill.DOOR_RIM, InsidePlan.at(door.r(), y, RingPlan.DOOR_R, open));
    }

    @Test
    void theGreatEyeShowsSealedOrOpen() {
        Feature eye = RingPlan.feature(Kind.SOCKET, 1, 0);
        assertEquals(Fill.SOCKET_LID, InsidePlan.at(eye.r() + 3, RingPlan.FLOOR, 4, InsidePlan.FRESH));
        InsidePlan.View open = new Fresh() {
            @Override
            public boolean eyeOpen(int d) {
                return true;
            }
        };
        assertEquals(Fill.LENS, InsidePlan.at(eye.r() + 3, RingPlan.FLOOR, 4, open));
        assertEquals(Fill.HOLLOW, InsidePlan.at(eye.r() + 3, RingPlan.FLOOR - 3, 4, open));
        assertEquals(Fill.PUPIL, InsidePlan.at(eye.r(), RingPlan.FLOOR - InsidePlan.PIT, 0, open));
    }

    @Test
    void poursOpenDoorsLightBatteriesAndTheEyeWaits() {
        RingProgress g = new RingProgress();
        Feature door = RingPlan.feature(Kind.DOOR, 0, 0);
        double used = 0;
        RingProgress.Poured p = null;
        for (int i = 0; i < 20 && (p == null || p.outcome() != RingProgress.Outcome.OPENED); i++) {
            p = g.pour(door, InsideRules.POUR, 0);
            used += p.used();
        }
        assertEquals(RingProgress.Outcome.OPENED, p.outcome());
        assertEquals(InsideRules.DOOR, used, 1e-9);

        Feature eye = RingPlan.feature(Kind.SOCKET, 0, 0);
        assertEquals(RingProgress.Outcome.NOT_YET, g.pour(eye, 0.1, 0).outcome());
        for (int i = 0; i < RingPlan.SPAWNERS.length; i++) g.pour(RingPlan.feature(Kind.SPAWNER, 0, i), 1, 0);
        for (int i = 0; i < RingPlan.BATTERIES.length; i++) {
            assertEquals(RingProgress.Outcome.LIT, g.pour(RingPlan.feature(Kind.BATTERY, 0, i), 1, 0).outcome());
        }
        assertTrue(g.districtClean(0));
        assertTrue(g.eyeReady(0));
        assertEquals(RingProgress.Outcome.EYE_OPENED, g.pour(eye, 1, 0).outcome());
        assertEquals(1, g.eyeMask());
    }

    @Test
    void whatNobodyHoldsSlipsBack() {
        RingProgress g = new RingProgress();
        g.open(2, 0);
        RingProgress.Ticked t = g.tick(InsideRules.DOOR_HOLD + 1, 1);
        assertEquals(1 << 2, t.sealed(), "an unpowered door reseals");
        // a lit battery by the door holds it open
        g.open(2, 0);
        g.battery[2 * RingPlan.BATTERIES.length] = 1;
        assertEquals(0, g.tick(InsideRules.DOOR_HOLD * 3, 1).sealed());
        // and batteries drain to nothing in eight minutes
        RingProgress h = new RingProgress();
        h.battery[0] = 1;
        for (int i = 0; i < 20 * 60 * 8 + 5; i++) h.tick(i, 1);
        assertEquals(0, h.battery[0], 1e-9);
    }

    @Test
    void theSpokeOpensWhenEnoughBatteriesAreLitAtOnce() {
        RingProgress g = new RingProgress();
        int need = InsideRules.spokeNeeds(2, g.battery.length);
        for (int i = 0; i < need - 1; i++) g.battery[i] = 1;
        assertFalse(g.tick(1, 2).spokeOpened());
        g.battery[need - 1] = 1;
        assertTrue(g.tick(2, 2).spokeOpened());
        assertTrue(g.spokeOpen);
    }

    @Test
    void wellsGiveWhatTheyHoldAndWellUpAgain() {
        RingProgress g = new RingProgress();
        double got = 0;
        for (int i = 0; i < 1000; i++) got += g.drink(0, 0, 10);
        assertEquals(InsideRules.WELL, got, 1e-9);
        assertEquals(0, g.drink(0, 0, 10));
        for (int i = 0; i < 20 * 120; i++) g.tick(i, 1);
        assertTrue(g.well(0, 0) > 0.3, "a contested well wells up slower, but it does");
    }

    @Test
    void riftsCutTheBandClearOfOrgansAndGrafts() {
        for (int d = 0; d < RingPlan.DISTRICTS; d++) {
            int r0 = RingPlan.rift(d);
            assertEquals(d, RingPlan.district(r0));
            assertFalse(RingPlan.nearSeam(r0, RingPlan.RIFT_LEN + 8), "district " + d + "'s rift clears the seam");
            for (Feature f : RingPlan.features()) {
                if (f.kind() == Kind.DOOR) continue;
                int along = RingPlan.toward(r0, f.r());
                assertTrue(along < -f.radius() - 3 || along > RingPlan.RIFT_LEN + f.radius() + 2, f + " clears the rift");
            }
            for (int[] g : RingPlan.graftSlots()) {
                int along = RingPlan.toward(r0, g[0]);
                // taken ground is cut to 18 from its middle
                assertTrue(along < -20 || along > RingPlan.RIFT_LEN + 19, "graft slot " + g[0] + " clears the rift");
            }
        }
        // the batteries either side of it are 0 (before) and 1 (after)
        assertTrue(RingPlan.BATTERIES[0][0] < RingPlan.RIFT_AT && RingPlan.BATTERIES[1][0] > RingPlan.RIFT_AT + RingPlan.RIFT_LEN);
    }

    @Test
    void aRiftIsOpenUntilItsBridgeIsUp() {
        int x = RingPlan.rift(2) + RingPlan.RIFT_LEN / 2;
        for (int y = InsidePlan.BASE; y <= RingPlan.FLOOR + 2; y++) assertNull(InsidePlan.at(x, y, 0, InsidePlan.FRESH), "open at y " + y);
        InsidePlan.View up = new Fresh() {
            @Override public boolean bridge(int d) { return d == 2; }
        };
        assertEquals(Fill.BRIDGE, InsidePlan.at(x, RingPlan.FLOOR, 0, up));
        assertEquals(Fill.BRIDGE, InsidePlan.at(x, RingPlan.FLOOR, -RingPlan.BRIDGE_HALF, up));
        assertNull(InsidePlan.at(x, RingPlan.FLOOR, RingPlan.BRIDGE_HALF + 1, up), "only the bridge's width");
        assertNull(InsidePlan.at(x, RingPlan.FLOOR - 1, 0, up), "nothing under it but the dark");
        assertEquals(Fill.RIFT_LIP, InsidePlan.at(RingPlan.rift(2), RingPlan.FLOOR, 30, InsidePlan.FRESH));
        RingProgress g = new RingProgress();
        assertFalse(g.bridge(2));
        g.battery[2 * RingPlan.BATTERIES.length + 1] = 1;
        assertTrue(g.bridge(2), "the battery after the rift holds it up as well as the one before");
    }

    @Test
    void theFeverRisesThenBurnsAndSparesWonDistricts() {
        int rising = 0, burning = 0;
        for (long t = InsideRules.FEVER_EVERY; t < InsideRules.FEVER_EVERY * 2L; t++) {
            InsideRules.Fever f = InsideRules.fever(t, 3, false);
            if (f == InsideRules.Fever.RISING) rising++;
            if (f == InsideRules.Fever.SURGE) {
                burning++;
                assertEquals(InsideRules.Fever.RISING, InsideRules.fever(t - burning, 3, false), "it warns before it burns");
            }
            assertEquals(InsideRules.Fever.NONE, InsideRules.fever(t, 3, true));
        }
        assertEquals(InsideRules.FEVER_WARN, rising);
        assertEquals(InsideRules.FEVER_SURGE, burning);
        // its ticks left count down to the turn of the phase
        for (long t = 0; t < InsideRules.FEVER_EVERY * 2L; t++) {
            InsideRules.Fever f = InsideRules.fever(t, 0, false);
            if (f == InsideRules.Fever.NONE) continue;
            int left = InsideRules.feverLeft(t, 0, false);
            assertTrue(left >= 1);
            assertEquals(f, InsideRules.fever(t + left - 1, 0, false));
            assertTrue(InsideRules.fever(t + left, 0, false) != f);
        }
    }

    /** The fresh view, to override a piece of. */
    private static class Fresh implements InsidePlan.View {
        public boolean clean(int d) { return false; }
        public boolean doorOpen(int d) { return false; }
        public int battery(int d, int i) { return 0; }
        public boolean spawnerClean(int d, int i) { return false; }
        public boolean eyeOpen(int d) { return false; }
        public int well(int d, int i) { return 2; }
        public boolean padLit(int d) { return false; }
    }
}
