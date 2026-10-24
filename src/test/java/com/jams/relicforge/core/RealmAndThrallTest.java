package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.realm.CaptureRules;
import com.jams.relicforge.core.realm.CaptureVolume;
import com.jams.relicforge.core.realm.RealmGrid;
import com.jams.relicforge.core.realm.RealmLayout;
import com.jams.relicforge.core.realm.RealmSpec;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Ossuary;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallBodies;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.summon.ThrallRoster;
import com.jams.relicforge.core.summon.ThrallSpec;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf58: the pocket realm's layout rules and the necromancer's ossuary, grafting and roster. */
class RealmAndThrallTest {

    private static RealmSpec spec(int w, int h, int d, String shape) {
        return new RealmSpec(w, h, d, shape, 1, 0, RealmSpec.THRESHOLD, 0, 60, RealmSpec.MOVE);
    }

    private static Set<String> keys(List<int[]> offsets) {
        Set<String> out = new HashSet<>();
        for (int[] o : offsets) out.add(o[0] + "," + o[1] + "," + o[2]);
        return out;
    }

    // --- the realm --------------------------------------------------------------------------------

    @Test
    void shapesTakeWhatTheySay() {
        RealmSpec box = spec(7, 5, 9, RealmSpec.BOX);
        assertEquals(7 * 5 * 9, CaptureVolume.size(box));
        for (String shape : RealmSpec.SHAPES) {
            RealmSpec s = spec(9, 6, 7, shape);
            Set<String> in = keys(CaptureVolume.offsets(s));
            // The floor under the caster's feet and the space they stand in always come.
            assertTrue(in.contains("0,-1,0") && in.contains("0,0,0") && in.contains("0,1,0"), shape);
            // Nothing outside the box.
            for (int[] o : CaptureVolume.offsets(s)) {
                assertTrue(Math.abs(o[0]) <= 4 && Math.abs(o[2]) <= 3 && o[1] >= -1 && o[1] <= 4, shape);
            }
            if (!shape.equals(RealmSpec.BOX)) assertTrue(in.size() < 9 * 6 * 7, shape + " is smaller than its box");
        }
        // The tent's floor is the full footprint and it narrows to a ridge.
        RealmSpec tent = spec(9, 6, 7, RealmSpec.TENT);
        Set<String> t = keys(CaptureVolume.offsets(tent));
        assertTrue(t.contains("4,-1,3") && t.contains("-4,-1,-3"));
        assertFalse(t.contains("4,4,0"), "the ridge is narrow");
        assertTrue(t.contains("0,4,0"));
    }

    @Test
    void blocksComeOutTopDownAndGoInBottomUp() {
        RealmSpec s = spec(5, 4, 5, RealmSpec.DOME);
        List<int[]> out = CaptureVolume.removalOrder(s), in = CaptureVolume.placementOrder(s);
        for (int i = 1; i < out.size(); i++) assertTrue(out.get(i - 1)[1] >= out.get(i)[1]);
        for (int i = 1; i < in.size(); i++) assertTrue(in.get(i - 1)[1] <= in.get(i)[1]);
        assertEquals(keys(out), keys(in));
    }

    @Test
    void rotationRoundTrips() {
        int[] o = {3, 2, -5};
        for (int q = -4; q <= 8; q++) assertArrayEquals(o, CaptureVolume.unrotate(CaptureVolume.rotate(o, q), q));
        assertArrayEquals(new int[]{5, 2, 3}, CaptureVolume.rotate(o, 1));
    }

    @Test
    void cellsNeverMeet() {
        int reach = RealmSpec.MAX_HALF + 2; // the biggest realm and its membrane, either way round
        assertTrue(RealmGrid.SPACING > 2 * reach + 64);
        Set<Integer> seen = new HashSet<>();
        for (int i : new int[]{0, 1, 2, 1023, 1024, 1025, 50_000}) {
            int[] a = RealmGrid.anchor(i);
            assertEquals(i, RealmGrid.cellAt(a[0], a[2]));
            assertEquals(i, RealmGrid.cellAt(a[0] + reach, a[2] - reach));
            assertTrue(seen.add(a[0] * 31 + a[2]));
        }
        assertEquals(-1, RealmGrid.cellAt(-1, 5));
    }

    @Test
    void theMembraneClosesEveryShapeIn() {
        for (String shape : RealmSpec.SHAPES) {
            RealmSpec s = spec(7, 5, 5, shape);
            Set<String> vol = keys(CaptureVolume.offsets(s)), mem = keys(RealmLayout.membrane(s));
            for (String v : vol) assertFalse(mem.contains(v), "membrane inside the volume at " + v);
            // Walk out from any volume block in each direction: you hit the membrane before leaving the box.
            for (int[] o : CaptureVolume.offsets(s)) {
                int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                for (int[] d : dirs) {
                    int x = o[0], y = o[1], z = o[2];
                    boolean hit = false;
                    for (int step = 0; step < 40 && !hit; step++) {
                        x += d[0]; y += d[1]; z += d[2];
                        hit = mem.contains(x + "," + y + "," + z);
                    }
                    assertTrue(hit, shape + " leaks from " + o[0] + "," + o[1] + "," + o[2]);
                }
            }
        }
    }

    @Test
    void youLandOnYourFeet() {
        RealmSpec s = spec(7, 5, 7, RealmSpec.BOX);
        // A flat floor: the centre.
        assertArrayEquals(new int[]{0, 0, 0}, RealmLayout.entryPoint(s, (x, y, z) -> y == -1));
        // A pillar in the middle: the nearest spot beside it.
        int[] p = RealmLayout.entryPoint(s, (x, y, z) -> y == -1 || (x == 0 && z == 0));
        assertEquals(1, Math.max(Math.abs(p[0]), Math.abs(p[2])));
        assertEquals(0, p[1]);
        // A step up: you stand on it.
        int[] q = RealmLayout.entryPoint(s, (x, y, z) -> y <= 0);
        assertEquals(1, q[1]);
        // Nowhere to stand: the centre (the membrane catches you).
        assertArrayEquals(new int[]{0, 0, 0}, RealmLayout.entryPoint(s, (x, y, z) -> false));
    }

    @Test
    void captureRules() {
        assertEquals(CaptureRules.Verdict.EMPTY, CaptureRules.judge("minecraft:cave_air", 0, false));
        assertEquals(CaptureRules.Verdict.TAKE, CaptureRules.judge("minecraft:chest", 2.5f, true));
        assertEquals(CaptureRules.Verdict.LEAVE, CaptureRules.judge("minecraft:bedrock", -1, false));
        assertEquals(CaptureRules.Verdict.LEAVE, CaptureRules.judge("modded:unbreakable", -1, false));
        assertEquals(CaptureRules.Verdict.LEAVE, CaptureRules.judge("relicforge:fold_threshold", 1, false));
        assertTrue(CaptureRules.canReturnOver("minecraft:air", false));
        assertTrue(CaptureRules.canReturnOver("minecraft:short_grass", true));
        assertFalse(CaptureRules.canReturnOver("minecraft:cobblestone", false));
    }

    @Test
    void specsClamp() {
        RealmSpec s = new RealmSpec(100, 100, 4, "spiral", 0, -2, "?", -1, -5, "?");
        assertEquals(25, s.width());
        assertEquals(3, s.depth());
        assertEquals(16, s.height());
        assertEquals(RealmSpec.BOX, s.shape());
        assertEquals(1, s.rooms());
        assertEquals(RealmSpec.THRESHOLD, s.entry());
        assertTrue(s.moves());
    }

    // --- the thralls ------------------------------------------------------------------------------

    private static Remains creature(String id, double health, double height, long seed) {
        return new Remains(id, id, health, 4, 0.6, height, Remains.LAND, "", seed);
    }

    @Test
    void theOssuaryKeepsTheNewestAndTheRecipeFollows() {
        Ossuary o = Ossuary.EMPTY;
        for (int i = 0; i < 5; i++) o = o.with(creature("m" + i, 20, 1.8, i), 3);
        assertEquals(List.of("m2", "m3", "m4"), o.remains().stream().map(Remains::source).toList());
        o = o.withRecipe(new ThrallRecipe(1, List.of(new ThrallRecipe.Graft(Grafting.HEAD, 0), new ThrallRecipe.Graft(Grafting.SKIN, 2))));
        o = o.with(creature("m5", 20, 1.8, 5), 3);
        // m2 left: the base moves down one, the graft that pointed at m2 is gone.
        assertEquals(0, o.recipe().base());
        assertEquals(List.of(new ThrallRecipe.Graft(Grafting.SKIN, 1)), o.recipe().grafts());
        Ossuary back = Ossuary.fromJson(o.toJson());
        assertEquals(o, back);
        assertEquals(Ossuary.EMPTY, Ossuary.fromJson("not json"));
        assertEquals(Ossuary.EMPTY, Ossuary.EMPTY.with(creature("x", 1, 1, 1), 0));
    }

    @Test
    void thrallsImitateTheDead() throws Exception {
        BodyPool pool = FacsimileTest.pool();
        Remains chicken = creature("minecraft:chicken", 4, 0.7, 1), ravager = creature("minecraft:ravager", 100, 2.2, 2);
        BodyGenome small = ThrallBodies.of(pool, chicken), big = ThrallBodies.of(pool, ravager);
        assertEquals(ThrallBodies.MIN_SCALE, small.scale(), 1e-9);
        assertTrue(big.scale() > 1);
        assertTrue(small.quirks().isEmpty() && big.quirks().isEmpty(), "thralls don't freeze or stare");
        assertEquals(small, ThrallBodies.of(pool, chicken), "the same remains grow the same body");
        // A Facsimile comes back in its own body.
        BodyGenome own = BodyGenerator.generate(pool, Seeds.mix(9));
        Remains fac = new Remains("relicforge:facsimile", "Facsimile", 60, 6, 1, 2, Remains.LAND, own.toJson(), 9);
        BodyGenome back = ThrallBodies.of(pool, fac);
        assertEquals(own.head(), back.head());
        assertEquals(own.torso(), back.torso());
        // Fliers grow wings, swimmers a fish's body.
        BodyGenome flier = ThrallBodies.of(pool, new Remains("minecraft:phantom", "Phantom", 20, 6, 0.9, 0.5, Remains.AIR, "", 3));
        assertTrue(flier.growths().stream().anyMatch(g -> g.part().startsWith("wings")), flier.toJson());
        BodyGenome fish = ThrallBodies.of(pool, new Remains("minecraft:cod", "Cod", 3, 1, 0.5, 0.3, Remains.SEA, "", 4));
        assertTrue(fish.plan().equals("fish") || fish.plan().equals("eel"), fish.plan());
        // Every thrall body assembles.
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome g = ThrallBodies.of(pool, creature("minecraft:zombie", 20, 1.95, seed));
            assertNotNull(BodyStats.of(pool, g, BodyAssembly.assemble(pool, g)));
        }
    }

    @Test
    void graftsFollowTheBodyRules() throws Exception {
        BodyPool pool = FacsimileTest.pool();
        Ossuary o = Ossuary.EMPTY;
        for (long seed = 0; seed < 6; seed++) o = o.with(creature("minecraft:zombie", 20, 1.9, seed * 7 + 1), 8);
        o = o.with(new Remains("minecraft:cod", "Cod", 3, 1, 0.5, 0.3, Remains.SEA, "", 4), 8);
        List<BodyGenome> bodies = ThrallBodies.all(pool, o);
        int fishIndex = bodies.size() - 1;

        // Find a head graft that differs and takes.
        int donor = -1;
        for (int i = 1; i < fishIndex; i++) if (!bodies.get(i).head().equals(bodies.get(0).head())) donor = i;
        if (donor > 0) {
            Grafting.Result r = Grafting.build(pool, bodies, new ThrallRecipe(0, List.of(new ThrallRecipe.Graft(Grafting.HEAD, donor))), 1);
            assertEquals(bodies.get(donor).head(), r.body().head(), r.refused().toString());
            assertNotNull(BodyAssembly.assemble(pool, r.body()));
        }
        // A fish head never goes on a land body; a land arm never goes on a fish.
        Grafting.Result fishHead = Grafting.build(pool, bodies, new ThrallRecipe(0, List.of(new ThrallRecipe.Graft(Grafting.HEAD, fishIndex))), 3);
        assertEquals(bodies.get(0).head(), fishHead.body().head());
        assertEquals(1, fishHead.refused().size());
        Grafting.Result armOnFish = Grafting.build(pool, bodies, new ThrallRecipe(fishIndex, List.of(new ThrallRecipe.Graft(Grafting.ARM_L, 0))), 3);
        assertNull(armOnFish.body().armL());
        assertEquals(1, armOnFish.refused().size());
        // No more grafts than allowed.
        ThrallRecipe many = new ThrallRecipe(0, List.of(new ThrallRecipe.Graft(Grafting.SKIN, 1), new ThrallRecipe.Graft(Grafting.SKIN, 2),
                new ThrallRecipe.Graft(Grafting.GROWTH, 3), new ThrallRecipe.Graft(Grafting.GROWTH, 4)));
        Grafting.Result capped = Grafting.build(pool, bodies, many, 1);
        assertTrue(capped.refused().stream().anyMatch(s -> s.contains("no grafts left")), capped.refused().toString());
        // Growth grafts land on free sockets and the body still assembles.
        for (int i = 1; i < fishIndex; i++) {
            if (bodies.get(i).growths().isEmpty()) continue;
            Grafting.Result g = Grafting.build(pool, bodies, new ThrallRecipe(0, List.of(new ThrallRecipe.Graft(Grafting.GROWTH, i))), 2);
            if (g.refused().isEmpty()) {
                assertEquals(bodies.get(0).growths().size() + 1, g.body().growths().size());
                Set<String> sockets = new HashSet<>();
                for (BodyGenome.Growth gr : g.body().growths()) assertTrue(sockets.add(gr.segment() + "/" + gr.socket()), "two growths on one socket");
                assertNotNull(BodyAssembly.assemble(pool, g.body()));
            }
        }
        // "The newest" when no base is chosen.
        assertEquals(bodies.get(fishIndex).plan(), Grafting.build(pool, bodies, ThrallRecipe.NONE, 0).body().plan());
    }

    @Test
    void thrallNumbers() {
        ThrallSpec s = new ThrallSpec(2, 0.5, 40, 0.3, 3, 1, "", 0);
        Remains zombie = creature("minecraft:zombie", 20, 1.95, 1);
        assertEquals(10, s.health(zombie, 1, 1.0), 1e-9);
        assertEquals(2, s.attack(zombie, 1, 1.0), 1e-9);
        assertTrue(s.health(zombie, 11, 1.0) > s.health(zombie, 1, 1.0));
        Remains wither = creature("minecraft:wither", 600, 3.5, 2);
        assertEquals(ThrallSpec.MAX_HEALTH, s.health(wither, 20, 1.15), 1e-9);
        assertEquals(ThrallSpec.MAX_POWER, new ThrallSpec(1, 3, 1, 1, 0, 0, null, 0).power(), 1e-9);
    }

    @Test
    void theRosterCrumblesTheOldestAndTheExpired() {
        ThrallRoster r = new ThrallRoster();
        assertTrue(r.admit("a", 0, 2).isEmpty());
        assertTrue(r.admit("b", 10, 2).isEmpty());
        assertEquals(List.of("a"), r.admit("c", 20, 2));
        assertEquals("b", r.oldest());
        assertEquals(List.of("b"), r.expire(110, 100));
        assertEquals(1, r.size());
        assertTrue(r.remove("c"));
        assertNull(r.oldest());
    }

    @Test
    void joinedRoomsShareOneWallAndItOpensBetweenThem() {
        RealmSpec s = spec(9, 6, 7, RealmSpec.TENT);
        Set<String> wall = keys(RealmLayout.membrane(s));
        List<int[]> seam = RealmLayout.seam(s);
        assertEquals((s.height() - 1) * s.depth(), seam.size());
        for (int[] o : seam) {
            assertTrue(wall.contains(o[0] + "," + o[1] + "," + o[2]), "the seam is part of this room's wall");
            // ...and of the next room's west wall, one stride east.
            int x = o[0] - RealmGrid.stride(s);
            assertTrue(wall.contains(x + "," + o[1] + "," + o[2]), "and of the next room's");
            assertTrue(o[1] >= 0, "the floor seam stays, so nothing falls through");
        }
        int[] a0 = RealmGrid.anchor(5, 0, s), a2 = RealmGrid.anchor(5, 2, s);
        assertArrayEquals(RealmGrid.anchor(5), a0);
        assertEquals(2 * RealmGrid.stride(s), a2[0] - a0[0]);
        assertEquals(2, RealmGrid.slotAt(5, s, a2[0] + s.halfWidth()));
        assertTrue(RealmGrid.inside(5, 2, s, a2[0], a2[1], a2[2]));
        // Every room fits in its cell, even the widest.
        RealmSpec wide = spec(25, 16, 25, RealmSpec.BOX);
        int last = RealmGrid.maxSlots(wide) - 1;
        int east = RealmGrid.anchor(0, last, wide)[0] + wide.halfWidth() + 1;
        assertEquals(0, RealmGrid.cellAt(east, RealmGrid.anchor(0)[2]));
        assertTrue(RealmGrid.maxSlots(wide) >= 4);
    }

    @Test
    void foldsRegrowByDefaultButOldOnesStillReturn() {
        RealmSpec old = spec(7, 5, 7, RealmSpec.TENT);
        assertTrue(old.returns(), "a realm saved before regrowth goes back on unfold");
        com.jams.relicforge.core.rite.Rite r = com.jams.relicforge.core.rite.Rite.of("pocket_realm", "cast", "width", 7);
        RealmSpec fresh = RealmSpec.of(r);
        assertTrue(fresh.regrows());
        assertFalse(fresh.returns());
        assertTrue(fresh.goesBack(), "a regrown room still goes back where it came from on unfold (rf237)");
        assertFalse(fresh.joined());
        RealmSpec copy = RealmSpec.of(com.jams.relicforge.core.rite.Rite.of("pocket_realm", "cast", "capture", "copy"));
        assertFalse(copy.regrows(), "a copy took nothing, so nothing regrows");
        assertFalse(copy.goesBack(), "a copy just closes its pocket");
        assertFalse(RealmSpec.of(com.jams.relicforge.core.rite.Rite.of("pocket_realm", "cast", "regrow", 0)).regrows());
    }

    @Test
    void placedBlocksAreRememberedPerChunkAndSurviveASave() {
        var idx = new com.jams.relicforge.core.realm.PlacedIndex();
        assertTrue(idx.add(5, 64, -3));
        assertFalse(idx.add(5, 64, -3), "marking twice changes nothing");
        idx.add(-30000000 + 1, -64, 29999999);
        idx.add(17, 319, 17);
        assertTrue(idx.contains(5, 64, -3));
        assertFalse(idx.contains(5, 65, -3));
        var copy = new com.jams.relicforge.core.realm.PlacedIndex();
        for (long[] chunk : idx.export().values()) copy.load(chunk);
        assertEquals(3, copy.size());
        assertTrue(copy.contains(-30000000 + 1, -64, 29999999));
        assertTrue(copy.contains(17, 319, 17));
        assertTrue(copy.remove(5, 64, -3));
        assertFalse(copy.contains(5, 64, -3));
        assertEquals(2, copy.size());
    }

    @Test
    void aChunkSettlesOnceEnoughOfItsBlocksArePlayers() {
        var idx = new com.jams.relicforge.core.realm.PlacedIndex();
        long here = com.jams.relicforge.core.realm.PlacedIndex.chunkOf(5, -3);
        int at = com.jams.relicforge.core.realm.PlacedIndex.SETTLED_AT;
        for (int i = 0; i < at - 1; i++) idx.add(i, 70, -3);
        idx.add(40, 70, -3); // the next chunk over doesn't count
        assertEquals(at - 1, idx.count(here));
        assertFalse(idx.settles(here), "a few torches don't settle a chunk");
        idx.add(0, 71, -3);
        assertTrue(idx.settles(here));
        idx.unloadChunk(here);
        assertEquals(0, idx.count(here), "an unloaded chunk's count isn't known here");
    }

    @Test
    void placedMarksGoWithTheirChunkAndAnAwayChunkCountsAsBuilt() {
        var idx = new com.jams.relicforge.core.realm.PlacedIndex();
        long here = com.jams.relicforge.core.realm.PlacedIndex.chunkOf(5, -3);
        // Many marks in one chunk, then most taken away again: the set grows and shrinks without losing any.
        for (int y = -64; y < 300; y++) for (int i = 0; i < 4; i++) idx.add(i, y, -3);
        for (int y = -64; y < 300; y += 2) for (int i = 0; i < 4; i++) assertTrue(idx.remove(i, y, -3));
        for (int y = -64; y < 300; y++) assertEquals(y % 2 != 0, idx.contains(2, y, -3), "y " + y);
        assertEquals(4 * 182, idx.size());
        assertEquals(-63, com.jams.relicforge.core.realm.PlacedIndex.unpackY(com.jams.relicforge.core.realm.PlacedIndex.pack(3, -63, -3)));

        long[] saved = idx.chunk(here);
        assertEquals(4 * 182, saved.length);
        idx.unloadChunk(here);
        assertEquals(0, idx.size(), "an unloaded chunk's marks aren't held");
        assertTrue(idx.contains(9, 100, -10), "but anywhere in it reads as built");
        assertTrue(idx.anyIn(0, -16, 15, -1));
        assertFalse(idx.anyIn(16, -16, 31, -1), "its neighbour is still clear");
        assertArrayEquals(new long[]{here}, idx.built());

        idx.loadChunk(here, saved);
        assertFalse(idx.contains(9, 100, -10));
        assertTrue(idx.contains(1, 1, -3));
        assertEquals(1, idx.builtChunks());

        // Marks whose block has gone are let go at save.
        int gone = idx.prune(here, p -> com.jams.relicforge.core.realm.PlacedIndex.unpackX(p) != 0);
        assertEquals(182, gone);
        assertFalse(idx.contains(0, 1, -3));
        assertEquals(3 * 182, idx.size());

        // A restart: only the list of built chunks comes back until each chunk loads.
        var after = new com.jams.relicforge.core.realm.PlacedIndex();
        after.away(idx.built());
        assertTrue(after.contains(15, 0, -16));
        after.arrived(here);
        assertFalse(after.contains(15, 0, -16), "a chunk that loads with no marks is clear");
    }
}
