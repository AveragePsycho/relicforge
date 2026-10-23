package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.backrooms.boss.LeviathanChain;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Abyss step 5: the Leviathan's body, the chain its links follow, and its lair, the Sump. */
class LeviathanTest {
    // --- the chain ------------------------------------------------------------------------------------------

    @Test
    void theChainKeepsItsGapsWhereverTheHeadGoes() {
        double[] gaps = LeviathanBody.gaps(20);
        LeviathanChain c = new LeviathanChain(gaps);
        c.lay(0, 100, 0, 1, 0, 0);
        for (int i = 1; i < c.size(); i++) assertEquals(100, c.y(i), 1e-9, "laid straight");
        java.util.Random r = new java.util.Random(3);
        double x = 0, y = 100, z = 0;
        for (int t = 0; t < 500; t++) {
            x += Math.cos(t * 0.05) * 0.9;
            y += Math.sin(t * 0.03) * 0.4;
            z += Math.sin(t * 0.05) * 0.9 + r.nextGaussian() * 0.1;
            c.follow(x, y, z);
            for (int i = 1; i < c.size(); i++) {
                double d = Math.sqrt(Math.pow(c.x(i) - c.x(i - 1), 2) + Math.pow(c.y(i) - c.y(i - 1), 2) + Math.pow(c.z(i) - c.z(i - 1), 2));
                assertEquals(gaps[i - 1], d, 1e-6);
            }
        }
        double[] saved = c.save();
        c.shift(0, 288, 0);
        assertEquals(saved[1] + 288, c.y(0), 1e-9);
        assertTrue(c.load(saved));
        assertEquals(saved[1], c.y(0), 1e-9);
    }

    @Test
    void itThinsTowardsItsTail() {
        assertEquals(1, LeviathanBody.girth(0, 20), 1e-9);
        assertEquals(LeviathanBody.TAPER, LeviathanBody.girth(19, 20), 1e-9);
        for (int i = 1; i < 20; i++) assertTrue(LeviathanBody.girth(i, 20) < LeviathanBody.girth(i - 1, 20));
        // Its head end is a good five blocks through; its whole length well over sixty.
        assertTrue(LeviathanBody.reach(0, 20) * 2 > 4);
        double len = 0;
        for (double g : LeviathanBody.gaps(LeviathanBody.MIN_LINKS)) len += g;
        assertTrue(len > 50, "only " + len + " blocks long");
    }

    // --- the body -------------------------------------------------------------------------------------------

    @Test
    void itsBodyRollsTheSameForASeedAndAssembles() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 1; seed <= 24; seed++) {
            BodyGenome g = LeviathanBody.roll(pool, seed);
            assertEquals(g.toJson(), LeviathanBody.roll(pool, seed).toJson());
            assertTrue(g.segments() >= LeviathanBody.MIN_LINKS && g.segments() <= LeviathanBody.MAX_LINKS);
            assertTrue(LeviathanBody.HEADS.contains(g.head()), g.head());
            assertTrue(g.fixtures().stream().anyMatch(f -> f.part().equals("exit_lure")), "no EXIT lure");
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            assertTrue(body.bones().stream().anyMatch(p -> p.cubes().stream().anyMatch(c -> c.textured()
                    && java.util.stream.Stream.of("north", "south", "west", "east").anyMatch(f -> String.valueOf(c.texOf(f)).contains("exit")))),
                    "the lure didn't fit on seed " + seed);
            LeviathanBody.Shape s = LeviathanBody.shape(body, g.segments());
            assertEquals(g.segments(), s.links());
            // Each link lies further back down the straight body than the one before.
            for (int i = 1; i < s.links(); i++) assertTrue(s.middle()[i][2] > s.middle()[i - 1][2], "link " + i + " on seed " + seed);
            assertTrue(s.headPx() > 0);
        }
    }

    @Test
    void itsHitboxesSwingWithTheLinksYouSee() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = LeviathanBody.roll(pool, 11);
        LeviathanBody.Shape s = LeviathanBody.shape(BodyAssembly.assemble(pool, g), g.segments());
        LeviathanChain c = new LeviathanChain(LeviathanBody.gaps(s.links()));
        c.lay(5, 10, -3, 1, 0.2, 0.5);
        for (int t = 0; t < 80; t++) c.follow(5 + t * 0.8, 10 + Math.sin(t * 0.1) * 3, -3 + Math.sin(t * 0.07) * 9);
        double[] pts = c.save();
        for (double phase : new double[] {0, 1.3, 4.0}) {
            Mat4[] drawn = LeviathanBody.linkFrames(s, pts, phase, LeviathanBody.SWAY);
            for (int i = 0; i < s.links(); i++) {
                double[] m = s.middle()[i], at = drawn[i].apply(m[0], m[1], m[2]);
                double[] w = LeviathanBody.swayAt(c.facing(i), i, s.links(), phase, LeviathanBody.SWAY);
                for (int k = 0; k < 3; k++) assertEquals(at[k], pts[i * 3 + k] + w[k], 1e-6, "link " + i + " at phase " + phase);
            }
        }
    }

    @Test
    void eachLinkLandsOnItsPointFacingTheWayItSwims() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = LeviathanBody.roll(pool, 7);
        LeviathanBody.Shape s = LeviathanBody.shape(BodyAssembly.assemble(pool, g), g.segments());
        LeviathanChain c = new LeviathanChain(LeviathanBody.gaps(s.links()));
        c.lay(5, 10, -3, 1, 0.2, 0.5);
        double[] pts = c.save();
        Mat4[] f = LeviathanBody.linkFrames(s, pts, 0, 0);
        for (int i = 0; i < s.links(); i++) {
            double[] m = s.middle()[i], at = f[i].apply(m[0], m[1], m[2]);
            for (int k = 0; k < 3; k++) assertEquals(pts[i * 3 + k], at[k], 1e-6, "link " + i);
            // A pixel towards its head (-z) goes the way it swims.
            double[] ahead = f[i].apply(m[0], m[1], m[2] - 1);
            double[] dir = c.facing(i);
            double dot = (ahead[0] - at[0]) * dir[0] + (ahead[1] - at[1]) * dir[1] + (ahead[2] - at[2]) * dir[2];
            assertEquals(LeviathanBody.blocksPerPx(i, s.links()), dot, 1e-6);
            // Its back stays up.
            double[] up = f[i].apply(m[0], m[1] + 1, m[2]);
            assertTrue(up[1] - at[1] > 0);
        }
    }

    // --- the Sump -------------------------------------------------------------------------------------------

    @Test
    void sumpsTurnUpAndTheirLairIsTheWholeColumn() {
        AbyssLevel l = new AbyssLevel(7);
        int found = 0;
        for (int rx = -9; rx < 9; rx++) for (int rz = -9; rz < 9; rz++) {
            AbyssLevel.Thing t = l.sump(rx, rz, 0);
            int[] a = l.lairArena(rx, rz, 0);
            if (t == null) {
                assertEquals(null, a);
                continue;
            }
            found++;
            assertNotNull(a);
            int[] b = AbyssLevel.funnelBox(t);
            assertTrue(b[0] >= a[0] && b[3] <= a[3] && b[2] >= a[2] && b[5] <= a[5], "the funnel leaves its region");
            assertEquals(0, a[1]);
            assertEquals(AbyssLevel.HEIGHT - 1, a[4]);
        }
        assertTrue(found >= 18, "only " + found + " Sumps in 324 regions");
        assertTrue(found <= 60, found + " Sumps in 324 regions");
    }

    @Test
    void aSumpHasItsGrateValvesAndOpenWater() {
        AbyssLevel l = new AbyssLevel(7);
        int[] at = AbyssLevelTest.find(l, AbyssLevel.Kind.SUMP);
        assertNotNull(at);
        AbyssLevel.Thing t = l.sump(at[0], at[1], 0);
        int[] g = AbyssLevel.grate(t);
        // (Its copy round the loop, where the world has one.)
        int twin = g[1] + AbyssLevel.PERIOD < AbyssLevel.HEIGHT - AbyssLevel.FUNNEL_TALL - 4 ? g[1] + AbyssLevel.PERIOD
                : g[1] - AbyssLevel.PERIOD >= 0 ? g[1] - AbyssLevel.PERIOD : g[1];
        for (int y : new int[] {g[1], twin}) {
            assertEquals(Tile.GRATE, Tile.kind(l.tile(g[0], y, g[2], Epochs.NONE)), "no grate");
            // Over it, open water all the way up its middle.
            for (int h = 1; h <= AbyssLevel.FUNNEL_TALL + 4; h++) {
                assertEquals(Tile.WATER, Tile.kind(l.tile(g[0], y + h, g[2], Epochs.NONE)), "blocked " + h + " over the grate");
            }
        }
        for (int[] v : AbyssLevel.valves(t)) assertEquals(Tile.VALVE, Tile.kind(l.tile(v[0], v[1], v[2], Epochs.NONE)), "no valve");
        assertTrue(AbyssLevel.inFunnel(t, g[0] + 0.5, g[1] + 3, g[2] + 0.5) >= 0);
        assertTrue(AbyssLevel.inFunnel(t, g[0] + 0.5, g[1] + 3 + AbyssLevel.PERIOD, g[2] + 0.5) >= 0, "the loop's copy");
        assertEquals(-1, AbyssLevel.inFunnel(t, g[0] + 30.5, g[1] + 3, g[2] + 0.5));
    }
}
