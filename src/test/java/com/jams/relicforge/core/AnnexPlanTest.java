package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.works.Part;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 1: the Annex's regions and their plan (the Foundry Yards, the Beachhead, the Ward). */
class AnnexPlanTest {
    @Test
    void cellsHoldTheirRegionsAndNeverShareAFile() {
        Set<String> files = new HashSet<>();
        for (int n : new int[]{0, 1, 31, 32, 33, 500}) {
            int[] c = AnnexRegions.centre(n);
            assertEquals(n, AnnexRegions.cell(c[0], c[1]));
            assertEquals(n, AnnexRegions.cell(c[0] + AnnexRegions.RADIUS + 16, c[1] - AnnexRegions.RADIUS - 16), "the margin is in the cell");
            assertTrue(AnnexRegions.inside(n, c[0] + AnnexRegions.RADIUS, c[1]));
            assertFalse(AnnexRegions.inside(n, c[0] + AnnexRegions.RADIUS + 3, c[1]));
            int[] f = AnnexRegions.files(n);
            for (int x = f[0]; x <= f[2]; x++) {
                for (int z = f[1]; z <= f[3]; z++) {
                    assertEquals(n, AnnexRegions.cell(x * 512, z * 512), "file r." + x + "." + z + " starts in the cell");
                    assertEquals(n, AnnexRegions.cell(x * 512 + 511, z * 512 + 511), "and ends in it");
                    assertTrue(files.add(x + "," + z), "no other cell's region uses it");
                }
            }
            double h = AnnexRegions.heart(n);
            assertTrue(h >= 0 && h < 2 * Math.PI);
            assertEquals(h, AnnexRegions.heart(n));
        }
        assertEquals(-1, AnnexRegions.cell(-5, 10));
        assertNotEquals(AnnexRegions.heart(1), AnnexRegions.heart(2));
    }

    @Test
    void strainRisesWithTier() {
        assertEquals(AnnexPlan.strain(1), AnnexPlan.strain(0), "tier 1 at the least");
        for (int tier = 1; tier < 10; tier++) assertTrue(AnnexPlan.strain(tier + 1) > AnnexPlan.strain(tier), "tier " + tier);
    }

    @Test
    void theSameKeyDrawsTheSameRegion() {
        AnnexPlan a = AnnexPlan.of(42, 3, 7), b = AnnexPlan.of(42, 3, 7), c = AnnexPlan.of(43, 3, 7);
        assertEquals(a.yards(), b.yards());
        assertNotEquals(a.yards().stream().map(AnnexPlan.Yard::kind).toList(), c.yards().stream().map(AnnexPlan.Yard::kind).toList());
        for (int[] q : List.of(new int[]{10, 64, 3}, new int[]{-120, 66, 200}, new int[]{0, AnnexPlan.CONDUIT_Y, 24})) {
            assertEquals(a.at(q[0], q[1], q[2]), b.at(q[0], q[1], q[2]));
        }
    }

    @Test
    void theBeachheadIsClearAndHoldsTheWayOut() {
        for (long seed : new long[]{1, 99, -7, 123456789}) {
            AnnexPlan p = AnnexPlan.of(seed, 1, (int) Math.floorMod(seed, 64));
            int[] e = AnnexPlan.exit(), l = AnnexPlan.landing();
            AnnexPlan.Cell exit = p.at(e[0], e[1], e[2]);
            assertNotNull(exit);
            assertEquals(AnnexPlan.Fill.EXIT, exit.fill());
            assertNull(p.at(l[0], l[1], l[2]), "room to stand where you land");
            assertNull(p.at(l[0], l[1] + 1, l[2]));
            assertNotNull(p.at(l[0], l[1] - 1, l[2]), "and something to stand on");
            for (AnnexPlan.Yard y : p.yards()) {
                assertTrue(Math.hypot(y.x(), y.z()) >= AnnexPlan.LANDING, "no yard on the Beachhead: " + y);
                assertTrue(AnnexPlan.inside(y.x(), y.z()));
            }
        }
    }

    @Test
    void foundryYardsFillTheRegionWithoutOverlapping() {
        AnnexPlan p = AnnexPlan.of(2024, 1, 3);
        List<AnnexPlan.Yard> ys = p.yards();
        long foundries = ys.stream().filter(y -> y.kind() == AnnexPlan.Kind.FOUNDRY).count();
        assertTrue(foundries >= 12, "a district of yards, not a few: " + foundries);
        for (int i = 0; i < ys.size(); i++) {
            for (int j = i + 1; j < ys.size(); j++) {
                double d = Math.hypot(ys.get(i).x() - ys.get(j).x(), ys.get(i).z() - ys.get(j).z());
                assertTrue(d >= 24, "yards stand apart: " + ys.get(i) + " " + ys.get(j));
            }
        }
        // A Foundry's print bed is its glyph floor's comb heart, at the ground.
        AnnexPlan.Yard f = ys.stream().filter(y -> y.kind() == AnnexPlan.Kind.FOUNDRY).findFirst().orElseThrow();
        AnnexPlan.Cell bed = p.at(f.x(), f.floor(), f.z());
        assertNotNull(bed);
        assertEquals(Part.COMB, bed.part());
        assertNull(p.at(f.x(), f.floor() + 1, f.z()), "room on the bed for a print");
        // Its plinth steps down a block at a time, so you can climb it.
        for (int d = p.reach(f) - f.rise() - 3; d < p.reach(f) + 2; d++) {
            int here = top(p, f.x() + d, f.z()), next = top(p, f.x() + d + 1, f.z());
            assertTrue(here - next <= 1, "a step of one at " + d + ": " + here + " to " + next);
        }
        assertEquals(AnnexPlan.GROUND, top(p, f.x() + p.reach(f) + 1, f.z()), "and it ends on the ground");
    }

    /** The highest block you could stand on in a column (pits and plinths; not the posts, pipes and what floats over them). */
    static int top(AnnexPlan p, int x, int z) {
        for (int y = AnnexPlan.GROUND + AnnexPlan.MAX_RISE; y > AnnexPlan.FLOOR; y--) {
            AnnexPlan.Cell c = p.at(x, y, z);
            if (c == null || c.part() == Part.AIR) continue;
            if (c.part() == Part.STRUT || c.part() == Part.PIPE || c.part() == Part.PILLAR || c.part() == Part.LENS || c.part() == Part.ROTOR) continue;
            return y;
        }
        return AnnexPlan.FLOOR;
    }

    private static final Map<Long, AnnexPlan> PLANS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, AnnexPlan> e) {
            return size() > 24;
        }
    };

    /** A tier 6 region keyed by its seed (mod 50), built once for the Annex tests that read it. */
    static synchronized AnnexPlan plan(long seed) {
        return PLANS.computeIfAbsent(seed, s -> AnnexPlan.of(s, 6, (int) (s % 50)));
    }

    @Test
    void theWardClosesTheEdgeAndNothingLiesPastIt() {
        AnnexPlan p = AnnexPlan.of(5, 1, 0);
        int r = AnnexRegions.RADIUS;
        AnnexPlan.Cell wall = p.at(r + 1, 120, 0);
        assertNotNull(wall);
        assertEquals(AnnexPlan.Fill.BARRIER, wall.fill());
        assertNull(p.at(r + 4, AnnexPlan.GROUND, 0));
        assertEquals(AnnexPlan.Fill.BEDROCK, p.at(0, AnnexPlan.FLOOR, 200).fill());
        int[] count = new int[1];
        p.fill(r - 8, -8, 32, 16, (x, y, z, part, fill) -> {
            assertTrue((long) x * x + (long) z * z <= (long) (r + 1) * (r + 1), "drawn past the Ward at " + x + "," + z);
            count[0]++;
        });
        assertTrue(count[0] > 0);
    }

    @Test
    void conduitsRunAboveTheGroundOnPortalFrames() {
        AnnexPlan p = AnnexPlan.of(77, 2, 9);
        int pipes = 0, posts = 0, beams = 0;
        for (int x = -200; x <= 200; x += 1) {
            for (int z = -200; z <= 200; z += 5) {
                AnnexPlan.Cell c = p.at(x, AnnexPlan.CONDUIT_Y, z);
                if (c != null && c.part() == Part.PIPE) pipes++;
                if (c != null && c.part() == Part.STRUT) posts++;
                AnnexPlan.Cell b = p.at(x, AnnexPlan.CONDUIT_Y + 3, z);
                if (b != null && (b.part() == Part.PLATE || b.part() == Part.GLYPH)) beams++;
            }
        }
        assertTrue(pipes > 100, "trunk conduits cross the region: " + pipes);
        assertTrue(posts > 5, "held up on posts: " + posts);
        assertTrue(beams > 5, "under beams: " + beams);
    }

    /** rf303: the Works' cells are packed per chunk; what a chunk draws (last put wins) is what {@code at} reads back. */
    @Test
    void packedCellsReadBackAsDrawn() {
        AnnexPlan plan = AnnexPlan.of(12345L, 4, 3);
        AnnexPlan.Yard y = plan.yards().get(0);
        java.util.Map<Long, AnnexPlan.Cell> last = new java.util.HashMap<>();
        int x0 = y.x() - 24, z0 = y.z() - 24;
        plan.fill(x0, z0, 48, 48, (x, yy, z, part, fill) -> last.put(com.jams.relicforge.core.blight.works.Shape.key(x, yy, z), new AnnexPlan.Cell(x, yy, z, part, fill)));
        assertTrue(last.size() > 1000, "the yard draws something");
        int works = 0;
        for (AnnexPlan.Cell c : last.values()) {
            AnnexPlan.Cell got = plan.at(c.x(), c.y(), c.z());
            if (c.part() == Part.AIR || c.part() == Part.CUT) {
                assertNull(got, "open air reads as nothing");
                continue;
            }
            assertEquals(c, got);
            if (c.part() != null && c.fill() == AnnexPlan.Fill.PART) works++;
        }
        assertTrue(works > 100, "the yard's Work is among them");
        assertEquals(plan.turrets().size(), AnnexPlan.of(12345L, 4, 3).turrets().size(), "built the same each time");
    }
}
