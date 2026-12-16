package com.jams.relicforge.core;

import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomGrowths;
import com.jams.relicforge.core.infected.BloomLod;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStage;
import com.jams.relicforge.core.infected.BloomStats;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** Outbreak thread A: the Bloomed's bodies (strains x stages x biomes) built from their seeds. */
class BloomBodiesTest {

    @Test
    void kindRoundTripsThroughTheSeed() {
        for (BloomStrain s : BloomStrain.values())
            for (int st = 1; st <= 3; st++)
                for (int b = 0; b < BloomKind.BIOMES.length; b++) {
                    BloomKind k = new BloomKind(s, st, b);
                    long seed = k.stamp(0x0123_4567_89AB_CDEFL);
                    assertEquals(k, BloomKind.of(seed));
                    assertEquals(0x0023_4567_89AB_CDEFL, seed & 0x00FF_FFFF_FFFF_FFFFL, "the rest of the seed is kept");
                }
        assertEquals(new BloomKind(BloomStrain.DWELLER, 1, 0), BloomKind.of(42), "an unstamped seed");
    }

    @Test
    void sitesPickTheirStrains() {
        assertEquals(BloomStrain.WARD, BloomStrain.forSite(CitySite.HOSPITAL, 0));
        assertEquals(BloomStrain.BLIND, BloomStrain.forSite(CitySite.SEWER, 0));
        assertEquals(BloomStrain.STACK, BloomStrain.forSite(CitySite.INDUSTRIAL, 0));
        assertEquals(BloomStrain.DWELLER, BloomStrain.forSite(CitySite.NONE, 0));
        assertNotEquals(BloomStrain.forSite(CitySite.MILITARY, 0), BloomStrain.forSite(CitySite.MILITARY, 1));
    }

    @Test
    void everyKindAssemblesFromRealParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (BloomStrain s : BloomStrain.values())
            for (int st = 1; st <= 3; st++)
                for (int b = 0; b < BloomKind.BIOMES.length; b++)
                    for (long r = 0; r < 4; r++) {
                        long seed = new BloomKind(s, st, b).stamp(r * 0x9E3779B97F4A7C15L);
                        BodyGenome g = BloomBodies.genome(seed);
                        String id = s + " " + st + " " + b;
                        for (BodyGenome.Growth gr : g.growths())
                            assertTrue(pool.get(BodyPart.Slot.GROWTH, gr.part()).isPresent(), id + " " + gr.part());
                        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
                        assertTrue(a.head() >= 0, id + " has a head");
                        double h = a.heightBlocks();
                        assertTrue(h > 1.4 && h < 3.2, id + " stands " + h + " blocks");
                        for (BodyAssembly.Placed p : a.bones())
                            for (BodyPart.Cube c : p.cubes())
                                assertTrue(c.mat().equals("skin") || FacsimileAtlas.has(c.mat()), id + " " + c.mat());
                        assertEquals(g.growths(), BodyGenome.fromJson(g.toJson()).growths(), id + " survives sync");
                    }
    }

    @Test
    void stagesDeepenIntoTheCity() {
        assertEquals(1, BloomStage.at(10, 0.5));
        assertEquals(2, BloomStage.at(80, 0.5));
        assertEquals(3, BloomStage.at(300, 0.5));
        assertEquals(2, BloomStage.at(300, 0.01), "a few a stage behind");
        assertEquals(3, BloomStage.at(80, 0.99), "a few a stage ahead");
        assertEquals(1, BloomStage.at(0, 0.01));
    }

    @Test
    void laterStagesAreSlowerAndTougher() {
        for (BloomStrain s : BloomStrain.values()) {
            BloomStats a = BloomStats.of(new BloomKind(s, 1, 0)), c = BloomStats.of(new BloomKind(s, 3, 0));
            assertTrue(c.health() > a.health() && c.attack() > a.attack(), s.toString());
            assertTrue(c.speed() <= a.speed(), s.toString());
        }
        assertTrue(BloomStats.of(new BloomKind(BloomStrain.BULWARK, 3, 0)).armor() > BloomStats.of(new BloomKind(BloomStrain.WARD, 3, 0)).armor());
    }

    @Test
    void growthsBreakOffOneAtATime() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (BloomStrain s : BloomStrain.values()) {
            BodyGenome g = BloomBodies.genome(new BloomKind(s, 3, 0).stamp(5));
            java.util.List<BloomGrowths.Box> boxes = BloomGrowths.boxes(g, BodyAssembly.assemble(pool, g));
            long breakable = g.growths().stream().filter(gr -> BloomGrowths.breakable(gr.part())).count();
            assertEquals(breakable, boxes.size(), s + ": a box for every growth that breaks");
            if (boxes.isEmpty()) continue;
            BloomGrowths.Box b = boxes.get(0);
            double[] mid = {(b.min()[0] + b.max()[0]) / 2, (b.min()[1] + b.max()[1]) / 2, (b.min()[2] + b.max()[2]) / 2};
            // A ray straight down onto it from above hits it (or one above it).
            assertNotNull(BloomGrowths.struck(boxes, new double[]{mid[0], 80, mid[2]}, new double[]{0, -1, 0}, 200), s.toString());
            assertTrue(BloomGrowths.health(b, 34) > 0 && BloomGrowths.health(b, 34) <= 17);
            BodyGenome less = BloomGrowths.without(g, b.growth());
            assertEquals(g.growths().size() - 1, less.growths().size());
            assertEquals(boxes.size() - 1, BloomGrowths.boxes(less, BodyAssembly.assemble(pool, less)).size());
        }
    }

    @Test
    void farBodiesCarryTheirGrowths() {
        for (BloomStrain s : BloomStrain.values())
            for (long r = 0; r < 40; r++) {
                BloomLod far = BloomLod.of(new BloomKind(s, 3, 1).stamp(r * 0x9E3779B97F4A7C15L));
                assertTrue(far.boxes().length > 7, s + " shows its figure and growths far off");
                int drawn = 0;
                for (float[] b : far.boxes()) {
                    assertTrue(b[0] >= 0 && b[0] <= 4);
                    drawn += b[0] == BloomLod.LEG ? 2 : 1;
                    for (int k = 1; k <= 3; k++) {
                        assertTrue(b[k] <= b[k + 3] && Math.abs(b[k]) < 40 && Math.abs(b[k + 3]) < 40, s + " box " + k);
                        assertTrue(b[k + 3] - b[k] >= 1, s + " nothing under a pixel");
                    }
                }
                assertTrue(drawn <= BloomLod.MAX, s + " draws " + drawn);
            }
    }

    @Test
    void wardrobeFollowsTheSiteAndOnlyTheSeedsOwnBits() {
        long base = 0x0000_1234_5678_9ABCL;
        BloomKind dweller = new BloomKind(BloomStrain.DWELLER, 2, 0);
        // The kind and site bytes choose the catalogue; the same low bits under another kind roll the same way.
        com.jams.relicforge.core.infected.BloomDress a = com.jams.relicforge.core.infected.BloomDress.of(dweller.stamp(base));
        assertEquals(a, com.jams.relicforge.core.infected.BloomDress.of(dweller.stamp(base)));
        // A hospital body wears hospital clothes; a base's never long hair.
        java.util.Set<String> hospital = java.util.Set.of("gown", "scrubs", "white_coat");
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.Set<Integer> tones = new java.util.HashSet<>();
        for (long r = 0; r < 400; r++) {
            long seed = r * 0x9E3779B97F4A7C15L & 0xFFFF_FFFF_FFFFL;
            var h = com.jams.relicforge.core.infected.BloomDress.of(com.jams.relicforge.core.infected.BloomSiteHint.stamp(
                    new BloomKind(BloomStrain.WARD, 1, 0).stamp(seed), CitySite.HOSPITAL));
            assertTrue(hospital.contains(h.outfitId()), h.outfitId());
            var m = com.jams.relicforge.core.infected.BloomDress.of(com.jams.relicforge.core.infected.BloomSiteHint.stamp(
                    new BloomKind(BloomStrain.BULWARK, 1, 0).stamp(seed), CitySite.MILITARY));
            assertFalse(m.hair().equals("long") || m.hair().equals("bun") || m.hair().equals("curly"));
            assertFalse(m.wear().contains("cap"), "a helmet leaves no room for a cap");
            var d = com.jams.relicforge.core.infected.BloomDress.of(dweller.stamp(seed));
            seen.add(d.outfitId());
            tones.add(d.skin());
            var b = com.jams.relicforge.core.infected.BloomDress.of(new BloomKind(BloomStrain.BLIND, 2, 1).stamp(seed));
            for (String w : b.wear()) assertFalse(com.jams.relicforge.core.infected.BloomDress.headWear(w), "the Blind wear nothing on the head");
        }
        assertTrue(seen.size() >= 10, "home streets show many outfits: " + seen);
        assertTrue(tones.size() >= 8, "many skin tones");
    }

    @Test
    void risenCopiesWearOnlyFungus() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (BloomStrain s : BloomStrain.values())
            for (int b = 0; b < BloomKind.BIOMES.length; b++) {
                var pieces = com.jams.relicforge.core.infected.RisenGrowths.of(pool, new BloomKind(s, 3, b));
                if (s != BloomStrain.BLIND) assertFalse(pieces.isEmpty(), s + " grows something at Rooted");
                for (var p : pieces) {
                    assertTrue(p.cube().mat().endsWith("_" + BloomKind.BIOMES[b]), s + " " + p.cube().mat());
                    assertTrue(p.host() >= 0 && p.host() <= 3);
                }
            }
    }

    @Test
    void aQuarterSprintByDayAndAllAtNight() {
        int sprint = 0, n = 20000;
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < n; i++) {
            long seed = r.nextLong();
            if (com.jams.relicforge.core.infected.BloomPace.sprinter(seed)) sprint++;
            assertTrue(com.jams.relicforge.core.infected.BloomPace.sprints(seed, true));
        }
        assertEquals(0.25, sprint / (double) n, 0.02);
    }
}
