package com.jams.relicforge.core;

import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Combat;
import com.jams.relicforge.core.horde.FlowField;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.core.horde.NavWorld;
import com.jams.relicforge.core.horde.VoxelTerrain;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W5: crowd agents fight in the sim (attacks, slots, grabs, zones, limbs, knockback, deaths, wire). */
class HordeCombatTest {

    /** A host that records blows and answers lines and holds as told. */
    static final class FakeHost implements Combat.Host {
        boolean clear = true, takeGrabs = true;
        int hits, grabbed, released;
        final List<int[]> log = new ArrayList<>();

        public boolean clearLine(int player, double x, double y, double z) { return clear; }

        public boolean agentHit(int player, int agentId, float damage, long seed, boolean grab) {
            if (grab) {
                if (!takeGrabs) return false;
                grabbed++;
                return true;
            }
            hits++;
            return true;
        }

        public void released(int player, int agentId) { released++; }
    }

    /** A flat yard with the players' nodes as the field's sources, everyone hunting (night, not calm). */
    static final class Yard {
        final VoxelTerrain t;
        final NavWorld nav;
        final FlowField field;
        final Horde h;
        final FakeHost host = new FakeHost();
        double[] xyz;

        Yard(int size, HordeTuning tune, double... players) {
            t = HordeTest.ground(size, size);
            nav = HordeTest.nav(t);
            field = new FlowField(nav);
            h = new Horde(nav, field, tune);
            h.setResting(false);
            h.setNight(true);
            h.combat().setHost(host);
            setPlayers(players);
        }

        void setPlayers(double... p) {
            xyz = p;
            int n = p.length / 3;
            int[] src = new int[n], start = new int[n];
            for (int k = 0; k < n; k++) src[k] = nav.nodeAt((int) Math.floor(p[k * 3]), 64, (int) Math.floor(p[k * 3 + 2]));
            field.buildNow(src, start, n, 1300);
            float[] sight = new float[n], hear = new float[n];
            java.util.Arrays.fill(sight, 1);
            h.setSenses(n, p, sight, hear);
        }

        int add(double x, double z, long seed) {
            return h.add((float) x, 64, (float) z, seed, 20);
        }
    }

    static int count(Horde h, byte st) {
        int n = 0;
        for (int i = 0; i < h.size(); i++) if (h.attackState(i) == st) n++;
        return n;
    }

    @Test
    void windsUpLandsThenRecovers() {
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune, 16.5, 64, 16.5);
        int a = y.add(17.9, 16.5, 5L);
        int landedAt = -1;
        for (int tk = 1; tk <= 60; tk++) {
            y.h.tick();
            int i = y.h.index(a);
            if (tk == 1) assertEquals(Combat.WINDUP, y.h.attackState(i), "in reach on the first tick: winds up");
            if (y.host.hits == 1 && landedAt < 0) {
                landedAt = tk;
                assertEquals(Combat.RECOVER, y.h.attackState(i));
            }
        }
        assertEquals(1 + tune.windup, landedAt, "the blow lands when the wind-up is over");
        // Recovery (14..26 ticks) then a fresh wind-up: the second blow comes no sooner than windup + recoverMin later.
        assertTrue(y.host.hits >= 2, "it keeps attacking");
        Yard z = new Yard(32, tune, 16.5, 64, 16.5);
        int b = z.add(17.9, 16.5, 5L);
        int first = -1, second = -1;
        for (int tk = 1; tk <= 80 && second < 0; tk++) {
            int before = z.host.hits;
            z.h.tick();
            if (z.host.hits > before) { if (first < 0) first = tk; else second = tk; }
        }
        assertTrue(second - first >= tune.recoverMin + tune.windup, "waits out its recovery: " + first + " then " + second);
        assertTrue(z.h.index(b) >= 0);
    }

    @Test
    void aCrowdTakesTurns() {
        HordeTuning tune = new HordeTuning();
        tune.grabOneIn = 0;   // slots alone (grabs add two while held: below)
        Yard y = new Yard(48, tune, 24.5, 64, 24.5);
        Random r = new Random(3);
        for (int k = 0; k < 40; k++) {
            double ang = r.nextDouble() * Math.PI * 2, d = 1 + r.nextDouble() * 2.5;
            y.add(24.5 + Math.cos(ang) * d, 24.5 + Math.sin(ang) * d, k * 7919L);
        }
        int maxWinding = 0;
        for (int tk = 0; tk < 200; tk++) {
            y.h.tick();
            maxWinding = Math.max(maxWinding, count(y.h, Combat.WINDUP));
            if (tk == 99) {
                int hits = y.host.hits;
                assertTrue(hits <= 4 * 100 / (tune.windup + tune.recoverMin) + 4, "hits per 100 ticks bounded: " + hits);
                assertTrue(hits >= 4, "the crowd does land blows: " + hits);
            }
        }
        assertTrue(maxWinding <= tune.attackSlots, "never more than the slots wind up: " + maxWinding);

        // With grabs: one at a time, and while held two more slots.
        HordeTuning t2 = new HordeTuning();
        t2.grabOneIn = 1;
        Yard g = new Yard(48, t2, 24.5, 64, 24.5);
        for (int k = 0; k < 40; k++) {
            double ang = r.nextDouble() * Math.PI * 2, d = 1 + r.nextDouble() * 2.5;
            g.add(24.5 + Math.cos(ang) * d, 24.5 + Math.sin(ang) * d, k * 104729L);
        }
        int maxW = 0, maxHold = 0;
        for (int tk = 0; tk < 300; tk++) {
            g.h.tick();
            maxW = Math.max(maxW, count(g.h, Combat.WINDUP));
            maxHold = Math.max(maxHold, count(g.h, Combat.HOLD));
        }
        assertTrue(g.host.grabbed >= 1, "a thick crowd grabs");
        assertEquals(1, maxHold, "one hold at a time");
        assertTrue(maxW <= t2.attackSlots + 2, "slots while held: " + maxW);
        assertEquals(g.host.grabbed, g.host.released + (g.h.combat().held(0) ? 1 : 0), "every hold ends with a release");
    }

    @Test
    void noBlowThroughAWallOrFromBelow() {
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune, 16.5, 64, 16.5);
        y.host.clear = false;
        y.add(17.8, 16.5, 5L);
        y.add(15.2, 16.5, 6L);
        for (int tk = 0; tk < 100; tk++) y.h.tick();
        assertEquals(0, y.host.hits, "a wall between: no blow");
        assertEquals(0, y.h.combat().lunges);

        Yard up = new Yard(32, tune, 16.5, 64, 16.5);
        // The player stands three blocks up (on a ledge the crowd can't reach): out of reach.
        up.h.setSenses(1, new double[]{16.5, 67, 16.5}, new float[]{1}, new float[]{0});
        up.add(17.2, 16.5, 5L);
        for (int tk = 0; tk < 100; tk++) up.h.tick();
        assertEquals(0, up.host.hits, "three blocks up: out of reach");
    }

    @Test
    void limbsGoAsOnCreatures() {
        // R5: the entity rules with real weapon numbers. A Turned Dweller has 20 health; its arm 15% of it (3).
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune);
        y.h.setSenses(0, new double[0], new float[0], new float[0]);
        int a = y.add(10.5, 10.5, 0L);
        y.h.setFace(a, 0f);   // facing +x: its right is +z
        Combat.Log log = y.h.combat().log;
        // A diamond sword (7) on the right arm: Broken, not off (7 < 2.5 x 3); the HIT says so, with the weapon's style.
        y.h.blow(com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), com.jams.relicforge.core.gore.WoundFamily.CUT.ordinal());
        assertFalse(y.h.hurtAt(a, 7, 10.5, 65.3, 10.9, 1, 0, 0));
        assertEquals(0, y.h.lostParts(y.h.index(a)));
        int hit = log.arg[0];
        assertEquals(AgentEvents.LOST_ARM_R, AgentEvents.hitLimb(hit));
        assertTrue(AgentEvents.hitBroken(hit));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal(), AgentEvents.hitStyle(hit));
        assertEquals(com.jams.relicforge.core.gore.WoundFamily.CUT.ordinal(), AgentEvents.hitFamily(hit));
        // The next blow there, however light, takes it.
        assertFalse(y.h.hurtAt(a, 1, 10.5, 65.3, 10.9, 1, 0, 0));
        assertEquals(AgentEvents.LOST_ARM_R, y.h.lostParts(y.h.index(a)));
        // A netherite axe (10 >= 7.5) takes the other arm in one blow.
        assertFalse(y.h.hurtAt(a, 10, 10.5, 65.3, 10.1, 1, 0, 0));
        assertEquals(AgentEvents.LOST_ARM_R | AgentEvents.LOST_ARM_L, y.h.lostParts(y.h.index(a)));
        // A cutting kill to the head takes the head (the killing HIT, for the corpse's wound; LOST; DIED).
        int b = y.add(20.5, 20.5, 0L);
        log.n = 0;
        y.h.blow(0, com.jams.relicforge.core.gore.WoundFamily.CUT.ordinal());
        assertTrue(y.h.hurtAt(b, 40, 20.5, 64 + 1.8, 20.5, 1, 0, 0));
        assertEquals(AgentEvents.HIT, log.type[0]);
        assertEquals(AgentEvents.LOST, log.type[1]);
        assertEquals(AgentEvents.LOST_HEAD, log.arg[1] & AgentEvents.LOST_HEAD);
        assertEquals(AgentEvents.DIED, log.type[2]);
        // A proxy's kill (vanilla died): killedAt decides from the point; a big blow on a leg takes it.
        int c = y.add(24.5, 10.5, 0L);
        y.h.setFace(c, 0f);
        log.n = 0;
        y.h.killedAt(c, 24.5, 64.3, 10.3, 12);
        assertEquals(AgentEvents.LOST_LEG_L, y.h.lostParts(y.h.index(c)));
        assertEquals(AgentEvents.HIT, log.type[0]);
        assertEquals(AgentEvents.LOST, log.type[1]);
    }

    @Test
    void zonesLimbsAndHead() {
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune);
        y.h.setSenses(0, new double[0], new float[0], new float[0]);
        int a = y.add(10.5, 10.5, 0L), b = y.add(20.5, 20.5, 0L);
        y.h.setFace(a, 0f);   // facing +x: its left is -z
        y.h.setFace(b, 0f);
        int ia = y.h.index(a);
        float max = y.h.maxHealth(ia);
        assertEquals(20f, max, 1e-6, "a Turned Dweller's health");
        // A shin-height blow on its left side, 60% of its health (3x the leg's): a leg hit that takes the leg at once.
        assertFalse(y.h.hurtAt(a, max * 0.6f, 10.5, 64.3, 10.3, 1, 0, 0));
        Combat.Log log = y.h.combat().log;
        assertEquals(AgentEvents.HIT, log.type[0]);
        assertEquals(AgentEvents.LOST_LEG_L, AgentEvents.hitLimb(log.arg[0]));
        assertEquals(AgentEvents.LOST, log.type[1]);
        assertEquals(AgentEvents.LOST_LEG_L, log.arg[1]);
        assertEquals(AgentEvents.LOST_LEG_L, y.h.lostParts(y.h.index(a)));
        // A small blow to the right arm: a hit, no loss.
        assertFalse(y.h.hurtAt(a, 1, 10.5, 65.3, 10.9, 1, 0, 0));
        assertEquals(AgentEvents.LOST_ARM_R, AgentEvents.hitLimb(log.arg[2]));
        assertEquals(AgentEvents.LOST_LEG_L, y.h.lostParts(y.h.index(a)));
        // Head x1.5 against the trunk.
        float hpB = y.h.hp(y.h.index(b));
        y.h.hurtAt(b, 2, 20.5, 64 + 1.8, 20.5, 1, 0, 0);
        float headLoss = hpB - y.h.hp(y.h.index(b));
        hpB = y.h.hp(y.h.index(b));
        y.h.hurtAt(b, 2, 20.5, 64 + 1.1, 20.5, 1, 0, 0);
        float trunkLoss = hpB - y.h.hp(y.h.index(b));
        assertEquals(1.5, headLoss / trunkLoss, 1e-4);

        // A legless body crawls: it covers well under half the ground a whole one does.
        Yard r = new Yard(64, tune, 60.5, 64, 32.5);
        int whole = r.add(10.5, 28.5, 0L), crawl = r.add(10.5, 36.5, 0L);
        r.h.setFace(crawl, 0f);
        r.h.hurtAt(crawl, 11, 10.5, 64.3, 36.3, 1, 0, -1);
        assertNotEquals(0, r.h.lostParts(r.h.index(crawl)));
        for (int tk = 0; tk < 40; tk++) r.h.tick();
        double dw = r.h.x(r.h.index(whole)) - 10.5, dc = r.h.x(r.h.index(crawl)) - 10.5;
        assertTrue(dw > 2 && dc < dw * 0.6, "crawls: " + dc + " vs " + dw);
    }

    @Test
    void knockbackFollowsLinks() {
        HordeTuning tune = new HordeTuning();
        VoxelTerrain t = HordeTest.ground(32, 32);
        t.fill(12, 64, 0, 12, 66, 31, true);            // a wall at x = 12
        t.fill(20, 64, 0, 31, 64, 31, true);            // a step up: a ledge east of x = 20 (stands at 65)
        NavWorld nav = HordeTest.nav(t);
        FlowField f = new FlowField(nav);
        Horde h = new Horde(nav, f, tune);
        int byWall = h.add(11.5f, 64, 10.5f, 0L, 20);
        int open = h.add(5.5f, 64, 10.5f, 0L, 20);
        int onLedge = h.add(20.5f, 65, 10.5f, 0L, 20);
        h.knock(byWall, 1, 0, 1);
        assertEquals(11.5f, h.x(h.index(byWall)), 1e-4, "never into a wall");
        h.knock(open, 1, 0, 1);
        assertEquals(6.5f, h.x(h.index(open)), 1e-4, "one block along the link");
        assertEquals(nav.nodeAt(6, 64, 10), h.node(h.index(open)));
        h.knock(onLedge, -1, 0, 1);
        assertEquals(20.5f, h.x(h.index(onLedge)), 1e-4, "never off a drop");
        h.knock(open, -1, 0, 0.3);
        assertEquals(6.5f, h.x(h.index(open)), 1e-4, "a light blow only stops it");
    }

    @Test
    void killsCarryTheKillerAndEventsComeInOrder() {
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune);
        int a = y.add(10.5, 10.5, 0L);
        y.h.setFace(a, 0f);
        assertFalse(y.h.hurtAt(a, 2, 10.5, 65.2, 10.5, 1, 0, 1));
        assertFalse(y.h.hurtAt(a, 11, 10.5, 64.3, 10.7, 1, 0, 1));   // right leg off (11 >= 2.5 x its 4)
        assertTrue(y.h.hurtAt(a, 30, 10.5, 65.8, 10.5, 1, 0, 2));    // a head blow kills
        assertFalse(y.h.hurtAt(a, 5, 10.5, 65, 10.5, 1, 0, 2), "a dead body takes nothing more");
        Combat.Log log = y.h.combat().log;
        // (The killing blow logs its HIT too: the corpse shows the wound.)
        byte[] want = {AgentEvents.HIT, AgentEvents.HIT, AgentEvents.LOST, AgentEvents.HIT, AgentEvents.LOST, AgentEvents.DIED};
        assertEquals(want.length, log.n);
        for (int k = 0; k < want.length; k++) { assertEquals(want[k], log.type[k], "event " + k); assertEquals(a, log.id[k]); }
        assertEquals(AgentEvents.LOST_LEG_R | AgentEvents.LOST_HEAD, log.arg[4], "the killing head blow takes the head");
        assertEquals(0, log.arg[5], "falls where it stood");
        int[] got = new int[3];
        y.h.drainDeaths((int id, float x, float yy, float z, long seed, int killer, byte cause, byte lost) -> {
            got[0] = id; got[1] = killer; got[2] = lost;
        });
        assertEquals(a, got[0]);
        assertEquals(2, got[1], "the last player to hurt it");
        assertEquals(AgentEvents.LOST_LEG_R | AgentEvents.LOST_HEAD, got[2]);
        // A blast death is thrown back.
        int b = y.add(20.5, 20.5, 0L);
        y.h.combat().log.clear();
        assertTrue(y.h.hurtBlast(b, 100, 18, 64, 20.5, -1));
        assertEquals(AgentEvents.HIT, log.type[0]);
        assertEquals(AgentEvents.DIED, log.type[1]);
        assertEquals(1, log.arg[1]);
    }

    @Test
    void wireCarriesLostParts() {
        HordeTuning tune = new HordeTuning();
        Yard y = new Yard(32, tune);
        int a = y.add(10.5, 10.5, 77L), b = y.add(12.5, 10.5, 78L);
        y.h.setFace(a, 0f);
        y.h.hurtAt(a, 8, 10.5, 65.3, 10.0, 1, 0, -1);  // left arm off
        HordeWire w = new HordeWire();
        int[] ids = {Math.min(a, b), Math.max(a, b)};
        w.write(10, 10, 5, y.h, ids, 2, id -> id == b);  // b's seed already known
        HordeWire.Snapshot s = HordeWire.read(w.bytes());
        for (int k = 0; k < 2; k++) {
            int i = y.h.index(s.id[k]);
            assertEquals(y.h.lostParts(i), s.lost[k]);
            assertEquals(y.h.state(i), s.state[k]);
            assertEquals(y.h.wireAct(i), s.act[k]);
            assertEquals(s.id[k] == a, s.hasSeed[k]);
            if (s.hasSeed[k]) assertEquals(77L, s.seed[k]);
            assertEquals(y.h.x(i), s.x[k], 1 / 16f);
        }
        int la = s.id[0] == a ? 0 : 1;
        assertEquals(AgentEvents.LOST_ARM_L, s.lost[la]);
        assertEquals(0, s.lost[1 - la]);
        // A whole body costs nothing extra: 9 bytes steady.
        HordeWire w2 = new HordeWire();
        w2.write(10, 10, 5, y.h, new int[]{b}, 1, id -> true);
        HordeWire w3 = new HordeWire();
        w3.write(10, 10, 5, y.h, new int[]{a}, 1, id -> true);
        assertEquals(w2.length() + 1, w3.length(), "one byte for a wounded body");
    }

    /** 1,000 agents in a melee round four players: the combat pass allocates nothing and stays cheap. */
    @Test
    void meleeAllocatesNothing() {
        HordeTuning tune = new HordeTuning();
        tune.simCombat = false;   // the test runs the pass itself, so only it is measured
        double[] players = {40.5, 64, 40.5, 56.5, 64, 40.5, 40.5, 64, 56.5, 56.5, 64, 56.5};
        Yard y = new Yard(96, tune, players);
        Random r = new Random(9);
        while (y.h.size() < 1000) y.add(20 + r.nextDouble() * 56, 20 + r.nextDouble() * 56, r.nextLong());
        int[] keys = {1, 2, 3, 4};
        boolean[] hit = {true, true, true, true};
        Horde.KillSink sink = (id, x, yy, z, s, k, c, l) -> { };
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long[] ns = new long[200];
        long bytes = 0;
        for (int tk = 0; tk < 400; tk++) {
            y.h.tick();
            // A blow or two from the players each tick (refilled so the crowd stays a thousand).
            int target = y.h.id(r.nextInt(y.h.size()));
            int ti = y.h.index(target);
            float hx = y.h.x(ti), hy = y.h.y(ti) + 0.3f + r.nextFloat() * 1.5f, hz = y.h.z(ti);
            long a0 = mx.getThreadAllocatedBytes(tid);
            long t0 = System.nanoTime();
            y.h.combat().setPlayers(4, keys, hit);
            y.h.combat().tick();
            y.h.hurtAt(target, 6, hx, hy, hz, 1, 0, tk & 3);
            y.h.knock(target, 0, 1, 1);
            y.h.drainDeaths(sink);
            y.h.combat().log.clear();
            long t1 = System.nanoTime();
            long a1 = mx.getThreadAllocatedBytes(tid);
            if (tk >= 200) { ns[tk - 200] = t1 - t0; bytes += a1 - a0; }
            while (y.h.size() < 1000) y.add(20 + r.nextDouble() * 56, 20 + r.nextDouble() * 56, r.nextLong());
        }
        long[] s = ns.clone();
        java.util.Arrays.sort(s);
        double mean = java.util.Arrays.stream(ns).average().orElse(0) / 1e6;
        System.out.printf("combat pass, 1,000 agents round 4 players: mean %.4f ms, p50 %.4f, p99 %.4f, max %.4f; hits %d, grabs %d, lunges %d%n",
                mean, s[100] / 1e6, s[197] / 1e6, s[199] / 1e6, y.host.hits, y.host.grabbed, y.h.combat().lunges);
        assertEquals(0, bytes, "no allocation in the combat pass");
        assertTrue(y.host.hits > 0);
        assertTrue(mean < 0.5, "cheap: " + mean);
    }
}
