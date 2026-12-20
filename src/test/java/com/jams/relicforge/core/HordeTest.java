package com.jams.relicforge.core;

import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.core.horde.FlowField;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.HordeDirector;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.core.horde.NavWorld;
import com.jams.relicforge.core.horde.VoxelTerrain;
import com.jams.relicforge.core.horde.WallBreaker;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The horde core (brief B): nav links, the flow field, liquid crowd behaviour, piling, tiers and the wire. */
class HordeTest {

    /** Flat ground: stands at y=64. */
    static VoxelTerrain ground(int sx, int sz) {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, sx, 20, sz);
        t.fill(0, 60, 0, sx - 1, 63, sz - 1, true);
        return t;
    }

    static NavWorld nav(VoxelTerrain t) {
        NavWorld n = new NavWorld(t);
        for (int cx = 0; cx * 16 < t.sx; cx++)
            for (int cz = 0; cz * 16 < t.sz; cz++) n.build(cx, cz);
        return n;
    }

    static final int EAST = 0, SOUTHEAST = 1;

    @Test
    void standsAndLinks() {
        VoxelTerrain t = ground(32, 32);
        t.set(5, 64, 5, true);                     // a step of one
        t.fill(10, 64, 5, 10, 67, 5, true);        // a 4-high pillar (climb only)
        t.fill(20, 64, 4, 21, 64, 6, true);        // ledge to drop from
        NavWorld n = nav(t);
        int a = n.find(4, 64, 5);
        assertTrue(a >= 0);
        assertEquals(1, n.linkDy(a, EAST), "one block is a step");
        assertEquals(4, n.linkDy(n.find(9, 64, 5), EAST), "a pillar is a climb");
        assertEquals(-1, n.linkDy(n.find(21, 65, 5), EAST), "a drop off the ledge");
        assertEquals(n.find(22, 64, 5), n.link(n.find(21, 65, 5), EAST));
        // Head room: a block over the step stops it.
        t.set(4, 66, 5, true);
        n.blockChanged(4, 66, 5);
        n.rebuildDirty(10);
        assertEquals(Integer.MIN_VALUE, n.linkDy(n.find(4, 64, 5), EAST));
    }

    /** Spark 2026-12-17: edits that change nothing the nav reads rebuild nothing; real ones match a fresh build. */
    @Test
    void onlyRealEditsRebuild() {
        VoxelTerrain t = ground(48, 32);
        NavWorld n = nav(t);
        long built = n.rebuilds;
        n.blockChanged(8, 64, 8, false);            // air stays air (a leaf, a fluid level)
        n.blockChanged(8, 63, 8, true);             // ground stays ground
        n.blockChanged(8, 200, 8, true);            // far over the band
        assertEquals(0, n.dirtyCount());
        // A wall on a chunk border: both chunks rebuild, and the neighbour reads the new block from the snapshot.
        t.fill(15, 64, 4, 15, 65, 4, true);
        n.blockChanged(15, 64, 4, true);
        n.blockChanged(15, 65, 4, true);
        assertEquals(2, n.dirtyCount());
        n.rebuildDirty(10);
        assertEquals(built + 2, n.rebuilds);
        NavWorld fresh = nav(t);
        assertEquals(fresh.nodeCount(), n.nodeCount());
        for (int x = 0; x < 48; x++)
            for (int z = 0; z < 32; z++) {
                int a = n.find(x, 64, z), b = fresh.find(x, 64, z);
                assertEquals(b >= 0, a >= 0, "stand at " + x + "," + z);
                if (a < 0) continue;
                for (int d = 0; d < 8; d++) assertEquals(fresh.linkDy(b, d), n.linkDy(a, d), "link " + d + " at " + x + "," + z);
            }
        assertEquals(2, n.linkDy(n.find(16, 64, 4), 4), "from the next chunk the new wall is a climb");
        // The same edit again changes nothing.
        n.blockChanged(15, 64, 4, true);
        assertEquals(0, n.dirtyCount());
    }

    @Test
    void diagonalsNeverCutCorners() {
        VoxelTerrain t = ground(16, 16);
        t.fill(6, 64, 5, 6, 65, 5, true); // a post beside the diagonal
        NavWorld n = nav(t);
        assertEquals(Integer.MIN_VALUE, n.linkDy(n.find(5, 64, 4), SOUTHEAST), "post on the east side");
        assertEquals(0, n.linkDy(n.find(8, 64, 8), SOUTHEAST));
    }

    @Test
    void fieldIsShortestWalkAndRespectsOneWayDrops() {
        VoxelTerrain t = ground(48, 16);
        NavWorld n = nav(t);
        FlowField f = new FlowField(n);
        f.buildNow(new int[]{n.find(2, 64, 8)}, new int[]{0}, 1, 5000);
        // 10 blocks east along open ground (edge-free row): 10 orthogonal steps.
        assertEquals(100, f.dist(n.find(12, 64, 8)));
        // A plateau 7 high (beyond any pile): an agent on top reaches a player below by dropping off...
        VoxelTerrain t2 = ground(48, 16);
        t2.fill(20, 64, 0, 47, 70, 15, true); // plateau, stands at y=71
        NavWorld n2 = nav(t2);
        FlowField f2 = new FlowField(n2);
        f2.buildNow(new int[]{n2.find(5, 64, 8)}, new int[]{0}, 1, 5000);
        int down = f2.dist(n2.find(30, 71, 8));
        assertTrue(down > 250 && down < 300, "drop then walk: " + down);
        // ...but nobody below can reach a player standing up there.
        FlowField f3 = new FlowField(n2);
        f3.buildNow(new int[]{n2.find(30, 71, 8)}, new int[]{0}, 1, 5000);
        assertEquals(Integer.MAX_VALUE, f3.dist(n2.find(5, 64, 8)), "can't climb 7 to reach the target");
    }

    static HordeDirector director(VoxelTerrain t, HordeTuning tune, List<float[]> ents) {
        return new HordeDirector(t, tune, new HordeDirector.Host() {
            public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
                if (ents == null) return false;
                ents.add(new float[]{x, y, z, hp});
                return true;
            }
            public int elitesNear(int player) { return ents == null ? 0 : ents.size(); }
            public int elites() { return ents == null ? 0 : ents.size(); }
            public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
        }, 1);
    }

    static void fill(HordeDirector d, Random r, int x0, int z0, int x1, int z1, int n) {
        int made = 0;
        for (int tries = 0; made < n && tries < n * 30; tries++) {
            int x = x0 + r.nextInt(x1 - x0 + 1), z = z0 + r.nextInt(z1 - z0 + 1);
            if (d.horde.add(x + r.nextFloat(), 64, z + r.nextFloat(), r.nextLong(), 20) >= 0) made++;
        }
        assertEquals(n, made);
    }

    @Test
    void crowdPoursThroughADoorToThePlayer() {
        VoxelTerrain t = ground(64, 48);
        // Room with one 2-wide door east.
        t.fill(4, 64, 8, 27, 67, 8, true);
        t.fill(4, 64, 39, 27, 67, 39, true);
        t.fill(4, 64, 8, 4, 67, 39, true);
        t.fill(27, 64, 8, 27, 67, 39, true);
        t.fill(27, 64, 22, 27, 67, 23, false);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = director(t, tune, null);
        d.setPlayers(new double[]{56.5, 64, 22.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        fill(d, new Random(1), 6, 10, 25, 37, 200);
        for (int i = 0; i < 500; i++) d.tick(1);
        int out = 0, near = 0;
        for (int i = 0; i < d.horde.size(); i++) {
            if (d.horde.x(i) > 28) out++;
            if (Math.hypot(d.horde.x(i) - 56.5, d.horde.z(i) - 22.5) < 10) near++;
            assertTrue(t.top((int) Math.floor(d.horde.x(i)), (int) Math.floor(d.horde.z(i))) == 63
                    || d.horde.y(i) >= 64, "nobody inside a wall");
        }
        assertTrue(out > 120, "most of the room poured out: " + out);
        assertTrue(near > 50, "a crowd round the player: " + near);
    }

    @Test
    void aBigCrowdPilesOverAWallASmallOneCannot() {
        for (int crowd : new int[]{12, 450}) {
            VoxelTerrain t = ground(80, 36);
            t.fill(0, 64, 0, 79, 72, 0, true);
            t.fill(0, 64, 35, 79, 72, 35, true);
            t.fill(48, 64, 1, 49, 68, 34, true); // 5 high
            HordeDirector d = director(t, new HordeTuning(), null);
            d.setPlayers(new double[]{72.5, 64, 18.5}, 1);
            for (int i = 0; i < 60; i++) d.tick(1);
            fill(d, new Random(2), 2, 2, 30, 33, crowd);
            float maxPile = 0;
            for (int i = 0; i < 900; i++) {
                d.tick(1);
                for (int z = 1; z < 35; z++) maxPile = Math.max(maxPile, d.horde.pileAt(47, 64, z));
            }
            int over = 0;
            for (int i = 0; i < d.horde.size(); i++) if (d.horde.x(i) > 50) over++;
            if (crowd < 20) {
                assertEquals(0, over, "a dozen can't heap 5 blocks");
            } else {
                assertTrue(maxPile >= 4, "pile reached the top: " + maxPile);
                assertTrue(over > 100, "the crowd poured over: " + over);
            }
        }
    }

    @Test
    void aBigCrowdOnOpenGroundSpreadsInsteadOfDoming() {
        // Jams's yard, 2026-12-15: 925 round one player on flat ground heaped into a dome over them.
        VoxelTerrain t = ground(96, 96);
        HordeDirector d = director(t, new HordeTuning(), null);
        d.setPlayers(new double[]{48.5, 64, 48.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        Random r = new Random(5);
        fill(d, r, 2, 2, 93, 12, 450);
        fill(d, r, 2, 83, 93, 93, 450);
        float maxY = 0;
        for (int i = 0; i < 900; i++) {
            d.tick(1);
            if (i > 300) for (int k = 0; k < d.horde.size(); k++) maxY = Math.max(maxY, d.horde.y(k));
        }
        int near = 0;
        for (int k = 0; k < d.horde.size(); k++)
            if (Math.hypot(d.horde.x(k) - 48.5, d.horde.z(k) - 48.5) < 20) near++;
        assertTrue(near > 400, "the crowd closed in: " + near);
        assertTrue(maxY <= 64 + 1.05, "no body stands more than a body high on open ground: " + maxY);
    }

    static void cityOver(HordeDirector d, int sx, int sz) {
        for (int cx = 0; cx * CityField.CELL < sx; cx++)
            for (int cz = 0; cz * CityField.CELL < sz; cz++) d.city.addCell(cx, cz, 0.5f);
    }

    @Test
    void aShotSendsACalmCrowdToLookNotToYou() {
        VoxelTerrain t = ground(128, 48);
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, 128, 48);
        d.setCalm(true);
        d.setPlayers(new double[]{110.5, 64, 24.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        fill(d, new Random(7), 20, 4, 40, 44, 120);
        for (int i = 0; i < 400; i++) d.tick(1);
        int near = 0;
        for (int k = 0; k < d.horde.size(); k++) if (d.horde.x(k) > 90) near++;
        assertEquals(0, near, "night wanderers 70 blocks off never noticed the player");
        // A gunshot among them: they go to where it was, and search there; nobody knows where the player is (N1).
        d.noise(30, 64, 24, 64, 1f, 60);
        int alerted = 0;
        for (int k = 0; k < d.horde.size(); k++) if (d.horde.state(k) == Horde.ALERT) alerted++;
        assertTrue(alerted > 100, "the shot reached them: " + alerted);
        for (int i = 0; i < 300; i++) d.tick(1);
        int there = 0, hunting = 0;
        for (int k = 0; k < d.horde.size(); k++) {
            if (Math.hypot(d.horde.x(k) - 30, d.horde.z(k) - 24) < 12) there++;
            if (d.horde.state(k) == Horde.CHASE) hunting++;
        }
        assertEquals(0, hunting, "a sound is not a sighting");
        assertTrue(there > 60, "they gathered where the shot was: " + there);
        for (int i = 0; i < 1500; i++) d.tick(1);
        int still = 0;
        for (int k = 0; k < d.horde.size(); k++) if (d.horde.state(k) == Horde.ALERT) still++;
        assertEquals(0, still, "after searching they settle");
    }

    @Test
    void aCallBringsAHuntingPackOutOfTheCityCount() {
        VoxelTerrain t = ground(192, 192);
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, 192, 192);
        for (int i = 0; i < d.city.cells(); i++) d.city.add(d.city.keyOf(i), 40);
        d.setCalm(true);
        d.setPlayers(new double[]{96.5, 64, 96.5}, 1);
        for (int i = 0; i < 80; i++) d.tick(0);
        long before = d.population(0);
        int idle = d.horde.size();
        int answered = d.call(150, 64, 96, idle + 30);
        assertEquals(idle + 30, answered, "woke the idle, brought the rest out of the count");
        int hunting = 0;
        for (int k = 0; k < d.horde.size(); k++) if (d.horde.state(k) == Horde.CHASE) hunting++;
        assertEquals(answered, hunting, "every body answering a call hunts, and only those");
        for (int k = idle; k < d.horde.size(); k++)
            assertTrue(Math.hypot(d.horde.x(k) - 96.5, d.horde.z(k) - 96.5) >= new HordeTuning().appearMinDist - 1,
                    "called bodies appear out of sight");
        assertEquals(before, d.population(0), "a call moves bodies out of the count, it makes none");
    }

    @Test
    void aCallFromFarMarchesInAndStepsOutAsAgents() {
        VoxelTerrain t = ground(448, 64);
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, 448, 64);
        for (int i = 0; i < d.city.cells(); i++)
            if (CityField.cellX(d.city.keyOf(i)) >= 5) d.city.add(d.city.keyOf(i), 15);
        d.setCalm(true);
        d.setPlayers(new double[]{20.5, 64, 32.5}, 1);
        for (int i = 0; i < 80; i++) d.tick(1);
        long before = d.population(0);
        assertEquals(0, d.horde.size(), "nobody near to begin with");
        int answered = d.call(40, 64, 32, 50, true);
        assertEquals(50, answered, "the far city answered");
        assertEquals(50, d.marching(), "all of it on the march, from cells past the flow tier");
        for (var m : d.marches()) assertTrue(m.x > 20.5 + d.tune.flowRadius, "marches start out of the flow tier");
        assertEquals(before, d.population(0));
        int maxAgents = 0;
        for (int i = 0; i < 2400 && d.marching() > 0; i++) {
            d.tick(1);
            assertEquals(before, d.population(0), "a march makes and loses nobody");
            maxAgents = Math.max(maxAgents, d.horde.size());
        }
        assertEquals(0, d.marching(), "every march arrived");
        assertTrue(maxAgents >= 40, "they stepped out as agents near the player: " + maxAgents);
        for (int k = 0; k < d.horde.size(); k++)
            assertTrue(Math.hypot(d.horde.x(k) - 20.5, d.horde.z(k) - 32.5) <= d.tune.foldRadius);
    }

    @Test
    void aFarFigureStepsOutAsAWalkingBodyOnItsOwnSpot() {
        VoxelTerrain t = ground(192, 64);
        HordeDirector d = new HordeDirector(t, new HordeTuning(), new HordeDirector.Host() {
            public boolean promote(float x, float y, float z, long seed, float hp, int player) { return false; }
            public int entitiesNear(int player) { return 0; }
            public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
            public boolean unseen(int x, int y, int z) { return false; }   // the player sees everywhere
            public int groundAt(int x, int z) { return x >= 0 && z >= 0 && x < t.sx && z < t.sz ? 64 : com.jams.relicforge.core.horde.FarFigures.UNLOADED; }
        }, 1);
        cityOver(d, 192, 64);
        long k = CityField.key(2, 0);
        d.city.add(k, 10);
        // Within figureView (48) of the cell's middle, so the cell hands over (lead ruling 2026-12-20).
        d.setPlayers(new double[]{40.5, 64, 32.5}, 1);
        boolean[] whole = {true};
        int[] spots = com.jams.relicforge.core.horde.FarFigures.spots(k, (x, z, top) -> 64 <= top ? 64 : com.jams.relicforge.core.horde.FarFigures.NO_STAND, whole);
        java.util.List<double[]> figs = new java.util.ArrayList<>();
        for (int i = 0; i < com.jams.relicforge.core.horde.FarFigures.shown(10, true); i++) figs.add(com.jams.relicforge.core.horde.FarFigures.place(k, i, spots, true, 5000));
        for (int i = 0; i < 20; i++) { d.setTime(5000); d.tick(1); }
        assertEquals(10, d.horde.size(), "every figure became a walking body, though every stand is in view");
        int onSpot = 0;
        for (int a = 0; a < d.horde.size(); a++)
            for (double[] f : figs)
                if (Math.hypot(d.horde.x(a) - f[0], d.horde.z(a) - f[2]) < 2.5) { onSpot++; break; }
        assertTrue(onSpot >= 9, "on the spots the far figures stood: " + onSpot);
    }

    @Test
    void aFigureYouWalkUpToStepsOutEvenWithTheCrowdFull() {
        for (boolean night : new boolean[]{true, false}) {
            VoxelTerrain t = ground(256, 64);
            HordeTuning tune = new HordeTuning();
            tune.localCap = 6;
            HordeDirector d = new HordeDirector(t, tune, new HordeDirector.Host() {
                public boolean promote(float x, float y, float z, long seed, float hp, int player) { return false; }
                public int entitiesNear(int player) { return 0; }
                public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
                public int groundAt(int x, int z) { return x >= 0 && z >= 0 && x < t.sx && z < t.sz ? 64 : com.jams.relicforge.core.horde.FarFigures.UNLOADED; }
            }, 1);
            cityOver(d, 256, 64);
            d.setPlayers(new double[]{8.5, 64, 32.5}, 1);
            for (int i = 0; i < 40; i++) { d.setTime(5000); d.tick(night ? 1 : 0); }
            // The crowd round the player is full, all of it far off.
            for (int k = 0; k < 6; k++) d.horde.add(110.5f + k, 64, 30.5f, k, 20);
            long cell = CityField.key(1, 0);
            d.city.add(cell, 30);
            int shownBefore = com.jams.relicforge.core.horde.FarFigures.shown(30, night);
            long before = d.population(0);
            for (int i = 0; i < 10; i++) { d.setTime(5000); d.tick(night ? 1 : 0); }
            int shownAfter = com.jams.relicforge.core.horde.FarFigures.shown(d.city.count(cell), night);
            assertTrue(shownAfter < shownBefore, (night ? "night" : "day") + ": figures within reach stepped out: " + shownBefore + " -> " + shownAfter);
            assertTrue(d.figureEvictions > 0, "far idle bodies folded back to make room");
            assertEquals(before, d.population(0));
        }
    }

    /** Lead ruling 2026-12-20: figures a player looks at step out from figureView (48); behind, they stay figures past 16. */
    @Test
    void figuresInViewStepOutFartherThanThoseBehind() {
        VoxelTerrain t = ground(256, 96);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = new HordeDirector(t, tune, new HordeDirector.Host() {
            public boolean promote(float x, float y, float z, long seed, float hp, int player) { return false; }
            public int entitiesNear(int player) { return 0; }
            public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
            public int groundAt(int x, int z) { return x >= 0 && z >= 0 && x < t.sx && z < t.sz ? 64 : com.jams.relicforge.core.horde.FarFigures.UNLOADED; }
        }, 1);
        cityOver(d, 256, 96);
        d.setCalm(true);
        long ahead = CityField.key(5, 1), behind = CityField.key(2, 1);   // x 160-191 and 64-95; the player at x 128 looks +x
        d.setPlayers(new double[]{128.5, 64, 48.5}, 1);
        d.setLook(0, 1, 0);
        for (int i = 0; i < 40; i++) { d.setTime(5000); d.tick(1); d.setLook(0, 1, 0); }
        d.city.add(ahead, 12);
        d.city.add(behind, 12);
        int a0 = d.city.count(ahead), b0 = d.city.count(behind);
        for (int i = 0; i < 40; i++) { d.setPlayers(new double[]{128.5, 64, 48.5}, 1); d.setLook(0, 1, 0); d.setTime(5000); d.tick(1); }
        assertTrue(d.city.count(ahead) < a0, "figures in view within 48 stepped out: " + a0 + " -> " + d.city.count(ahead));
        assertEquals(b0, d.city.count(behind), "figures behind the player stay figures");
        // Those bodies are idle like the figures were: none hunts.
        for (int i = 0; i < d.horde.size(); i++) assertNotEquals(Horde.CHASE, d.horde.state(i));
    }

    /** The hunting share stays where the old walking cap held it: past huntCap a body that would start hunting doesn't. */
    @Test
    void noMoreHuntThanTheCap() {
        VoxelTerrain t = ground(64, 64);
        NavWorld n = nav(t);
        HordeTuning tune = new HordeTuning();
        Horde h = new Horde(n, new FlowField(n), tune);
        for (int k = 0; k < 40; k++) h.add(10.5f + k % 20, 64, 10.5f + k / 20, k, 20);
        h.setHuntCap(15);
        h.tick();
        assertEquals(15, h.wake(20, 64, 11, 30));
        h.tick();
        assertEquals(15, h.hunting());
    }

    /** The street height the server and client read (R1), over a voxel box. */
    static int street(VoxelTerrain t, int x, int z) {
        return street(t, x, z, Integer.MAX_VALUE);
    }

    static int street(VoxelTerrain t, int x, int z, int top) {
        if (x < 0 || z < 0 || x >= t.sx || z >= t.sz) return com.jams.relicforge.core.horde.FarFigures.UNLOADED;
        return com.jams.relicforge.core.horde.FarFigures.street(x, z, t.top(x, z) + 1, t.minY(), t.maxY(), top,
                (bx, by, bz) -> t.solid(bx, by, bz) ? com.jams.relicforge.core.horde.FarFigures.Blocks.SOLID
                        : com.jams.relicforge.core.horde.FarFigures.Blocks.AIR);
    }

    @Test
    void figuresUnderACanopyStandOnTheStreetUnderIt() {
        // A cell's street at 64 (ground 60..63); a deck 7 blocks up (y 70) over half of it, as Jams's arcade.
        VoxelTerrain t = new VoxelTerrain(0, 50, 0, 64, 60, 64);
        t.fill(0, 50, 0, 63, 63, 63, true);
        t.fill(0, 70, 0, 15, 70, 31, true);
        long cell = CityField.key(0, 0);
        boolean[] whole = {true};
        int[] spots = com.jams.relicforge.core.horde.FarFigures.spots(cell, (x, z, top) -> street(t, x, z, top), whole);
        assertTrue(whole[0]);
        int under = 0;
        for (int i = 0; i < spots.length; i += 3) {
            assertEquals(64, spots[i + 1], "a spot stands on the deck at " + spots[i] + "," + spots[i + 2]);
            if (spots[i] < 16) under++;
        }
        // Every sampled column is a spot: the ones under the deck too (they used to be dropped, or stood on the deck).
        assertEquals(64 * 3, spots.length);
        assertTrue(under > 0, "no spot under the deck");
    }

    @Test
    void streetHeightLooksPastAPlatformOverTheBand() {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, 64, 60, 64);
        t.fill(0, 60, 0, 63, 63, 63, true);
        t.fill(0, 110, 0, 31, 110, 63, true);   // a test yard's floor left in the sky
        // Within a band that reaches it, the platform is a stand; within the city's band (to 90) it is not: the street
        // under it is (48 rows down from the band's top at most).
        assertEquals(111, com.jams.relicforge.core.horde.FarFigures.street(5, 5, 111, 59, 119, (x, y, z) -> t.solid(x, y, z) ? 1 : 0));
        assertEquals(64, com.jams.relicforge.core.horde.FarFigures.street(5, 5, 111, 59, 90, (x, y, z) -> t.solid(x, y, z) ? 1 : 0));
        // Nothing to stand on under the band's top (open air to the bottom of the scan): no stand, no figure.
        assertEquals(com.jams.relicforge.core.horde.FarFigures.NO_STAND,
                com.jams.relicforge.core.horde.FarFigures.street(5, 5, 111, 0, 105, (x, y, z) -> y < 100 ? 0 : t.solid(x, y, z) ? 1 : 0));
        assertEquals(64, com.jams.relicforge.core.horde.FarFigures.street(5, 5, 111, 59, 80, (x, y, z) -> t.solid(x, y, z) ? 1 : 0));
        assertEquals(64, com.jams.relicforge.core.horde.FarFigures.street(40, 5, 64, 59, 90, (x, y, z) -> t.solid(x, y, z) ? 1 : 0));
        // Water over the street is no stand.
        assertEquals(com.jams.relicforge.core.horde.FarFigures.NO_STAND, com.jams.relicforge.core.horde.FarFigures.street(40, 5, 66, 59, 90,
                (x, y, z) -> t.solid(x, y, z) ? 1 : y < 66 ? com.jams.relicforge.core.horde.FarFigures.Blocks.WET : 0));
    }

    /**
     * R1 (Jams 2026-12-19: far figures vanish when walked up to): a player walks into a counted cell from 120 blocks.
     * Every figure the cell stops drawing while the player is still past 24 blocks of it (clients draw figures from 24
     * out) has a walking body within 1.5 blocks of where it stood. Night and day; by day with no roof in the cell for
     * the indoor sleepers; with the player's crowd full of bodies too near to fold back.
     */
    @Test
    void figuresYouWalkUpToBecomeBodiesWhereTheyStood() {
        for (int run = 0; run < 3; run++) {
            boolean night = run != 1, full = run == 2;
            VoxelTerrain t = ground(256, 64);
            HordeTuning tune = new HordeTuning();
            tune.localCap = full ? 20 : 300;
            HordeDirector d = new HordeDirector(t, tune, new HordeDirector.Host() {
                public boolean promote(float x, float y, float z, long seed, float hp, int player) { return false; }
                public int entitiesNear(int player) { return 0; }
                public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
                public int groundAt(int x, int z) { return street(t, x, z); }
                public boolean standOk(int x, int y, int z, boolean n) { return n; }   // open ground: no roof by day
                public int cellStamp(long k) { return 0x2A07; }   // the kind clients draw the cell's figures as
            }, 1);
            String tag = (night ? "night" : "day") + (full ? ", crowd full" : "");
            long cell = CityField.key(4, 1);   // x 128-159, z 32-63
            d.city.addCell(4, 1, 0);
            double px = 20.5;
            d.setPlayers(new double[]{px, 64, 40.5}, 1);
            long time = 5000;
            for (int i = 0; i < 40; i++) { d.setTime(time++); d.tick(night ? 1 : 0); }
            if (full) for (int k = 0; k < 20; k++) d.horde.add(18.5f + k % 5, 64, 34.5f + k / 5, k, 20);
            d.city.add(cell, 30);
            boolean[] whole = {true};
            int[] spots = com.jams.relicforge.core.horde.FarFigures.spots(cell, (x, z, top) -> street(t, x, z, top), whole);
            int checked = 0;
            for (int i = 0; i < 900 && px < 150; i++) {
                int before = com.jams.relicforge.core.horde.FarFigures.shown(d.city.count(cell), night);
                double[][] at = new double[before][];
                for (int f = 0; f < before; f++) at[f] = com.jams.relicforge.core.horde.FarFigures.place(cell, f, spots, night, time);
                px += 0.15;
                d.setPlayers(new double[]{px, 64, 40.5}, 1);
                d.setTime(time++);
                d.tick(night ? 1 : 0);
                int after = com.jams.relicforge.core.horde.FarFigures.shown(d.city.count(cell), night);
                for (int f = after; f < before; f++) {
                    double dist = Math.hypot(at[f][0] - px, at[f][2] - 40.5);
                    if (dist < 24) continue;   // clients no longer drew it
                    double best = 99;
                    for (int a = 0; a < d.horde.size(); a++)
                        best = Math.min(best, Math.hypot(d.horde.x(a) - at[f][0], d.horde.z(a) - at[f][2]));
                    assertTrue(best <= 1.5, tag + ": figure " + f + " " + (int) dist + " blocks off went with no body on its spot (nearest " + best + ")");
                    boolean drawnKind = false;
                    for (int ag = 0; ag < d.horde.size(); ag++)
                        if (Math.hypot(d.horde.x(ag) - at[f][0], d.horde.z(ag) - at[f][2]) <= 1.5
                                && d.horde.seed(ag) == (com.jams.relicforge.core.horde.FarFigures.rawSeed(com.jams.relicforge.core.horde.FarFigures.hash(cell, f)) | 0x2A07L << 48))
                            drawnKind = true;
                    assertTrue(drawnKind, tag + ": figure " + f + "'s body is the kind and dress it was drawn as");
                    checked++;
                }
            }
            assertTrue(checked >= (night ? 20 : 3), tag + ": figures stepped out " + checked);
        }
    }

    @Test
    void bodiesStandOnSlabTopsNotOverThem() {
        // R1 (Jams 2026-12-19): bodies walked a block over bottom slabs, hovering half a block in the air.
        VoxelTerrain t = ground(64, 16);
        for (int x = 20; x < 40; x++)
            for (int z = 0; z < 16; z++) t.setPartial(x, 64, z, x < 30 ? 8 : 1);   // slabs, then carpet-high blocks
        NavWorld nav = nav(t);
        int slab = nav.find(25, 65, 8), low = nav.find(35, 65, 8), ground = nav.find(10, 64, 8);
        assertTrue(slab >= 0 && low >= 0 && ground >= 0);
        assertEquals(64.5f, nav.footY(slab), 1e-6);
        assertEquals(64.0625f, nav.footY(low), 1e-6);
        assertEquals(64f, nav.footY(ground), 1e-6);
        assertEquals(1, nav.linkDy(nav.find(19, 64, 8), EAST), "onto the slabs is still a step of one on the graph");
        HordeDirector d = director(t, new HordeTuning(), null);
        d.setPlayers(new double[]{60.5, 64, 8.5}, 1);
        for (int i = 0; i < 40; i++) d.tick(1);
        int id = d.horde.add(5.5f, 64, 8.5f, 3L, 20);
        d.horde.setState(id, Horde.CHASE);
        boolean seenSlab = false, seenLow = false;
        for (int i = 0; i < 400; i++) {
            d.tick(1);
            int k = d.horde.index(id);
            float x = d.horde.x(k), y = d.horde.y(k);
            if (x > 21 && x < 29) { seenSlab = true; assertEquals(64.5f, y, 1 / 16f + 1e-4, "on a slab at x " + x); }
            if (x > 31 && x < 39) { seenLow = true; assertEquals(64.0625f, y, 1 / 16f + 1e-4, "on a low block at x " + x); }
            if (x > 42 && x < 55) assertEquals(64f, y, 1 / 16f + 1e-4, "back on the ground at x " + x);
        }
        assertTrue(seenSlab && seenLow, "the body crossed both");
    }

    @Test
    void aHeldHunterFallsBehind() {
        VoxelTerrain t = ground(96, 32);
        HordeDirector d = director(t, new HordeTuning(), null);
        d.setPlayers(new double[]{90.5, 64, 16.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        int a = d.horde.add(10.5f, 64, 10.5f, 1, 20), b = d.horde.add(10.5f, 64, 22.5f, 1, 20);
        d.horde.setState(a, Horde.CHASE);
        d.horde.setState(b, Horde.CHASE);
        for (int i = 0; i < 60; i++) { d.horde.hold(d.horde.index(a), 2); d.tick(1); }
        float xa = d.horde.x(d.horde.index(a)), xb = d.horde.x(d.horde.index(b));
        assertTrue(xb - xa > 2, "the held one is behind: " + xa + " vs " + xb);
    }

    @Test
    void aHuntGivesUpPastTheCitysReach() {
        VoxelTerrain t = ground(400, 32);
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, 64, 32); // the city ends at x 64; reach runs to about 214
        d.setCalm(true);
        d.setPlayers(new double[]{230.5, 64, 16.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        int far = d.horde.add(330.5f, 64, 16.5f, 1L, 20), close = d.horde.add(150.5f, 64, 16.5f, 2L, 20);
        assertTrue(far >= 0 && close >= 0);
        d.horde.setState(far, Horde.CHASE);
        d.horde.setState(close, Horde.CHASE);
        for (int i = 0; i < 20; i++) d.tick(1);
        assertEquals(Horde.LEASH, d.horde.state(d.horde.index(far)), "past the reach: gives up");
        assertNotEquals(Horde.LEASH, d.horde.state(d.horde.index(close)), "within the reach: still hunting");
    }

    @Test
    void cleanedCellsGrowBackTowardTheirBase() {
        CityField f = new CityField();
        f.addCell(0, 0, 0);
        f.addCell(1, 0, 0);
        f.setBase(CityField.key(0, 0), 40);
        f.setBase(CityField.key(1, 0), 40);
        int grown = 0;
        for (int i = 0; i < 100; i++) grown += f.regrow(0.01, k -> 1.0, k -> k == CityField.key(1, 0));
        assertEquals(40, f.count(CityField.key(0, 0)), "back to base, never past it");
        assertEquals(0, f.count(CityField.key(1, 0)), "a cell with a player near grows nothing");
        assertEquals(40, grown);
    }

    @Test
    void aFieldBuildSurvivesTheNavChangingUnderIt() {
        // Jams 2026-12-16 crash: a chunk rebuilt with more stands while a field build was part way through.
        VoxelTerrain t = ground(64, 64);
        NavWorld nav = nav(t);
        FlowField f = new FlowField(nav);
        int h = nav.nodeAt(32, 64, 32);
        f.start(new int[]{h}, new int[]{0}, 1, 1100);
        f.run(40);
        // A floor of stands over chunk (1,1): more nodes in that slot than the build's arrays were made for.
        t.fill(16, 67, 16, 31, 67, 31, true);
        nav.build(1, 1);
        // And a slot handed to another chunk part way too.
        nav.remove(3, 3);
        nav.build(3, 3);
        while (!f.run(64)) { }
        assertNotEquals(Integer.MAX_VALUE, f.dist(nav.nodeAt(40, 64, 40)));
        // The next build sees the whole changed nav.
        f.buildNow(new int[]{nav.nodeAt(32, 64, 32)}, new int[]{0}, 1, 1100);
        assertNotEquals(Integer.MAX_VALUE, f.dist(nav.nodeAt(20, 68, 20)), "the new floor is in the field");
    }

    @Test
    void aBodyWhoseGroundIsDroppedGoesBackIntoTheCount() {
        // Jams 2026-12-16: bodies zipping through walls. A chunk dropped from the nav had its slot handed to another
        // chunk, and a body still holding a node there walked that other chunk's links from where it stood.
        VoxelTerrain t = ground(96, 96);
        boolean[] dropped = {false};
        HordeDirector d = new HordeDirector(t, new HordeTuning(), new HordeDirector.Host() {
            public boolean promote(float x, float y, float z, long seed, float hp, int player) { return false; }
            public int entitiesNear(int player) { return 0; }
            public boolean navAllowed(int cx, int cz) {
                return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz && !(dropped[0] && cx == 1 && cz == 1);
            }
        }, 1);
        cityOver(d, 96, 96);
        d.setPlayers(new double[]{48.5, 64, 48.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        int agent = d.horde.add(20.5f, 64, 20.5f, 9L, 20);
        assertTrue(agent >= 0);
        long before = d.population(0);
        dropped[0] = true; // its chunk unloads
        for (int i = 0; i < 60; i++) d.tick(1);
        assertEquals(-1, d.horde.index(agent), "folded, not left standing on a dropped chunk");
        assertEquals(before, d.population(0));
    }

    @Test
    void tiersConservePopulation() {
        VoxelTerrain t = ground(256, 256);
        for (int bx = 0; bx < 8; bx++)
            for (int bz = 0; bz < 8; bz++) {
                int x0 = bx * 32 + 4, z0 = bz * 32 + 4;
                t.fill(x0, 64, z0, x0 + 20, 67, z0, true);
            }
        List<float[]> ents = new ArrayList<>();
        HordeTuning tune = new HordeTuning();
        tune.flowRadius = 64; tune.foldRadius = 80;
        HordeDirector d = director(t, tune, ents);
        for (int cx = 0; cx < 8; cx++)
            for (int cz = 0; cz < 8; cz++) { d.city.addCell(cx, cz, 0.5f); d.city.add(CityField.key(cx, cz), 40); }
        long pop = d.population(0);
        double[] p = {20, 64, 20};
        int kills = 0;
        for (int tk = 0; tk < 2000; tk++) {
            p[0] = 20 + tk * 0.1;
            p[2] = 20 + tk * 0.08;
            d.setPlayers(p, 1);
            d.tick(tk % 400 < 200 ? 1 : 0);
            for (int i = ents.size() - 1; i >= 0; i--) {
                float[] e = ents.get(i);
                if (Math.hypot(e[0] - p[0], e[2] - p[2]) > 32) { d.demote(e[0], e[1], e[2], 3, e[3]); ents.remove(i); }
            }
            if (tk % 50 == 0 && !ents.isEmpty()) { ents.remove(0); kills++; }
            if (tk == 1000 && d.horde.size() > 0) {
                int id = d.horde.id(0);
                assertTrue(d.horde.hurt(id, 1000));
                kills++;
                int[] dead = {0};
                d.horde.drainDeaths((x, y, z, s) -> dead[0]++);
                assertEquals(1, dead[0]);
            }
            assertEquals(pop - kills, d.population(ents.size()), "tick " + tk);
        }
        // The player goes far off (a crowd that kept up with them now stands behind): it folds back into the count.
        p[0] = 250; p[2] = 250;
        d.setPlayers(p, 1);
        for (int tk = 0; tk < 40; tk++) {
            d.tick(0);
            for (int i = ents.size() - 1; i >= 0; i--) {
                float[] e = ents.get(i);
                if (Math.hypot(e[0] - p[0], e[2] - p[2]) > 32) { d.demote(e[0], e[1], e[2], 3, e[3]); ents.remove(i); }
            }
            assertEquals(pop - kills, d.population(ents.size()));
        }
        assertTrue(d.promotedTotal > 0, "elites made: " + d.promotedTotal);
        assertTrue(d.materializedTotal > 0 && d.foldedTotal > 0, d.materializedTotal + " made, " + d.foldedTotal + " folded");
        assertTrue(ents.size() <= tune.eliteCap, "elites out: " + ents.size());
        d.foldAll();
        assertEquals(0, d.horde.size());
        assertEquals(pop - kills, d.population(ents.size()));
    }

    @Test
    void cityDriftConservesAndFollowsNoise() {
        CityField c = new CityField();
        for (int x = 0; x < 6; x++) for (int z = 0; z < 6; z++) { c.addCell(x, z, 0); c.add(CityField.key(x, z), 100); }
        Random r = new Random(4);
        for (int i = 0; i < 60; i++) {
            c.noise(5 * 32 + 16, 5 * 32 + 16, 160, 1f);
            c.drift(1, r);
        }
        assertEquals(3600, c.total());
        assertTrue(c.count(CityField.key(5, 5)) > c.count(CityField.key(0, 0)), "crowds drift toward noise");
        // Save and load.
        CityField d = new CityField();
        d.load(c.saveKeys(), c.saveCounts(), c.saveShelter());
        assertEquals(c.total(), d.total());
    }

    @Test
    void wireRoundTrip() {
        VoxelTerrain t = ground(64, 64);
        HordeDirector d = director(t, new HordeTuning(), null);
        d.setPlayers(new double[]{-1000, 64, -1000}, 1);
        for (int cx = 0; cx < 4; cx++) for (int cz = 0; cz < 4; cz++) d.nav.build(cx, cz);
        fill(d, new Random(5), 1, 1, 60, 60, 50);
        int[] ids = new int[50];
        for (int i = 0; i < 50; i++) ids[i] = d.horde.id(i);
        java.util.Arrays.sort(ids);
        HordeWire w = new HordeWire();
        w.write(30, -7, 1234, d.horde, ids, 50, id -> id % 2 == 0);
        HordeWire.Snapshot s = HordeWire.read(w.bytes());
        assertEquals(1234, s.tick);
        assertEquals(50, s.n);
        for (int k = 0; k < 50; k++) {
            int i = d.horde.index(s.id[k]);
            assertEquals(ids[k], s.id[k]);
            assertEquals(d.horde.x(i), s.x[k], 1 / 32f);
            assertEquals(d.horde.z(i), s.z[k], 1 / 32f);
            assertEquals(d.horde.y(i), s.y[k], 1 / 32f);
            assertEquals(s.id[k] % 2 != 0, s.hasSeed[k]);
            if (s.hasSeed[k]) assertEquals(d.horde.seed(i), s.seed[k]);
        }
        assertTrue(w.length() < 50 * 10 + 25 * 8 + 16, "about 9 bytes an agent: " + w.length());
    }

    @Test
    void shotsAndBlastsFindBodies() {
        VoxelTerrain t = ground(32, 32);
        HordeDirector d = director(t, new HordeTuning(), null);
        for (int cx = 0; cx < 2; cx++) for (int cz = 0; cz < 2; cz++) d.nav.build(cx, cz);
        int a = d.horde.add(10.5f, 64, 10.5f, 1, 20), b = d.horde.add(14.5f, 64, 10.5f, 2, 20);
        assertEquals(a, d.horde.raycast(2, 65.5, 10.5, 1, 0, 0, 40), "the nearer body takes the shot");
        assertEquals(-1, d.horde.raycast(2, 65.5, 20.5, 1, 0, 0, 40));
        assertEquals(2, d.horde.within(12.5, 64.5, 10.5, 2.5).length);
        assertFalse(d.horde.hurt(b, 5));
        assertTrue(d.horde.hurt(b, 15));
        assertEquals(1, d.horde.size());
    }

    @Test
    void wallsGiveWayUnderSteadyPushOnly() {
        WallBreaker w = new WallBreaker();
        int ticks = 0;
        while (!w.push(1, 64, 1, 9, 300)) { w.tick(); ticks++; }
        assertEquals(99, ticks, "9 pushing = 3 strain a tick");
        for (int i = 0; i < 40; i++) { assertFalse(w.push(2, 64, 2, 1, 300)); w.tick(); w.tick(); w.tick(); }
        assertTrue(w.strain(2, 64, 2) < 30, "one body now and then never breaks it");
    }

    @Test
    void navFollowsBlockEdits() {
        VoxelTerrain t = ground(32, 16);
        NavWorld n = nav(t);
        FlowField f = new FlowField(n);
        int target = n.find(28, 64, 8);
        f.buildNow(new int[]{target}, new int[]{0}, 1, 5000);
        assertTrue(f.dist(n.find(2, 64, 8)) < 300);
        // A player builds a full-height wall across the whole field: no way through, not even by piling.
        t.fill(16, 64, 0, 16, 75, 15, true);
        n.blockChanged(16, 64, 8);
        n.rebuildDirty(10);
        f.buildNow(new int[]{n.find(28, 64, 8)}, new int[]{0}, 1, 5000);
        assertEquals(Integer.MAX_VALUE, f.dist(n.find(2, 64, 8)));
        assertTrue(n.rebuilds > 2);
    }

    // --- idle life (I1-I6 A) ------------------------------------------------------------------------------------

    @Test
    void idleActivitiesComeFromTheSeedAndTheClock() {
        Random r = new Random(3);
        int[] night = new int[com.jams.relicforge.core.horde.IdleLife.COUNT], day = new int[night.length];
        for (int k = 0; k < 4000; k++) {
            long seed = r.nextLong(), time = r.nextInt(1_000_000);
            byte a = com.jams.relicforge.core.horde.IdleLife.activity(seed, time, true, 1);
            assertEquals(a, com.jams.relicforge.core.horde.IdleLife.activity(seed, time, true, 1), "same seed, same time, same activity");
            night[a]++;
            day[com.jams.relicforge.core.horde.IdleLife.activity(seed, time, false, 1)]++;
        }
        for (int k = 0; k < night.length; k++) assertTrue(night[k] > 80, "every activity shows up at night: " + java.util.Arrays.toString(night));
        assertEquals(0, day[com.jams.relicforge.core.horde.IdleLife.MILL], "no milling groups by day");
        assertTrue(day[com.jams.relicforge.core.horde.IdleLife.STAND] > night[com.jams.relicforge.core.horde.IdleLife.STAND] * 2,
                "by day most stand where they sleep");
        // One body changes what it does over a long stretch.
        java.util.Set<Byte> seen = new java.util.HashSet<>();
        for (long t = 0; t < 48_000; t += 600) seen.add(com.jams.relicforge.core.horde.IdleLife.activity(99, t, true, 1));
        assertTrue(seen.size() >= 3, "a body does different things through the night: " + seen);
    }

    @Test
    void aCalmCrowdLivesWithoutHuntingAndNeverSpins() {
        VoxelTerrain t = ground(128, 128);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = director(t, tune, null);
        cityOver(d, 128, 128);
        d.setCalm(true);
        d.setPlayers(new double[]{84.5, 64, 84.5}, 1);
        for (int i = 0; i < 40; i++) d.tick(1);
        fill(d, new Random(11), 8, 8, 50, 50, 120);
        java.util.Map<Integer, float[]> at = new java.util.HashMap<>();
        long time = 12_000;
        for (int i = 0; i < 600; i++) {
            java.util.Map<Integer, Float> face = new java.util.HashMap<>();
            for (int k = 0; k < d.horde.size(); k++) face.put(d.horde.id(k), d.horde.face(k));
            if (i == 100) for (int k = 0; k < d.horde.size(); k++) at.put(d.horde.id(k), new float[]{d.horde.x(k), d.horde.z(k)});
            d.setTime(time++);
            d.tick(1);
            for (int k = 0; k < d.horde.size(); k++) {
                Float was = face.get(d.horde.id(k));
                if (was == null) continue;
                double turn = Math.abs(Math.IEEEremainder(d.horde.face(k) - was, Math.PI * 2));
                assertTrue(turn <= tune.turnRate + 1e-4, "turned " + turn + " in a tick");
            }
        }
        assertTrue(d.horde.size() > 100, "few strayed far enough to fold: " + d.horde.size());
        int moved = 0, still = 0, hunting = 0;
        for (int k = 0; k < d.horde.size(); k++) {
            float[] p = at.get(d.horde.id(k));
            if (p == null) continue;
            double m = Math.hypot(d.horde.x(k) - p[0], d.horde.z(k) - p[1]);
            if (m > 3) moved++;
            if (m < 1) still++;
            if (d.horde.state(k) == Horde.CHASE) hunting++;
        }
        assertEquals(0, hunting, "nobody heard or saw the player");
        assertTrue(moved > 20, "some wander or mill: " + moved);
        assertTrue(still > 5, "some just stand: " + still);
    }

    @Test
    void aFaintSoundTurnsHeadsWithoutWakingThem() {
        VoxelTerrain t = ground(128, 64);
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, 128, 64);
        d.setCalm(true);
        d.setPlayers(new double[]{96.5, 64, 60.5}, 1);
        for (int i = 0; i < 40; i++) d.tick(0);
        fill(d, new Random(5), 10, 28, 16, 34, 30);
        for (int i = 0; i < 20; i++) d.tick(0);
        // A noise 30 blocks east, heard to 20: too far to wake them, near enough to turn heads.
        d.noise(43, 64, 31, 20, 0.5f, 40);
        for (int i = 0; i < 30; i++) d.tick(0);
        int facing = 0, hunting = 0;
        for (int k = 0; k < d.horde.size(); k++) {
            double want = Math.atan2(31 - d.horde.z(k), 43 - d.horde.x(k));
            if (Math.abs(Math.IEEEremainder(d.horde.face(k) - want, Math.PI * 2)) < 0.6) facing++;
            if (d.horde.state(k) == Horde.CHASE) hunting++;
        }
        assertEquals(0, hunting, "a faint sound wakes nobody");
        assertEquals(30, d.horde.size(), "nobody folded or added");
        assertTrue(facing > 20, "most turn toward it: " + facing);
    }

    // --- sneaking (N1-N9) ---------------------------------------------------------------------------------------

    @Test
    void aCrowdRoundAPlayerLeavesRoomBetweenBodies() {
        int[] within = new int[2];
        for (int v = 0; v < 2; v++) {
            VoxelTerrain t = ground(96, 96);
            HordeTuning tune = new HordeTuning();
            if (v == 0) tune.spaceRange = 0;
            HordeDirector d = director(t, tune, null);
            d.setPlayers(new double[]{48.5, 64, 48.5}, 1);
            for (int i = 0; i < 60; i++) d.tick(1);
            fill(d, new Random(3), 4, 4, 92, 20, 250);
            for (int i = 0; i < 500; i++) d.tick(1);
            for (int k = 0; k < d.horde.size(); k++)
                if (Math.hypot(d.horde.x(k) - 48.5, d.horde.z(k) - 48.5) <= 6) within[v]++;
        }
        assertTrue(within[1] < within[0] * 0.4, "spacing near the player thins the ring: " + within[0] + " -> " + within[1]);
    }

    static HordeDirector calmOne(VoxelTerrain t, int sx, int sz, double px, double pz) {
        HordeDirector d = director(t, new HordeTuning(), null);
        cityOver(d, sx, sz);
        d.setCalm(true);
        d.setPlayers(new double[]{px, 64, pz}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        return d;
    }

    @Test
    void aBodyThatSeesYouHuntsAfterABeatButNotIfYouCrouch() {
        for (boolean crouch : new boolean[]{false, true}) {
            VoxelTerrain t = ground(64, 32);
            HordeDirector d = calmOne(t, 64, 32, 40.5, 16.5);
            int id = d.horde.add(32.5f, 64, 16.5f, 0x0100_0000_0000_0001L, 20); // 8 blocks west, Turned
            d.horde.setFace(id, 0); // facing east, at the player
            int firstHunt = -1;
            for (int i = 0; i < 200 && firstHunt < 0; i++) {
                if (crouch) d.setSense(0, 0.5f, 1.5f);
                d.tick(1);
                int k = d.horde.index(id);
                if (d.horde.state(k) == Horde.CHASE) firstHunt = i;
                else d.horde.setFace(id, 0);
            }
            if (crouch) assertEquals(-1, firstHunt, "crouched at 8 blocks at night: out of its sight");
            else assertTrue(firstHunt >= 10 && firstHunt <= 60, "noticed after a beat, not at once: " + firstHunt);
        }
    }

    @Test
    void wallsMuffleANoise() {
        VoxelTerrain t = ground(96, 96);
        t.fill(40, 64, 4, 40, 70, 92, true); // a long wall: round it is far
        HordeDirector d = calmOne(t, 96, 96, 90.5, 90.5);
        int open = d.horde.add(30.5f, 64, 60.5f, 5L, 20);     // 10 blocks west of the noise, same side
        int behind = d.horde.add(50.5f, 64, 48.5f, 6L, 20);   // 10 blocks east, through the wall
        d.noise(30.5, 64, 50.5, 20, 1f, 40);
        assertEquals(Horde.ALERT, d.horde.state(d.horde.index(open)));
        assertNotEquals(Horde.ALERT, d.horde.state(d.horde.index(behind)), "the wall kept it from hearing");
    }

    @Test
    void aHuntLostOutOfSightTurnsIntoASearch() {
        VoxelTerrain t = ground(96, 64);
        t.fill(48, 64, 0, 48, 70, 54, true); // a wall with a way round at the south end
        HordeDirector d = calmOne(t, 96, 64, 60.5, 10.5);
        int id = d.horde.add(36.5f, 64, 10.5f, 7L, 20);
        d.horde.setState(id, Horde.CHASE);
        boolean searched = false;
        for (int i = 0; i < 500 && !searched; i++) {
            d.tick(0);
            int k = d.horde.index(id);
            searched = d.horde.state(k) == Horde.ALERT;
        }
        assertTrue(searched, "unseen behind the wall for a while, it went to search instead of homing in");
    }

    @Test
    void aDaySleeperOnlyHearsYouRunningClose() {
        VoxelTerrain t = ground(64, 32);
        HordeDirector d = calmOne(t, 64, 32, 34.5, 16.5);
        int id = d.horde.add(31.5f, 64, 16.5f, 8L, 20); // 3 blocks, by day
        for (int i = 0; i < 200; i++) d.tick(0);
        assertNotEquals(Horde.ALERT, d.horde.state(d.horde.index(id)), "walking past a sleeper by day");
        assertNotEquals(Horde.CHASE, d.horde.state(d.horde.index(id)));
        for (int i = 0; i < 200; i++) { d.setSense(0, 1.5f, 10f); d.tick(0); }
        byte st = d.horde.state(d.horde.index(id));
        assertTrue(st == Horde.ALERT || st == Horde.CHASE, "sprinting right by wakes it (to look, and then it sees you): " + st);
    }

    @Test
    void agentEventsKeepTheNewestWhenFull() {
        AgentEvents q = new AgentEvents(4);
        for (int k = 1; k <= 6; k++) q.add(k, AgentEvents.HIT, AgentEvents.LOST_LEG_R, k * 10);
        assertEquals(4, q.size());
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        q.drain((id, type, arg, tick) -> {
            ids.add(id);
            assertEquals(AgentEvents.HIT, type);
            assertEquals(AgentEvents.LOST_LEG_R, arg);
            assertEquals(id * 10, tick);
        });
        assertEquals(java.util.List.of(3, 4, 5, 6), ids);
        assertEquals(0, q.size());
        int a = AgentEvents.hit(AgentEvents.LOST_ARM_L, -7, 29, 3);
        assertEquals(AgentEvents.LOST_ARM_L, AgentEvents.hitLimb(a));
        assertEquals(-7, AgentEvents.hitX(a));
        assertEquals(29, AgentEvents.hitY(a));
        assertEquals(3, AgentEvents.hitZ(a));
    }
}
