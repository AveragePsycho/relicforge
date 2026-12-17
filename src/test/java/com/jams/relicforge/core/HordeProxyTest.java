package com.jams.relicforge.core;

import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.Combat;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.HordeDirector;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.ProxyAssign;
import com.jams.relicforge.core.horde.VoxelTerrain;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Horde rework W4: hit-proxy assignment, elites (and nothing else) made entities, the agent side of a proxy. */
class HordeProxyTest {
    static HordeDirector bare(VoxelTerrain t, HordeTuning tune, HordeDirector.Host host) {
        return new HordeDirector(t, tune, host, 1);
    }

    static HordeDirector.Host plain(VoxelTerrain t) {
        return (cx, cz) -> cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz;
    }

    static HordeDirector warm(VoxelTerrain t, HordeTuning tune, HordeDirector.Host host, double[] players) {
        HordeDirector d = bare(t, tune, host);
        d.setPlayers(players, players.length / 3);
        for (int i = 0; i < 40; i++) d.tick(0);
        return d;
    }

    static long kind(BloomStrain s, int stage, long raw) {
        return new BloomKind(s, stage, 0).stamp(raw);
    }

    static Set<Integer> applied(Horde h, ProxyAssign a) {
        for (int k = 0; k < a.releaseN; k++) h.setProxied(a.release[k], false);
        for (int k = 0; k < a.assignN; k++) h.setProxied(a.assign[k], true);
        Set<Integer> on = new HashSet<>();
        for (int i = 0; i < h.size(); i++) if (h.proxied(i)) on.add(h.id(i));
        return on;
    }

    // ---------------------------------------------------------------- assignment

    @Test
    void theNearest48WithinReachGetProxiesAndNoMore() {
        VoxelTerrain t = HordeTest.ground(96, 96);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = warm(t, tune, plain(t), new double[]{48.5, 64, 48.5});
        Horde h = d.horde;
        Random r = new Random(3);
        List<Integer> ids = new ArrayList<>();
        for (int k = 0; k < 120; k++) ids.add(h.add(48.5f + (r.nextFloat() - 0.5f) * 60, 64, 48.5f + (r.nextFloat() - 0.5f) * 60, r.nextLong(), 20));
        ProxyAssign a = new ProxyAssign();
        a.pass(h, 1, new double[]{48.5, 64, 48.5}, tune, 0);
        Set<Integer> on = applied(h, a);
        int within = 0;
        for (int i = 0; i < h.size(); i++) if (Math.hypot(h.x(i) - 48.5, h.z(i) - 48.5) <= tune.proxyRadius) within++;
        assertEquals(Math.min(48, within), on.size(), "the nearest within 24, at most 48");
        // Every proxied body is at least as near as every body left out within reach.
        double farOn = 0, nearOff = Double.MAX_VALUE;
        for (int i = 0; i < h.size(); i++) {
            double dd = Math.hypot(h.x(i) - 48.5, h.z(i) - 48.5);
            if (h.proxied(i)) farOn = Math.max(farOn, dd);
            else if (dd <= tune.proxyRadius) nearOff = Math.min(nearOff, dd);
        }
        assertTrue(farOn <= nearOff + 0.2, "nearest first: " + farOn + " vs " + nearOff);
    }

    @Test
    void aBodyKeepsItsProxyPastTheEdgeUntilTheKeepLine() {
        VoxelTerrain t = HordeTest.ground(96, 32);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = warm(t, tune, plain(t), new double[]{10.5, 64, 16.5});
        Horde h = d.horde;
        int id = h.add(30.5f, 64, 16.5f, 5L, 20);   // 20 blocks: wants one
        ProxyAssign a = new ProxyAssign();
        double[] p = {10.5, 64, 16.5};
        a.pass(h, 1, p, tune, 0);
        assertTrue(applied(h, a).contains(id));
        p[0] = 4.5;   // 26 blocks: past the want line, inside the keep line
        a.pass(h, 1, p, tune, 1);
        assertTrue(applied(h, a).contains(id), "kept: hysteresis");
        p[0] = 0.5;   // 30 blocks
        a.pass(h, 1, p, tune, 1);
        assertFalse(applied(h, a).contains(id), "let go past 28");
    }

    @Test
    void capsHoldPerPlayerAndServerWide() {
        VoxelTerrain t = HordeTest.ground(256, 64);
        HordeTuning tune = new HordeTuning();
        tune.proxyGlobalCap = 60;
        double[] players = {20.5, 64, 32.5, 120.5, 64, 32.5, 220.5, 64, 32.5};
        HordeDirector d = warm(t, tune, plain(t), players);
        Horde h = d.horde;
        Random r = new Random(4);
        for (int p = 0; p < 3; p++)
            for (int k = 0; k < 80; k++)
                h.add((float) players[p * 3] + (r.nextFloat() - 0.5f) * 30, 64, 32.5f + (r.nextFloat() - 0.5f) * 30, r.nextLong(), 20);
        ProxyAssign a = new ProxyAssign();
        a.pass(h, 3, players, tune, 0);
        assertEquals(60, applied(h, a).size(), "server-wide cap");
        tune.proxyGlobalCap = 192;
        a.pass(h, 3, players, tune, 60);
        Set<Integer> on = applied(h, a);
        assertEquals(144, on.size(), "48 a player");
        int[] per = new int[3];
        for (int i = 0; i < h.size(); i++) if (h.proxied(i)) per[(int) (h.x(i) / 100)]++;
        for (int c : per) assertEquals(48, c);
    }

    @Test
    void aPassAllocatesNothingOnceWarm() {
        VoxelTerrain t = HordeTest.ground(128, 128);
        HordeTuning tune = new HordeTuning();
        double[] players = {40.5, 64, 40.5, 50.5, 64, 44.5, 90.5, 64, 90.5, 60.5, 64, 80.5};
        HordeDirector d = warm(t, tune, plain(t), players);
        Horde h = d.horde;
        Random r = new Random(6);
        for (int k = 0; k < 900; k++) h.add(4 + r.nextFloat() * 120, 64, 4 + r.nextFloat() * 120, r.nextLong(), 20);
        ProxyAssign a = new ProxyAssign();
        int inUse = 0;
        for (int k = 0; k < 20; k++) { a.pass(h, 4, players, tune, inUse); inUse = applied(h, a).size(); }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long[] ns = new long[200];
        long b0 = mx.getThreadAllocatedBytes(tid);
        for (int k = 0; k < 200; k++) {
            long t0 = System.nanoTime();
            a.pass(h, 4, players, tune, inUse);
            ns[k] = System.nanoTime() - t0;
            for (int j = 0; j < a.releaseN; j++) h.setProxied(a.release[j], false);
            for (int j = 0; j < a.assignN; j++) h.setProxied(a.assign[j], true);
            inUse += a.assignN - a.releaseN;
        }
        long bytes = mx.getThreadAllocatedBytes(tid) - b0;
        java.util.Arrays.sort(ns);
        System.out.printf("proxy pass, 900 agents round 4 players: mean %.4f ms, p99 %.4f, max %.4f, %d bytes%n",
                java.util.Arrays.stream(ns).average().orElse(0) / 1e6, ns[197] / 1e6, ns[199] / 1e6, bytes);
        assertEquals(0, bytes, "no allocation in the pass");
        assertTrue(inUse <= 4 * 48);
    }

    // ---------------------------------------------------------------- the agent side of a proxy

    @Test
    void aProxiedBodyIsReachedOnlyThroughItsEntity() {
        VoxelTerrain t = HordeTest.ground(64, 32);
        HordeDirector d = warm(t, new HordeTuning(), plain(t), new double[]{4.5, 64, 16.5});
        Horde h = d.horde;
        int near = h.add(20.5f, 64, 16.5f, 1L, 20), far = h.add(30.5f, 64, 16.5f, 2L, 20);
        assertEquals(near, h.raycast(4.5, 65.6, 16.5, 1, 0, 0, 60));
        h.setProxied(near, true);
        assertEquals(far, h.raycast(4.5, 65.6, 16.5, 1, 0, 0, 60), "a ray passes the proxied body (its entity takes it)");
        int[] out = new int[8];
        assertEquals(0, h.forNear(20.5, 64, 16.5, 1.5, out), "areas pass it too");
        h.setProxied(near, false);
        assertEquals(1, h.forNear(20.5, 64, 16.5, 1.5, out));
    }

    @Test
    void armourAlreadyTakenIsNotTakenTwice() {
        VoxelTerrain t = HordeTest.ground(64, 32);
        HordeDirector d = warm(t, new HordeTuning(), plain(t), new double[]{4.5, 64, 16.5});
        Horde h = d.horde;
        long bulwark = kind(BloomStrain.BULWARK, 3, 9L);   // armoured
        int a = h.add(20.5f, 64, 16.5f, bulwark, 20), b = h.add(24.5f, 64, 16.5f, bulwark, 20);
        h.hurtAt(a, 4, 20.5, 65.2, 16.5, 0, 0, -1, Combat.MELEE);
        h.hurtAt(b, 4, 24.5, 65.2, 16.5, 0, 0, -1, Combat.MELEE, true);
        assertTrue(h.hp(h.index(b)) < h.hp(h.index(a)), "the proxy's taken damage lands whole");
    }

    @Test
    void aProxyKillPaysNothingASecondTime() {
        VoxelTerrain t = HordeTest.ground(64, 32);
        HordeDirector d = warm(t, new HordeTuning(), plain(t), new double[]{4.5, 64, 16.5});
        Horde h = d.horde;
        int id = h.add(20.5f, 64, 16.5f, 1L, 20);
        h.combat().log.clear();
        assertTrue(h.removeKilled(id, Combat.MELEE, false));
        assertEquals(-1, h.index(id));
        int[] drained = {0};
        h.drainDeaths((int agentId, float x, float y, float z, long seed, int killer, byte cause, byte lost) -> drained[0]++);
        assertEquals(0, drained[0], "no death record: the entity's death paid");
        assertEquals(AgentEvents.DIED, h.combat().log.type[h.combat().log.n - 1], "clients still see it fall");
        assertEquals(1, h.combat().deaths[Combat.MELEE]);
    }

    @Test
    void slowsAndStunsFromTheProxyHoldTheBody() {
        VoxelTerrain t = HordeTest.ground(96, 32);
        HordeTuning tune = new HordeTuning();
        HordeDirector d = warm(t, tune, plain(t), new double[]{80.5, 64, 16.5});
        Horde h = d.horde;
        int free = h.add(20.5f, 64, 10.5f, 3L, 20), rooted = h.add(20.5f, 64, 22.5f, 3L, 20);
        h.setState(free, Horde.CHASE);
        h.setState(rooted, Horde.CHASE);
        h.setSlow(rooted, 0f);
        for (int i = 0; i < 40; i++) d.tick(0);
        assertTrue(h.x(h.index(free)) > 23, "the free one ran: " + h.x(h.index(free)));
        assertEquals(20.5, h.x(h.index(rooted)), 0.3, "the rooted one stood");
        int stunned = h.add(70.5f, 64, 16.5f, 4L, 20);
        h.setState(stunned, Horde.CHASE);
        h.stun(stunned, 30);
        int i = h.index(stunned);
        assertTrue(h.stunned(i));
        assertEquals(Combat.RECOVER, h.attackState(i), "no wind-up while stunned");
        float x0 = h.x(i);
        for (int k = 0; k < 20; k++) d.tick(0);
        assertEquals(x0, h.x(h.index(stunned)), 0.3, "stands while stunned");
    }

    // ---------------------------------------------------------------- elites

    /** A host that makes elites as records and hands them back on request. */
    static final class EliteHost implements HordeDirector.Host {
        final VoxelTerrain t;
        final List<long[]> made = new ArrayList<>();   // seed, agent id
        EliteHost(VoxelTerrain t) { this.t = t; }
        public boolean navAllowed(int cx, int cz) { return cx >= 0 && cz >= 0 && cx * 16 < t.sx && cz * 16 < t.sz; }
        @Override
        public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
            made.add(new long[]{seed, agentId, Float.floatToIntBits(x), Float.floatToIntBits(z)});
            return true;
        }
        @Override public int elitesNear(int player) { return made.size(); }
        @Override public int elites() { return made.size(); }
    }

    @Test
    void onlyAwakeEliteStrainsNearAPlayerBecomeEntities() {
        assertTrue(HordeDirector.eliteKind(kind(BloomStrain.BULWARK, 2, 1)));
        assertTrue(HordeDirector.eliteKind(kind(BloomStrain.QUILLGUNNER, 3, 1)));
        assertTrue(HordeDirector.eliteKind(kind(BloomStrain.WARD, 2, 1)));
        assertFalse(HordeDirector.eliteKind(kind(BloomStrain.WARD, 1, 1)), "Turned: no signature move yet");
        for (BloomStrain s : new BloomStrain[]{BloomStrain.DWELLER, BloomStrain.STACK, BloomStrain.BLIND})
            for (int st = 1; st <= 3; st++) assertFalse(HordeDirector.eliteKind(kind(s, st, 1)), s + " " + st);
        VoxelTerrain t = HordeTest.ground(96, 32);
        EliteHost host = new EliteHost(t);
        HordeDirector d = warm(t, new HordeTuning(), host, new double[]{10.5, 64, 16.5});
        Horde h = d.horde;
        List<Integer> common = new ArrayList<>();
        for (BloomStrain s : BloomStrain.values())
            for (int st = 1; st <= 3; st++) {
                long seed = kind(s, st, st * 31L + s.ordinal());
                int id = h.add(20.5f + common.size(), 64, 16.5f, seed, 20);
                h.setState(id, Horde.CHASE);
                if (!HordeDirector.eliteKind(seed)) common.add(id);
            }
        int sleeper = h.add(38.5f, 64, 24.5f, kind(BloomStrain.BULWARK, 3, 77), 20);   // 29 blocks: past waking by day
        h.setState(sleeper, Horde.REST);
        int farOne = h.add(80.5f, 64, 16.5f, kind(BloomStrain.BULWARK, 3, 78), 20);
        h.setState(farOne, Horde.CHASE);
        for (int i = 0; i < 5; i++) d.tick(0);
        assertEquals(6, host.made.size(), "the six awake elite-kind bodies (three strains x Rooted, Fruiting)");
        for (long[] m : host.made) assertTrue(HordeDirector.eliteKind(m[0]));
        for (int id : common) assertTrue(h.index(id) >= 0, "a common strain stays an agent");
        assertTrue(h.index(sleeper) >= 0, "asleep: no");
        assertTrue(h.index(farOne) >= 0, "past 32 blocks: no");
    }

    @Test
    void elitesAreCappedPerPlayerAndConservePopulation() {
        VoxelTerrain t = HordeTest.ground(96, 64);
        HordeTuning tune = new HordeTuning();
        EliteHost host = new EliteHost(t);
        HordeDirector d = warm(t, tune, host, new double[]{48.5, 64, 32.5});
        Horde h = d.horde;
        for (int k = 0; k < 20; k++) {
            int id = h.add(30.5f + k, 64, 40.5f, kind(BloomStrain.QUILLGUNNER, 2, k), 20);
            h.setState(id, Horde.CHASE);
        }
        long pop = d.population(0);
        for (int i = 0; i < 20; i++) d.tick(0);
        assertEquals(tune.eliteCap, host.made.size(), "six a player");
        assertEquals(pop, d.population(host.made.size()));
        // Handed back: agents again, the count unchanged.
        for (long[] m : new ArrayList<>(host.made)) {
            d.demote(Float.intBitsToFloat((int) m[2]), 64, Float.intBitsToFloat((int) m[3]), m[0], 20, 0f, false);
            host.made.remove(m);
        }
        assertEquals(pop, d.population(0));
        assertEquals(tune.eliteCap, d.elitesBack);
    }
}
