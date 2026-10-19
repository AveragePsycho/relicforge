package com.jams.relicforge.core;

import com.jams.relicforge.core.control.ChainRules;
import com.jams.relicforge.core.visual.ChainShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Chained (rf97): the binding's numbers and the hanging chain. */
class ChainTest {

    @Test
    void chainsGrowWithRarityWithinLimits() {
        for (int base = 0; base <= 9; base++) {
            for (int rarity = 0; rarity <= 4; rarity++) {
                int n = ChainRules.chains(base, rarity);
                assertTrue(n >= 1 && n <= 6, base + "/" + rarity + ": " + n);
                if (rarity > 0) assertTrue(n >= ChainRules.chains(base, rarity - 1));
            }
        }
        assertTrue(ChainRules.chains(2, 4) > ChainRules.chains(2, 0), "Mythic binds with more");
    }

    @Test
    void biggerCreaturesStruggleHarderAndBossesHardest() {
        double zombie = ChainRules.struggle(20, false), golem = ChainRules.struggle(100, false), chicken = ChainRules.struggle(4, false);
        assertEquals(1, zombie, 1e-9);
        assertTrue(golem > zombie && chicken < zombie);
        assertTrue(ChainRules.struggle(300, true) >= ChainRules.struggle(300, false) * ChainRules.BOSS_STRUGGLE - 1e-9);
        // A zombie works one chain loose in about a second.
        assertTrue(ChainRules.CHAIN_HEALTH / zombie >= 10 && ChainRules.CHAIN_HEALTH / zombie <= 40);
        assertTrue(ChainRules.playerStruggle(50) > ChainRules.playerStruggle(0));
        assertTrue(ChainRules.wrench(0) > ChainRules.playerStruggle(0) * ChainRules.WRENCH_TICKS);
    }

    @Test
    void chainsGiveOneAtATime() {
        assertEquals(1, ChainRules.weakest(new double[]{20, 5, 20}));
        assertEquals(2, ChainRules.weakest(new double[]{0, 0, 3}));
        assertEquals(-1, ChainRules.weakest(new double[]{0, 0}));
        assertEquals(0, ChainRules.weakest(new double[]{7, 7}));
    }

    @Test
    void playersAreHeldBriefly() {
        assertEquals(ChainRules.PLAYER_MAX_TICKS, ChainRules.holdTicks(30, true));
        assertEquals(120, ChainRules.holdTicks(6, false));
    }

    @Test
    void anchorDirectionsAreUnitAndMostlyDown() {
        double[][] d = ChainRules.directions(3, 1234);
        assertEquals(9, d.length);
        for (double[] v : d) assertEquals(1, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9);
        for (int i = 0; i < 3; i++) assertTrue(d[i][1] < -0.5, "first choices bite into the floor");
        for (int i = 6; i < 9; i++) assertTrue(d[i][1] > 0.5, "last choices go up");
        // The first ring's directions are spread around, not bunched.
        double minAngle = Math.PI;
        for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) {
            double a = Math.atan2(d[i][2], d[i][0]) - Math.atan2(d[j][2], d[j][0]);
            a = Math.abs(Math.atan2(Math.sin(a), Math.cos(a)));
            minAngle = Math.min(minAngle, a);
        }
        assertTrue(minAngle > 0.8, "spread " + minAngle);
    }

    @Test
    void aSlackChainSagsAndKeepsItsLength() {
        double[] a = {0, 5, 0}, b = {3, 5, 0};
        ChainShape.Rope r = new ChainShape.Rope(a, b, 3 * ChainShape.SAG);
        for (int t = 0; t < 200; t++) r.step(a, b, null);
        assertTrue(r.sag() > 0.2, "sag " + r.sag());
        double len = 0;
        for (int i = 0; i < r.n - 1; i++) len += Math.sqrt(sq(r.x[i + 1] - r.x[i]) + sq(r.y[i + 1] - r.y[i]) + sq(r.z[i + 1] - r.z[i]));
        assertEquals(r.length(), len, r.length() * 0.05);
    }

    @Test
    void aStretchedChainGoesTaut() {
        double[] a = {0, 5, 0};
        ChainShape.Rope r = new ChainShape.Rope(a, new double[]{2, 5, 0}, 2.2);
        double[] far = {4, 5, 0};
        for (int t = 0; t < 100; t++) r.step(a, far, null);
        assertTrue(r.sag() < 0.15, "taut chains barely sag: " + r.sag());
        assertTrue(r.tension() > 0.98);
    }

    @Test
    void aSnappedChainFallsAndRestsOnTheFloor() {
        double[] a = {0, 3, 0}, b = {3, 3, 0};
        ChainShape.Rope r = new ChainShape.Rope(a, b, 3.2);
        for (int t = 0; t < 40; t++) r.step(a, b, null);
        ChainShape.Rope[] halves = r.snap(r.n / 2);
        assertFalse(halves[0].pinEnd);
        assertFalse(halves[1].pinStart);
        assertTrue(halves[1].pinEnd);
        // Let go of the far end too: it falls to the floor at y = 1 and stays there.
        halves[1].pinEnd = false;
        ChainShape.Solid floor = (x, y, z) -> y < 1;
        for (int t = 0; t < 200; t++) halves[1].step(null, null, floor);
        for (int i = 0; i < halves[1].n; i++) assertTrue(halves[1].y[i] >= 0.99 && halves[1].y[i] < 1.2, "on the floor " + halves[1].y[i]);
        // The anchored half hangs from its block.
        for (int t = 0; t < 200; t++) halves[0].step(a, null, floor);
        assertEquals(0, halves[0].x[0], 1e-9);
        assertTrue(halves[0].y[halves[0].n - 1] < 3);
    }

    @Test
    void theTipShootsOutAndArrives() {
        assertEquals(0, ChainShape.shoot(0, 5), 1e-9);
        assertEquals(1, ChainShape.shoot(5, 5), 1e-9);
        assertTrue(ChainShape.shoot(2, 5) > 0.4);
        double[][] ring = ChainShape.loop(0, 1, 0, 0.5, 4, 0);
        assertEquals(0.5, ring[0][0], 1e-9);
        assertEquals(0.5, ring[1][2], 1e-9);
    }

    private static double sq(double v) {
        return v * v;
    }

    @Test
    void aReeledChainKeepsItsShape() {
        double[] a = {0, 5, 0}, b = {4, 5, 0};
        ChainShape.Rope r = new ChainShape.Rope(a, b, 5);
        for (int t = 0; t < 100; t++) r.step(a, b, null);
        double sag = r.sag();
        ChainShape.Rope longer = r.resized(6), shorter = r.resized(4.1);
        assertTrue(longer.n > r.n && shorter.n < r.n);
        assertEquals(sag, longer.sag(), 0.1);
        assertEquals(r.x[0], shorter.x[0], 1e-9);
        assertEquals(r.x[r.n - 1], shorter.x[shorter.n - 1], 1e-9);
    }

    @Test
    void grapplesReelInAndPullHarderWhenStretched() {
        assertEquals(10, ChainRules.reeled(10, ChainRules.SHOOT_TICKS, 0.5, 1.4), 1e-9);
        assertEquals(9, ChainRules.reeled(10, ChainRules.SHOOT_TICKS + 2, 0.5, 1.4), 1e-9);
        assertEquals(1.4, ChainRules.reeled(10, 500, 0.5, 1.4), 1e-9);
        assertEquals(0, ChainRules.pull(-1), 1e-9);
        assertTrue(ChainRules.pull(0.5) < ChainRules.pull(1));
        assertEquals(ChainRules.GRAPPLE_PULL_MAX, ChainRules.pull(50), 1e-9);
    }

    @Test
    void theChainClimbsLetsOutAndHolds() {
        assertEquals(5, ChainRules.length(5, false, false), 1e-9);
        assertEquals(5, ChainRules.length(5, true, true), 1e-9);
        assertEquals(5 - ChainRules.GRAPPLE_REEL, ChainRules.length(5, true, false), 1e-9);
        assertEquals(5 + ChainRules.GRAPPLE_PAY_OUT, ChainRules.length(5, false, true), 1e-9);
        assertEquals(ChainRules.GRAPPLE_MIN, ChainRules.length(ChainRules.GRAPPLE_MIN, true, false), 1e-9);
        assertEquals(ChainRules.GRAPPLE_MAX_LENGTH, ChainRules.length(ChainRules.GRAPPLE_MAX_LENGTH, false, true), 1e-9);
    }

    /** Vanilla air physics around the swing: gravity 0.08, drag 0.98 vertical and 0.91 horizontal. */
    private static double[][] fly(double[] pos, double[] vel, double[] anchor, double length, double[] wish, int ticks) {
        double minY = pos[1], maxDist = 0, minX = pos[0], maxX = pos[0];
        for (int i = 0; i < ticks; i++) {
            pos = new double[]{pos[0] + vel[0], pos[1] + vel[1], pos[2] + vel[2]};
            vel = new double[]{vel[0] * 0.91, (vel[1] - 0.08) * 0.98, vel[2] * 0.91};
            vel = ChainRules.swing(pos, anchor, length, vel, wish, true);
            double dx = pos[0] - anchor[0], dy = pos[1] - anchor[1], dz = pos[2] - anchor[2];
            maxDist = Math.max(maxDist, Math.sqrt(dx * dx + dy * dy + dz * dz));
            minY = Math.min(minY, pos[1]);
            minX = Math.min(minX, pos[0]);
            maxX = Math.max(maxX, pos[0]);
        }
        return new double[][]{pos, vel, {maxDist, minY, minX, maxX}};
    }

    @Test
    void aBodyOnTheChainSwingsLikeAPendulum() {
        // Let go of from level with the hook, 8 blocks out: it falls, the chain catches it, it swings through
        // and up the far side, and the chain never stretches far past its length.
        double[] anchor = {0, 20, 0};
        double[][] r = fly(new double[]{8, 20, 0}, new double[]{0, 0, 0}, anchor, 8, new double[]{0, 0, 0}, 60);
        double[] stats = r[2];
        assertTrue(stats[0] < 8 + 0.8, "stretched to " + stats[0]);
        assertTrue(stats[2] < -4, "swung through to the far side, reached x " + stats[2]);
        assertTrue(stats[1] > 20 - 8 - 0.8, "never fell much below the bottom of the arc: " + stats[1]);
    }

    @Test
    void pumpingSwingsHigher() {
        double[] anchor = {0, 20, 0};
        double[] start = {3, 20 - Math.sqrt(64 - 9), 0};
        double[][] still = fly(start, new double[]{0, 0, 0}, anchor, 8, new double[]{0, 0, 0}, 400);
        // Pump along the swing: push the way it's moving.
        double[] pos = start.clone(), vel = {0, 0, 0};
        double reach = 0;
        for (int i = 0; i < 400; i++) {
            double[] wish = {Math.signum(vel[0]), 0, 0};
            double[][] r = fly(pos, vel, anchor, 8, wish, 1);
            pos = r[0];
            vel = r[1];
            reach = Math.max(reach, Math.abs(pos[0]));
        }
        double stillReach = Math.max(Math.abs(still[2][2]), Math.abs(still[2][3]));
        assertTrue(reach > stillReach + 1, "pumped " + reach + " vs " + stillReach);
    }

    @Test
    void aFallCaughtByTheChainDoesNotBounce() {
        // Dropped from the hook straight down onto an 8-block chain: it stops at the chain's length, and
        // doesn't spring back up into slack and drop onto it again (rf106).
        double[] anchor = {0, 20, 0};
        double[] pos = {0, 19.9, 0}, vel = {0, 0, 0};
        boolean caught = false;
        double rebound = 0;
        for (int i = 0; i < 100; i++) {
            double[][] r = fly(pos, vel, anchor, 8, new double[]{0, 0, 0}, 1);
            pos = r[0];
            vel = r[1];
            double d = anchor[1] - pos[1];
            if (d >= 8) caught = true;
            if (caught) rebound = Math.max(rebound, 8 - d);
        }
        assertTrue(caught);
        assertTrue(rebound < 0.4, "bounced " + rebound + " back up the chain");
    }

    @Test
    void oneSwingOfPumpingIsNotEnough() {
        // The keys only nudge the swing: half a swing of pushing barely lifts it; it takes pass after pass.
        double[] anchor = {0, 20, 0};
        double[] start = {3, 20 - Math.sqrt(64 - 9), 0};
        double[] pos = start.clone(), vel = {0, 0, 0};
        double reach = 0;
        for (int i = 0; i < 35; i++) {
            double[][] r = fly(pos, vel, anchor, 8, new double[]{Math.signum(vel[0]), 0, 0}, 1);
            pos = r[0];
            vel = r[1];
            reach = Math.max(reach, Math.abs(pos[0]));
        }
        assertTrue(reach < 3 + 0.8, "one pass already reached " + reach);
    }

    @Test
    void aSlackChainDoesNothing() {
        double[] v = ChainRules.swing(new double[]{0, 15, 0}, new double[]{0, 20, 0}, 8, new double[]{0.3, -0.2, 0}, new double[]{1, 0, 0}, true);
        assertArrayEquals(new double[]{0.3, -0.2, 0}, v, 1e-9);
    }
}
