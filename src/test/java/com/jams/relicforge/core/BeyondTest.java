package com.jams.relicforge.core;

import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondDebris;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondRules;
import com.jams.relicforge.core.archivist.beyond.TenderBody;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Archivist finale's Act 2: the dark between's layout, its blocks, the Font's share and the tenders' legs. */
class BeyondTest {
    @Test
    void cracksLeadOutAtTheSamePlaceRoundTheWallAndFallsComeBackThere() {
        for (double a = -3; a <= 3; a += 0.37) {
            double x = Math.cos(a) * 15000, z = Math.sin(a) * 15000;
            double[] out = BeyondMap.fromWall(x, z);
            assertEquals(a, Math.atan2(out[2], out[0]), 1e-9);
            double r = Math.hypot(out[0], out[2]);
            assertTrue(r > BeyondMap.DOME + BeyondMap.WALL && r < BeyondMap.GALLERY_OUT, "onto the gallery");
            double[] back = BeyondMap.toWall(out[0] + 300 * Math.cos(a), out[2] + 300 * Math.sin(a), 15000, 8);
            assertEquals(a, Math.atan2(back[1], back[0]), 1e-9);
            assertEquals(15000 - 8, Math.hypot(back[0], back[1]), 1e-6);
        }
    }

    @Test
    void anchorsAreTwoToEachTakenArmAndOneForTheHeart() {
        Map<Integer, Integer> perArm = new HashMap<>();
        for (int i = 0; i < BeyondMap.ANCHORS; i++) perArm.merge(BeyondMap.arm(i), 1, Integer::sum);
        assertEquals(Map.of(-1, 1, 0, 2, 1, 2, 2, 2, 3, 2), perArm);
        for (int arm = 0; arm < 4; arm++)
            for (int a : BeyondMap.anchorsOf(arm)) assertEquals(arm, BeyondMap.arm(a));
        for (int i = 0; i < BeyondMap.ANCHORS; i++) {
            int[] c = BeyondMap.anchor(i);
            double r = Math.hypot(c[0], c[2]);
            assertTrue(r > BeyondMap.GALLERY_OUT + 100 && r < BeyondMap.BAND_OUT, "out in the dark, reachable");
            assertTrue(c[1] - BeyondMap.ANCHOR_R > BeyondMap.FALL_Y && c[1] + BeyondMap.ANCHOR_R < BeyondMap.WALL_TOP);
        }
    }

    @Test
    void everyThreadIsWalkableFromTheGalleryAndStaysInTheWorld() {
        List<BeyondMap.Thread> threads = BeyondMap.threads();
        assertEquals(BeyondMap.ANCHORS * 3 + 1, threads.size(), "a mooring, a rise and a web strand per anchor, and the Font's");
        for (BeyondMap.Thread t : threads) {
            List<int[]> v = BeyondPlan.voxels(t);
            assertFalse(v.isEmpty());
            for (int[] p : v) assertTrue(p[1] > BeyondMap.FALL_Y && p[1] <= BeyondMap.WALL_TOP, t.kind() + " stays above the dark");
            if (t.kind() == BeyondMap.Kind.MOOR || t.kind() == BeyondMap.Kind.FONT) {
                double r = Math.hypot(t.a()[0], t.a()[2]);
                assertTrue(r < BeyondMap.GALLERY_OUT && r > BeyondMap.GALLERY_OUT - 1, "leaves from the gallery's edge");
                assertEquals(BeyondMap.GALLERY_Y, t.a()[1], 1e-9, "level with its floor");
            }
            // connected: consecutive blocks along it touch (no gap you'd fall through)
            Set<Long> set = new HashSet<>();
            for (int[] p : v) set.add(key(p[0], p[1], p[2]));
            for (int[] p : v) {
                boolean touches = false;
                for (int dx = -1; dx <= 1 && !touches; dx++)
                    for (int dy = -1; dy <= 1 && !touches; dy++)
                        for (int dz = -1; dz <= 1 && !touches; dz++)
                            if ((dx | dy | dz) != 0 && set.contains(key(p[0] + dx, p[1] + dy, p[2] + dz))) touches = true;
                assertTrue(touches, t.kind() + " has no lone blocks");
            }
        }
    }

    @Test
    void theGeneratorDrawsTheGalleryKnotsAndFontAndAgreesAcrossChunkEdges() {
        // the gallery is under the arrival point of any crack
        double[] out = BeyondMap.fromWall(15000, 0);
        Map<Long, BeyondPlan.Fill> one = draw((int) Math.floor(out[0]) - 8, -8, 16, 16);
        BeyondPlan.Fill floor = one.get(key((int) Math.floor(out[0]), BeyondMap.GALLERY_Y, 0));
        assertTrue(floor == BeyondPlan.Fill.GALLERY || floor == BeyondPlan.Fill.LAMP, "gallery floor under the feet: " + floor);
        assertNotNull(one.get(key((int) Math.floor(out[0]), BeyondMap.GALLERY_Y, 0)), "floor under the feet");
        assertNull(one.get(key((int) Math.floor(out[0]), BeyondMap.GALLERY_Y + 1, 0)), "room to stand");
        // every knot is drawn, once, as its anchor's
        for (int i = 0; i < BeyondMap.ANCHORS; i++) {
            for (int k = 0; k < BeyondMap.KNOTS; k++) {
                int[] p = BeyondPlan.knot(i, k);
                Map<Long, BeyondPlan.Fill> at = new HashMap<>();
                Map<Long, Integer> tags = new HashMap<>();
                BeyondPlan.fill(p[0], p[2], 1, 1, 0, 320, (x, y, z, f, tag) -> {
                    at.put(key(x, y, z), f);
                    tags.put(key(x, y, z), tag);
                });
                assertEquals(BeyondPlan.Fill.KNOT, at.get(key(p[0], p[1], p[2])), "anchor " + i + " knot " + k);
                assertEquals(i * 8 + k, tags.get(key(p[0], p[1], p[2])));
            }
        }
        int[] f = BeyondMap.font();
        Map<Long, BeyondPlan.Fill> font = draw(f[0], f[2], 1, 1);
        assertEquals(BeyondPlan.Fill.FONT, font.get(key(f[0], f[1], f[2])));
        // a region drawn whole matches it drawn chunk by chunk
        int x0 = BeyondMap.anchor(2)[0] - 24, z0 = BeyondMap.anchor(2)[2] - 24;
        Map<Long, BeyondPlan.Fill> whole = draw(x0, z0, 48, 48);
        Map<Long, BeyondPlan.Fill> parts = new HashMap<>();
        for (int cx = x0; cx < x0 + 48; cx += 16) for (int cz = z0; cz < z0 + 48; cz += 16) parts.putAll(draw(cx, cz, 16, 16));
        assertEquals(whole, parts);
    }

    @Test
    void debrisFloatsInTheBandAndKeepsClearOfAnchors() {
        List<BeyondMap.Island> islands = BeyondMap.islands();
        assertTrue(islands.size() > 300, "plenty to cross: " + islands.size());
        for (BeyondMap.Island is : islands) {
            int[] e = BeyondPlan.extent(is);
            assertTrue(e[0] > BeyondMap.FALL_Y, "nothing hangs into the bottom: " + is);
            assertTrue(e[1] < BeyondMap.WALL_TOP, "nothing reaches the top: " + is);
            assertTrue(Math.hypot(is.x(), is.z()) > BeyondMap.DOME + BeyondMap.WALL, "outside the dish");
        }
        // every kind of piece turns up, and each is more than a lump: several different blocks in it
        java.util.Set<BeyondMap.Debris> kinds = java.util.EnumSet.noneOf(BeyondMap.Debris.class);
        for (BeyondMap.Island is : islands) kinds.add(is.kind());
        assertEquals(java.util.EnumSet.allOf(BeyondMap.Debris.class), kinds);
        for (BeyondMap.Debris k : BeyondMap.Debris.values()) {
            BeyondMap.Island is = islands.stream().filter(i -> i.kind() == k && !i.stop()).findFirst().orElseThrow();
            // a Backrooms piece is the level's own tiles, and none of its doors leads anywhere out here
            java.util.Set<String> mats = new java.util.TreeSet<>();
            int r = is.r() + 4;
            BeyondPlan.fill(is.x() - r, is.z() - r, 2 * r, 2 * r, 0, 320, (x, y, z, f, tag) -> {
                if (f == BeyondPlan.Fill.ISLAND && !k.rooms()) mats.add(BeyondDebris.mat(tag).name());
                if (f == BeyondPlan.Fill.ROOMS && k.rooms()) {
                    mats.add("tile " + com.jams.relicforge.core.backrooms.Tile.kind(tag));
                    int kind = com.jams.relicforge.core.backrooms.Tile.kind(tag);
                    if (kind == com.jams.relicforge.core.backrooms.Tile.DOOR_LOWER || kind == com.jams.relicforge.core.backrooms.Tile.DOOR_UPPER)
                        assertEquals(0, com.jams.relicforge.core.backrooms.Tile.variant(tag) & (4 | 64), "a door out here is only a door");
                }
            });
            assertTrue(mats.size() >= 4, k + " is made of " + mats);
        }
        for (int n = 0; n < 20; n++) {
            int[] s = BeyondMap.driftSlot(n);
            double r = Math.hypot(s[0], s[2]);
            assertTrue(r > BeyondMap.DOME + 100 && r < BeyondMap.BAND_OUT, "a drift slot is out in the band");
        }
    }

    @Test
    void theFontsShareGrowsWithCutAnchors() {
        assertEquals(0.25, BeyondRules.shareCap(0), 1e-9);
        assertEquals(1.0, BeyondRules.shareCap(BeyondMap.ANCHORS), 1e-9);
        double s = 0;
        for (int i = 0; i < 100; i++) s = BeyondRules.draw(s, 0.5, 0);
        assertEquals(0.25, s, 1e-9, "capped until anchors are cut");
        assertEquals(0.25 + BeyondRules.SHARE_PER_SECOND, BeyondRules.draw(0.25, 1, 4), 1e-9);
        assertEquals(0.9, BeyondRules.draw(0.9, 1, 0), 1e-9, "never taken away");
        assertEquals(BeyondMap.KNOTS, BeyondRules.knotsLeft(0));
        assertEquals(0, BeyondRules.knotsLeft((1 << BeyondMap.KNOTS) - 1));
        assertEquals(2.0, BeyondRules.crawl(1.8, 2.0, 0.3), 1e-9);
        assertEquals(1.5, BeyondRules.crawl(1.8, 0.0, 0.3), 1e-9);
    }

    @Test
    void aTendersPlantedFeetStayPutWhileItWalks() {
        // a foot that is down moves back under the body exactly as far as the body goes forward
        double step = 0.005;
        int planted = 0;
        for (int leg = 0; leg < 6; leg++) {
            for (double w = 0; w < 3; w += step) {
                double[] f0 = TenderBody.foot(leg, w, 1, 0), f1 = TenderBody.foot(leg, w + step, 1, 0);
                if (f0[1] == 0 && f1[1] == 0) {
                    assertEquals(f0[2] + w, f1[2] + w + step, 1e-9, "leg " + leg + " slides at " + w);
                    planted++;
                }
            }
        }
        assertTrue(planted > 6 * 3 / step * 0.4, "feet are down about half the time");
        // the tripod: at any moment three feet are down
        for (double w = 0.01; w < 3; w += 0.1) {
            int down = 0;
            for (int leg = 0; leg < 6; leg++) if (TenderBody.foot(leg, w, 1, 0)[1] == 0) down++;
            assertEquals(3, down, "three down at " + w);
        }
        List<TenderBody.Box> rest = TenderBody.body(0, 0, 0, 0);
        for (TenderBody.Box x : rest) {
            double len = Math.sqrt(x.az()[0] * x.az()[0] + x.az()[1] * x.az()[1] + x.az()[2] * x.az()[2]);
            assertEquals(1, len, 1e-6, "unit axes");
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF);
    }

    private static Map<Long, BeyondPlan.Fill> draw(int x0, int z0, int w, int d) {
        Map<Long, BeyondPlan.Fill> out = new HashMap<>();
        BeyondPlan.fill(x0, z0, w, d, 0, 320, (x, y, z, f, tag) -> out.put(key(x, y, z), f));
        return out;
    }

    @Test
    void theArchivistsSpikesComeFromItsArmsAndStayDrivenIn() {
        // thrown from high over the dome, its arms out round the tear's middle, the body higher still
        double[] arm = Reach.origin(150000, 0, 150000, 0), body = Reach.origin(150000, 0, 150000, -1);
        assertTrue(arm[1] > BeyondMap.WALL_TOP + 500 && body[1] > arm[1], "high over the dome: " + arm[1]);
        assertEquals(BeyondMap.DOME, body[0], 1e-6);
        // they arc up off the arm, over the dome's roof and down on their mark, never through it, from any arm onto
        // anyone out in the debris; they come into the world under its roof close over the mark, in a few seconds
        for (int tear = 0; tear < 4; tear++)
            for (int ar = -1; ar < 4; ar++)
                for (int m = 0; m < 12; m++) {
                    double ang = m * Math.PI / 6 + 0.3, r = BeyondMap.GALLERY_OUT + 20 + m * 90;
                    double[] from = Reach.origin(Math.cos(tear * 1.7) * 3500 * tear, Math.sin(tear * 1.7) * 3500 * tear, 15000, ar);
                    double[] to = {Math.cos(ang) * r, 60 + m * 20, Math.sin(ang) * r}, c = Reach.pull(from, to);
                    for (double t = 0; t <= 1; t += 0.002) {
                        double[] p = Reach.arc(from, c, to, t);
                        double pr = Math.hypot(p[0], p[2]);
                        if (pr < BeyondMap.DOME + 6) assertTrue(p[1] > Math.max(BeyondMap.WALL_TOP, Reach.roofY(pr)) + 15, "over the dome, not through it: " + pr + " at y " + p[1]);
                    }
                    double u = Reach.under(from, c, to, 320);
                    double[] in = Reach.arc(from, c, to, u);
                    assertEquals(316, in[1], 0.5);
                    assertTrue(Math.hypot(in[0] - to[0], in[2] - to[2]) < 140, "comes in over its mark");
                    int ticks = Reach.flight(from, c, to, 320);
                    assertTrue(ticks > 40 && ticks < 200, "in a few seconds: " + ticks);
                }
        // the first lands where they're headed, the rest round it, none far
        double[] first = Reach.landing(new double[] {0, 0, 0}, new double[] {3, 0, 0}, 0, 5);
        assertEquals(3, first[0], 1e-9);
        for (int k = 1; k < Reach.VOLLEY; k++) {
            double[] l = Reach.landing(new double[] {0, 0, 0}, new double[] {0, 0, 0}, k, 5);
            assertTrue(Math.hypot(l[0], l[2]) <= Reach.SPIKE_SPREAD + 1e-9);
        }
        // a spike left standing: into the ground, out of it back up the line, a seam up its middle and a thorned tip
        java.util.List<Reach.Part> parts = Reach.embed(new double[] {0.5, 64, 0.5}, new double[] {0.3, -0.9, 0.1});
        assertTrue(parts.stream().anyMatch(p -> p.kind() == 2) && parts.stream().anyMatch(p -> p.kind() == 1));
        assertTrue(parts.stream().anyMatch(p -> p.y() < 64), "driven in");
        assertTrue(parts.stream().filter(p -> p.kind() == 2).allMatch(p -> p.y() >= 68), "its tip stands up out of the ground");
        assertTrue(parts.size() < 260, "a spike, not a hill: " + parts.size());
        assertFalse(Reach.spike(0.5).isEmpty());
        // a full stare's worth of notice brings a volley; lingering does too, in a few minutes
        assertTrue(Reach.regard(0, 0, Reach.REGARD_STARE)
                >= Reach.REGARD_FULL);
        double r = 0;
        int s = 0;
        while (r < Reach.REGARD_FULL) {
            r = Reach.regard(r, 1, 0);
            s++;
        }
        assertTrue(s >= 120 && s <= 600, "a lingering player is noticed in minutes: " + s);
    }

    @Test
    void anEyeLooksOutOfItsLidsAndBlinksShut() {
        double[] ahead = {0, 0, 1}, top = {0, 0.95, 0.31}, back = {0, 0, -1};
        assertEquals(Reach.Mat.PUPIL, Reach.eyeAt(ahead, 0, 0));
        assertEquals(Reach.Mat.CHITIN, Reach.eyeAt(top, 0, 0));
        assertEquals(Reach.Mat.CHITIN, Reach.eyeAt(back, 1, 0));
        double[] iris = {0.3, 0.05, Math.sqrt(1 - 0.09 - 0.0025)};
        assertEquals(Reach.Mat.IRIS, Reach.eyeAt(iris, 0.5, 0));
        assertEquals(Reach.Mat.CHITIN, Reach.eyeAt(iris, 0, 1));
    }
}
