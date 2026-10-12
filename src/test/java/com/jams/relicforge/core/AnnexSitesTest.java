package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexPlan.District;
import com.jams.relicforge.core.blight.annex.AnnexPlan.Fill;
import com.jams.relicforge.core.blight.annex.AnnexPlan.Site;
import com.jams.relicforge.core.blight.annex.AnnexPlan.SiteKind;
import com.jams.relicforge.core.blight.works.Part;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 4b: the sites, one in each district, with their objectives, exits and ways in. */
class AnnexSitesTest {
    @Test
    void aSiteInEveryDistrictOneOfThemMain() {
        Set<SiteKind> seen = EnumSet.noneOf(SiteKind.class);
        for (long seed = 0; seed < 40; seed++) {
            AnnexPlan p = AnnexPlan.of(seed, 6, (int) seed);
            Set<District> sited = EnumSet.noneOf(District.class);
            int main = 0;
            for (Site s : p.sites()) {
                assertEquals(s.kind().district, s.yard().district(), "a site stands in its own district");
                assertEquals(s.kind() == SiteKind.CROWN ? AnnexPlan.Kind.CROWN : s.kind().on, s.yard().kind());
                assertTrue(p.yards().contains(s.yard()), "on one of the region's yards");
                assertSame(s, p.siteOn(s.yard()));
                assertTrue(sited.add(s.yard().district()), "one a district");
                if (s.main()) main++;
                seen.add(s.kind());
            }
            assertEquals(EnumSet.copyOf(p.districts()), sited, "every district has its site: " + p.districts());
            assertEquals(1, main, "one main site");
            assertNotNull(p.main());
        }
        assertEquals(EnumSet.allOf(SiteKind.class), seen, "every kind of site turns up");
    }

    @Test
    void theObjectivesAreThereToBreakAndTheExitIsNear() {
        for (long seed = 0; seed < 25; seed++) {
            AnnexPlan p = AnnexPlan.of(seed, 6, (int) seed);
            for (Site s : p.sites()) {
                if (s.kind() != SiteKind.CRUCIBLE) assertFalse(s.objectives().isEmpty(), s.kind() + " has a job");
                for (int[] o : s.objectives()) {
                    AnnexPlan.Cell c = p.at(o[0], o[1], o[2]);
                    assertNotNull(c, s.kind() + " objective is a block at " + o[0] + " " + o[1] + " " + o[2]);
                    if (s.kind() == SiteKind.CROWN) assertEquals(Part.LENS, c.part(), "the Crown's objectives are its lenses");
                    else assertEquals(Fill.KNOT, c.fill(), s.kind() + " objective is a knot");
                }
                int[] e = s.exit();
                assertTrue(Math.hypot(e[0] - s.yard().x(), e[2] - s.yard().z()) <= s.radius() + 2, s.kind() + " exit on its ground");
                if (s.kind() == SiteKind.PRINTER_HALL) assertEquals(AnnexPlan.Kind.FOUNDRY, s.yard().kind());
                if (s.kind() == SiteKind.CROWN || s.kind() == SiteKind.CRUCIBLE) assertNull(s.boss(), "no boss of its own");
                else assertNotNull(s.boss());
            }
            int[] seal = p.spireSeal();
            if (seal != null) assertEquals(Fill.DOWN, p.at(seal[0], seal[1], seal[2]).fill(), "the Spire's seal is open down");
        }
    }

    @Test
    void theSiphonHeadsBoreCanBeClimbedOutOf() {
        int done = 0;
        for (long seed = 0; seed < 400 && done < 10; seed++) {
            AnnexPlan p = AnnexPlan.of(seed, 6, (int) (seed % 50));
            for (Site s : p.sites()) {
                if (s.kind() != SiteKind.SIPHON_HEAD) continue;
                int x = s.yard().x(), z = s.yard().z();
                assertNotNull(p.at(x + 1, AnnexPlan.FLOOR + 2, z), "a floor at the bottom of the bore");
                assertNull(p.at(x + 1, AnnexPlan.FLOOR + 4, z), "open over it");
                int top = climb(p, x, z, 22, (AnnexPlan.FLOOR + 3) * 2, x + 1, z, AnnexPlan.GROUND + 4, new java.util.ArrayList<>());
                assertTrue(top >= (s.yard().floor() + 1) * 2, "up out of the bore to the pit's floor (" + seed + "): reached " + top / 2.0);
                done++;
            }
        }
        assertTrue(done > 0);
    }

    @Test
    void theCrownsStairClimbsToItsLenses() {
        int done = 0;
        for (long seed = 0; seed < 400 && done < 10; seed++) {
            AnnexPlan p = AnnexPlan.of(seed, 6, (int) (seed % 50));
            for (Site s : p.sites()) {
                if (s.kind() != SiteKind.CROWN) continue;
                int x = s.yard().x(), z = s.yard().z(), f = s.yard().floor();
                int high = f;
                for (int[] o : s.objectives()) high = Math.max(high, o[1]);
                // Start on the plinth, just outside the stair.
                int sx = x, sz = z;
                for (int r = 4; r < s.radius() + 3; r++) {
                    if (p.at(x + r, f + 1, z) == null && p.at(x + r, f + 2, z) == null && p.at(x + r, f, z) != null) {
                        sx = x + r;
                        break;
                    }
                }
                assertNotEquals(x, sx, "somewhere to stand at the Crown's foot");
                java.util.List<double[]> stood = new java.util.ArrayList<>();
                int top = climb(p, x, z, 12, (f + 1) * 2, sx, sz, high + 6, stood);
                assertTrue(top >= (high - 4) * 2, "up the stair to the lenses (" + seed + "): reached " + top / 2.0 + " of " + high);
                // Every lens within reach (4.5 blocks from the eyes) of somewhere you can stand.
                for (int[] o : s.objectives()) {
                    boolean reach = false;
                    for (double[] e : stood)
                        if (Math.hypot(Math.hypot(e[0] - (o[0] + 0.5), e[2] - (o[2] + 0.5)), e[1] + 1.6 - (o[1] + 0.5)) <= 4.5) reach = true;
                    assertTrue(reach, "lens at " + (o[0] - x) + " " + (o[1] - f) + " " + (o[2] - z) + " within reach (" + seed + ")");
                }
                done++;
            }
        }
        assertTrue(done > 0);
    }

    /**
     * Where a walker can get to (as half blocks): from standing at {@code from} (a surface, in half blocks) in column
     * (sx, sz), within {@code r} of (cx, cz), moving to a next column (diagonals too, round open corners), rising at
     * most a block, dropping any way, with two blocks over its head. Returns the highest surface reached; every place it
     * stood goes in {@code stood} (x, feet, z).
     */
    private static int climb(AnnexPlan p, int cx, int cz, int r, int from, int sx, int sz, int yTop, java.util.List<double[]> stood) {
        int y0 = AnnexPlan.FLOOR, n = (yTop - y0 + 4) * 2;
        int w = 2 * r + 1;
        boolean[][] solid = new boolean[w * w][];
        for (int i = 0; i < w; i++) {
            for (int k = 0; k < w; k++) {
                boolean[] col = new boolean[n];
                for (int y = y0; y < yTop + 3; y++) {
                    AnnexPlan.Cell c = p.at(cx - r + i, y, cz - r + k);
                    if (c == null) continue;
                    boolean lo = true, hi = true;
                    if (c.fill() == Fill.ICHOR || c.fill() == Fill.DOWN) lo = hi = false;
                    else if (c.part() == Part.GANTRY) hi = false;
                    else if (c.part() == Part.GANTRY_TOP) lo = false;
                    col[(y - y0) * 2] = lo;
                    col[(y - y0) * 2 + 1] = hi;
                }
                solid[i * w + k] = col;
            }
        }
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        int fi = sx - cx + r, fk = sz - cz + r, fh = from - y0 * 2;
        assertTrue(standable(solid[fi * w + fk], fh), "the walker can stand where it starts");
        q.add(new int[]{fi, fk, fh});
        seen.add(((long) fi * w + fk) * n + fh);
        int best = fh;
        while (!q.isEmpty()) {
            int[] at = q.poll();
            best = Math.max(best, at[2]);
            stood.add(new double[]{cx - r + at[0] + 0.5, (at[2] + y0 * 2) / 2.0, cz - r + at[1] + 0.5});
            for (int di = -1; di <= 1; di++) {
                for (int dk = -1; dk <= 1; dk++) {
                    if (di == 0 && dk == 0) continue;
                    int i = at[0] + di, k = at[1] + dk;
                    if (i < 0 || k < 0 || i >= w || k >= w) continue;
                    boolean[] col = solid[i * w + k];
                    for (int h = 1; h < n - 4; h++) {
                        if (h - at[2] > 2 || !standable(col, h)) continue;
                        int lo = Math.max(h, at[2]), hi = lo + 4;
                        if (!free(solid[at[0] * w + at[1]], at[2], hi) || !free(col, h, hi)) continue;
                        if (di != 0 && dk != 0 && !free(solid[(at[0] + di) * w + at[1]], lo, hi) && !free(solid[at[0] * w + at[1] + dk], lo, hi)) continue;
                        long key = ((long) i * w + k) * n + h;
                        if (seen.add(key)) q.add(new int[]{i, k, h});
                    }
                }
            }
        }
        return best + y0 * 2;
    }

    private static boolean standable(boolean[] col, int h) {
        return h > 0 && col[h - 1] && free(col, h, h + 4);
    }

    private static boolean free(boolean[] col, int from, int to) {
        for (int h = Math.max(0, from); h < Math.min(col.length, to); h++) if (col[h]) return false;
        return true;
    }
}
