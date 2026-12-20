package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.HordeDirector;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.core.horde.VoxelTerrain;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Jams 2026-12-20: Bloomed streaming into the sky while he flew 40 blocks over a hilltop crowd. A hunting crowd under a
 * hovering, circling prey, heaps on, through the whole server-to-client path (HordeWire as HordeService sends it, gone
 * ids, heap roles, CrowdBodies playback): no body in the sim stands far over its ground, and no drawn body is ever more
 * than 2 blocks from where the sim had it lately. Guards the sim, the wire and playback; the GPU path draws what
 * playback gives it.
 */
class HordeFlyingPreyTest {

    static final int S = 96;

    static VoxelTerrain hill() {
        VoxelTerrain t = new VoxelTerrain(0, 60, 0, S, 40, S);
        Random r = new Random(7);
        for (int x = 0; x < S; x++)
            for (int z = 0; z < S; z++) {
                double d = Math.hypot(x - 48, z - 48);
                t.fill(x, 60, z, x, 63 + (int) Math.max(0, Math.min(16, (40 - d) / 2.2)), z, true);
            }
        // Blocks on the slopes: walls to heap at and climb.
        for (int b = 0; b < 14; b++) {
            int bx = 10 + r.nextInt(70), bz = 10 + r.nextInt(70), w = 3 + r.nextInt(5), h = 2 + r.nextInt(5);
            for (int x = bx; x < bx + w && x < S; x++)
                for (int z = bz; z < bz + w && z < S; z++) {
                    int top = top(t, x, z);
                    t.fill(x, top + 1, z, x, top + h, z, true);
                }
        }
        return t;
    }

    static int top(VoxelTerrain t, int x, int z) {
        int y = 60;
        while (y < 99 && t.solid(x, y + 1, z)) y++;
        return y;
    }

    @Test
    void aCrowdUnderAFlyingPreyStaysOnTheGroundAndIsDrawnWhereItIs() {
        VoxelTerrain t = hill();
        HordeTuning tune = new HordeTuning();
        HordeDirector d = HordeTest.director(t, tune, null);
        d.horde.heapRoles = true;
        double py = 120;
        d.setPlayers(new double[]{48.5, py, 48.5}, 1);
        for (int i = 0; i < 60; i++) d.tick(1);
        HordeTest.fill(d, new Random(2), 2, 2, 93, 93, 400);
        Horde h = d.horde;
        CrowdBodies b = new CrowdBodies();
        HashSet<Integer> onClient = new HashSet<>(), seeded = new HashSet<>();
        HashMap<Integer, ArrayDeque<float[]>> past = new HashMap<>();
        HordeWire wire = new HordeWire();
        float highest = 0, worst = 0;
        String highAt = "", worstAt = "";
        int drawn = 0, roles = 0;
        for (int k = 0; k < 1500; k++) {
            double a = k * 0.01, px = 48.5 + 10 * Math.cos(a), pz = 48.5 + 10 * Math.sin(a);
            d.setPlayers(new double[]{px, py, pz}, 1);
            d.tick(1);
            int tick = k + 1;
            for (int i = 0; i < h.size(); i++) {
                float x = h.x(i), y = h.y(i), z = h.z(i);
                float up = y - (top(t, (int) Math.floor(x), (int) Math.floor(z)) + 1);
                if (up > highest) { highest = up; highAt = String.format("tick %d body %d role %d at %.1f %.1f %.1f", tick, h.id(i), h.pileRole(i), x, y, z); }
                if (h.pileRole(i) >= 0) roles++;
                ArrayDeque<float[]> q = past.computeIfAbsent(h.id(i), u -> new ArrayDeque<>());
                q.addLast(new float[]{x, y, z});
                if (q.size() > 30) q.removeFirst();
            }
            // As HordeService.send: near bodies every 4 ticks, far ones every 10, gone when out of range.
            boolean nearTick = tick % HordeWire.NEAR_EVERY == 0, farTick = tick % HordeWire.FAR_EVERY == 0;
            if (nearTick || farTick) {
                long[] near = new long[h.size()];
                int c = 0;
                for (int i = 0; i < h.size(); i++) {
                    double dx = h.x(i) - px, dz = h.z(i) - pz, d2 = dx * dx + dz * dz;
                    if (d2 <= tune.flowRadius * tune.flowRadius) near[c++] = (long) (Math.sqrt(d2) * 64) << 32 | h.id(i);
                }
                Arrays.sort(near, 0, c);
                HashSet<Integer> visible = new HashSet<>();
                int[] ids = new int[c];
                int m = 0;
                for (int q = 0; q < c; q++) {
                    int id = (int) near[q];
                    visible.add(id);
                    boolean isNear = (near[q] >>> 32) < HordeWire.NEAR * 64L;
                    if (isNear ? nearTick : farTick || !onClient.contains(id)) ids[m++] = id;
                }
                Arrays.sort(ids, 0, m);
                List<Integer> gone = new ArrayList<>();
                for (int id : onClient) if (!visible.contains(id)) gone.add(id);
                wire.reset();
                wire.write((int) Math.floor(px), (int) Math.floor(pz), tick, h, ids, m, seeded::contains);
                for (int q = 0; q < m; q++) { seeded.add(ids[q]); onClient.add(ids[q]); }
                for (int id : gone) {
                    onClient.remove(id);
                    seeded.remove(id);
                    int s = b.slot(id);
                    if (s >= 0) b.remove(s);
                }
                // As HordeClient.receive.
                HordeWire.Snapshot s = HordeWire.read(wire.bytes());
                b.clock(s.tick, tick);
                for (int q = 0; q < s.n; q++) {
                    int slot = b.slot(s.id[q]);
                    if (slot < 0) {
                        boolean isNear = Math.hypot(s.x[q] - px, s.z[q] - pz) < HordeWire.NEAR;
                        slot = b.add(s.id[q], (isNear ? HordeWire.NEAR_EVERY : HordeWire.FAR_EVERY) + 1.5f);
                    }
                    b.sample(slot, s.tick, s.x[q], s.y[q], s.z[q], s.yaw[q]);
                    boolean hunting = s.state[q] == Horde.CHASE;
                    b.pileSample(slot, s.tick, hunting ? s.act[q] - 1 : -1);
                }
            }
            for (float f = 0; f < 1; f += 0.5f)
                for (int sl = 0; sl < b.n; sl++) {
                    b.play(sl, tick + f);
                    ArrayDeque<float[]> q = past.get(b.id[sl]);
                    if (q == null) continue;
                    double best = Double.MAX_VALUE;
                    for (float[] p : q)
                        best = Math.min(best, Math.sqrt(sq(p[0] - b.px[sl]) + sq(p[1] - b.py[sl]) + sq(p[2] - b.pz[sl])));
                    drawn++;
                    if (best > worst) {
                        worst = (float) best;
                        worstAt = String.format("tick %d body %d drawn at %.1f %.1f %.1f", tick, b.id[sl], b.px[sl], b.py[sl], b.pz[sl]);
                    }
                }
        }
        System.out.printf("flying prey: highest body %.1f over its ground (%s); worst drawn %.2f from its path (%s); %d draws, %d role-ticks%n",
                highest, highAt, worst, worstAt, drawn, roles);
        assertTrue(roles > 0, "no heaps formed: the scenario doesn't test the heap roles");
        // A heap's top layer and a crest's lift: about 8 over the cell's ground at most.
        assertTrue(highest < 9, "a body far over its ground: " + highest + " (" + highAt + ")");
        assertTrue(worst < 2, "a body drawn away from where the sim had it: " + worst + " (" + worstAt + ")");
    }

    private static double sq(double v) {
        return v * v;
    }
}
