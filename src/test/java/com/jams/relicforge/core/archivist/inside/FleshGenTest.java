package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;

/**
 * Ring one's generator draws the seeded layout (G1A-G3A): sampled columns of every district, for several world seeds,
 * show the layout's ground (floor, tissue masses, gates, crust walls, canals, cysts, pits, the rift and its bridge) and
 * its organs at their sockets; the obstacles change as the fight does (gates on the beat, crust burnt, cysts burst); and
 * every scar pit can be climbed out of.
 */
class FleshGenTest {
    static final long[] SEEDS = {0, 20261020L, 5, -77777777777L};
    static final int F = RingPlan.FLOOR;

    @AfterAll
    static void back() {
        RingLayouts.seed(0);
    }

    /** What the generator puts at (x, y, z), and its tag. */
    static int tag(int x, int y, int z, InsidePlan.View v) {
        int[] out = {-1};
        InsidePlan.fill(x, z, 1, 1, y, y + 1, v, (bx, by, bz, f, t) -> out[0] = t);
        return out[0];
    }

    static class Fresh implements InsidePlan.View {
        public boolean clean(int d) { return false; }
        public boolean doorOpen(int d) { return false; }
        public int battery(int d, int i) { return 0; }
        public boolean spawnerClean(int d, int i) { return false; }
        public boolean eyeOpen(int d) { return false; }
        public int well(int d, int i) { return 2; }
        public boolean padLit(int d) { return false; }
    }

    /** Everything changed: gates open, every crust wall burnt, every cyst burst, every bridge up. */
    static final InsidePlan.View CHANGED = new Fresh() {
        @Override public boolean gatesOpen(int d) { return true; }
        @Override public boolean crustBurnt(int d, int w) { return true; }
        @Override public boolean cystBurst(int d, int i) { return true; }
        @Override public boolean bridge(int d) { return true; }
    };

    static final Set<Fill> SKIN = EnumSet.of(Fill.TISSUE, Fill.VEIN, Fill.CRUST);

    @Test
    void theGeneratorDrawsTheLayoutsGround() {
        InsidePlan.View fresh = InsidePlan.FRESH;
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            int[] seen = new int[Ground.values().length];
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                FleshPlan.District m = FleshPlan.of(d);
                int s = RingPlan.start(d);
                for (int l = RingPlan.BULKHEAD_THICK; l < m.len; l++) {
                    for (int z = -RingPlan.HALF; z < RingPlan.HALF; z++) {
                        // a sparse sweep, but every block of the rarer obstacles
                        Ground g = m.ground(l, z);
                        boolean rare = g != Ground.FLOOR && g != Ground.WALL;
                        if (!rare && (l * 7 + z * 3) % 23 != 0) continue;
                        if (!rare && (l + z) % 3 != 0 && g != Ground.FLOOR) continue;
                        int x = s + l;
                        String at = "seed " + seed + " district " + d + " (" + l + ", " + z + ") " + g;
                        seen[g.ordinal()]++;
                        switch (g) {
                            case FLOOR -> {
                                if (nearOrgan(m, l, z)) continue;
                                int top = InsidePlan.top(x, z);
                                assertTrue(SKIN.contains(InsidePlan.at(x, top, z, fresh)), at + ": the floor's skin");
                                assertNull(InsidePlan.at(x, top + 1, z, fresh), at + ": open over the floor");
                                Fill over = InsidePlan.at(x, top + 6, z, fresh);
                                assertTrue(over == null || over == Fill.VEIN_WALL, at + ": open over the floor (but for a vein climbing a mass's face)");
                            }
                            case WALL -> {
                                Fill f = InsidePlan.at(x, F + 5, z, fresh);
                                assertNotNull(f, at + ": a tissue mass stands");
                                assertEquals(Fill.BARRIER, InsidePlan.at(x, F + FleshPlan.MASS + 2, z, fresh), at + ": barred over the mass");
                            }
                            case GATE -> {
                                int gi = m.gate(l, z);
                                assertTrue(gi >= 0, at);
                                boolean leaf = m.leaf(gi, l);
                                if (leaf) assertEquals(Fill.DOOR_LID, InsidePlan.at(x, F + 3, z, fresh), at + ": a shut gate's leaf");
                                else assertNull(InsidePlan.at(x, F + 3, z, fresh), at + ": the way through either side of the leaf");
                                assertNull(InsidePlan.at(x, F + 3, z, CHANGED), at + ": an open gate");
                                assertNotNull(InsidePlan.at(x, F + FleshPlan.GATE_H + 2, z, fresh), at + ": the wall over the gate");
                            }
                            case CRUST -> {
                                Fill f = InsidePlan.at(x, F + 2, z, fresh);
                                assertTrue(f == Fill.CRUST || f == Fill.VEIN, at + ": the crust wall stands");
                                assertEquals(Fill.BARRIER, InsidePlan.at(x, F + FleshPlan.CRUST_LOW + 4, z, fresh), at + ": barred over the crust");
                                assertNull(InsidePlan.at(x, F + 2, z, CHANGED), at + ": burnt through");
                                assertEquals(Fill.CRUST, InsidePlan.at(x, F, z, CHANGED), at + ": its scorch");
                            }
                            case CANAL, CANAL_BACK -> {
                                assertEquals(Fill.CANAL, InsidePlan.at(x, F, z, fresh), at);
                                assertEquals(g == Ground.CANAL ? 0 : 1, tag(x, F, z, fresh), at + ": its way");
                                assertNull(InsidePlan.at(x, F + 1, z, fresh), at);
                                assertEquals(g == Ground.CANAL ? 1 : -1, FleshPlan.current(x, z), at);
                            }
                            case CYST -> {
                                assertEquals(Fill.CYST, InsidePlan.at(x, F + 1, z, fresh), at + ": a whole cyst");
                                assertEquals(0, tag(x, F, z, fresh));
                                // the top of its stack wears a dome (or, on the patch's edge, a low blister); under it, skin
                                int h = InsidePlan.at(x, F + 2, z, fresh) == Fill.CYST ? 2 : 1;
                                int ci = m.cyst(l, z);
                                boolean edge = m.cyst(l - 1, z) != ci || m.cyst(l + 1, z) != ci || m.cyst(l, z - 1) != ci || m.cyst(l, z + 1) != ci;
                                assertEquals(edge ? 2 : 1, Looks.cystBlister(tag(x, F + h, z, fresh)), at + ": its top");
                                if (h == 2) assertEquals(0, Looks.cystBlister(tag(x, F + 1, z, fresh)), at + ": skin under its top");
                                assertNull(InsidePlan.at(x, F + h + 1, z, fresh), at + ": open over it");
                                assertNull(InsidePlan.at(x, F + 1, z, CHANGED), at + ": burst");
                                assertEquals(1, tag(x, F, z, CHANGED), at + ": its husk");
                            }
                            case PIT -> {
                                int depth = m.pitDepth(l, z);
                                assertTrue(depth >= 0 && depth <= FleshPlan.PIT_DEPTH, at);
                                assertNotNull(InsidePlan.at(x, F - depth, z, fresh), at + ": the pit's floor");
                                for (int y = F - depth + 1; y <= F + 2; y++) assertNull(InsidePlan.at(x, y, z, fresh), at + ": open over the pit at " + y);
                                assertEquals(F - depth, InsidePlan.top(x, z));
                            }
                            case RIFT, BRIDGE -> {
                                if (m.lip(l, z)) {
                                    assertEquals(Fill.RIFT_LIP, InsidePlan.at(x, F - 1, z, fresh), at + ": the lip");
                                    continue;
                                }
                                for (int y = InsidePlan.BASE; y <= F + 2; y++) assertNull(InsidePlan.at(x, y, z, fresh), at + ": open to the dark at " + y);
                                if (g == Ground.BRIDGE) assertEquals(Fill.BRIDGE, InsidePlan.at(x, F, z, CHANGED), at + ": the bridge up");
                                else assertNull(InsidePlan.at(x, F, z, CHANGED), at + ": no bridge here");
                            }
                            default -> {}
                        }
                    }
                }
            }
            for (Ground g : new Ground[] {Ground.FLOOR, Ground.WALL}) assertTrue(seen[g.ordinal()] > 100, "seed " + seed + " sampled " + g);
        }
    }

    static boolean nearOrgan(FleshPlan.District m, int l, int z) {
        for (Spot s : m.layout.spots) if (Math.hypot(l + 0.5 - s.l(), z + 0.5 - s.z()) < s.radius() + 2.5) return true;
        return false;
    }

    @Test
    void organsStandInTheirSockets() {
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (RingPlan.Feature f : RingPlan.features()) {
                int x = f.r(), z = f.z(), top = InsidePlan.top(x, z);
                String at = "seed " + seed + " " + f;
                switch (f.kind()) {
                    case DOOR -> assertEquals(Fill.DOOR_LID, InsidePlan.at(x, F + 1 + RingPlan.DOOR_R, z + 2, InsidePlan.FRESH), at);
                    case SOCKET -> {
                        Fill c = InsidePlan.at(x, F, z, InsidePlan.FRESH);
                        assertTrue(c == Fill.SOCKET_SEAM || c == Fill.SOCKET_LID, at);
                        assertEquals(Fill.SOCKET_RIM, InsidePlan.at(x + RingPlan.SOCKET_R, F + 1, z, InsidePlan.FRESH), at);
                    }
                    case BATTERY -> assertEquals(Fill.BATTERY_CORE, InsidePlan.at(x, top + 3, z, InsidePlan.FRESH), at);
                    case SPAWNER -> assertEquals(Fill.MARROW_CORE, InsidePlan.at(x, top + 2, z, InsidePlan.FRESH), at);
                    case WELL -> assertEquals(Fill.FONT, InsidePlan.at(x, F, z, InsidePlan.FRESH), at);
                    case PAD -> assertEquals(Fill.PAD_CORE, InsidePlan.at(x, F, z, InsidePlan.FRESH), at);
                    default -> {}
                }
            }
        }
    }

    @Test
    void everyScarPitCanBeClimbedOutOf() {
        for (long seed : SEEDS) {
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                FleshPlan.District m = FleshPlan.of(RingLayouts.of(seed, 1, d));
                int s = RingPlan.start(d), n = m.len * m.half * 2;
                boolean[] done = new boolean[n];
                for (int l = 0; l < m.len; l++) {
                    for (int z = -m.half; z < m.half; z++) {
                        if (m.ground(l, z) != Ground.PIT || m.pitDepth(l, z) < FleshPlan.PIT_DEPTH || done[(l * m.half * 2) + z + m.half]) continue;
                        // from the pit's floor, climbing a block at a time, out onto the floor round it
                        boolean[] seen = new boolean[n];
                        ArrayDeque<int[]> q = new ArrayDeque<>();
                        q.add(new int[] {l, z});
                        seen[l * m.half * 2 + z + m.half] = true;
                        boolean out = false;
                        while (!q.isEmpty() && !out) {
                            int[] c = q.poll();
                            int h = height(m, s, c[0], c[1]);
                            if (m.ground(c[0], c[1]) == Ground.PIT && m.pitDepth(c[0], c[1]) == FleshPlan.PIT_DEPTH) done[c[0] * m.half * 2 + c[1] + m.half] = true;
                            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                            for (int[] dd : dirs) {
                                int nl = c[0] + dd[0], nz = c[1] + dd[1];
                                if (!m.in(nl, nz) || seen[nl * m.half * 2 + nz + m.half]) continue;
                                Ground g = m.ground(nl, nz);
                                if (g != Ground.PIT && g != Ground.FLOOR) continue;
                                if (height(m, s, nl, nz) - h > 1) continue;
                                if (g == Ground.FLOOR) { out = true; break; }
                                seen[nl * m.half * 2 + nz + m.half] = true;
                                q.add(new int[] {nl, nz});
                            }
                        }
                        assertTrue(out, "seed " + seed + " district " + d + ": the scar pit at (" + l + ", " + z + ") has no way out");
                    }
                }
            }
        }
    }

    static int height(FleshPlan.District m, int s, int l, int z) {
        return m.ground(l, z) == Ground.PIT ? F - m.pitDepth(l, z) : F + RingPlan.fold(RingPlan.wrap(s + l), z);
    }

    @Test
    void theGatesGoByTheBeatAndCrustAndCystsAreKept() {
        int open = 0;
        for (long t = 0; t < FleshPlan.BEAT; t++) if (FleshPlan.gatesOpen(t)) open++;
        assertEquals(FleshPlan.BEAT_OPEN, open);
        assertTrue(FleshPlan.gatesOpen(0) && !FleshPlan.gatesOpen(FleshPlan.BEAT_OPEN) && FleshPlan.gatesOpen(FleshPlan.BEAT * 7L));

        FleshProgress p = new FleshProgress();
        double used = 0;
        FleshProgress.Poured r = null;
        for (int i = 0; i < 40 && (r == null || !r.burnt()); i++) {
            r = p.pourCrust(2, 1, InsideRules.POUR);
            used += r.used();
        }
        assertTrue(r.burnt());
        assertEquals(FleshPlan.CRUST, used, 1e-9);
        assertTrue(p.burnt(2, 1));
        assertFalse(p.burnt(2, 0));
        assertEquals(0, p.pourCrust(2, 1, 1).used(), "a burnt wall takes no more");

        assertTrue(p.burstCyst(4, 7, 100));
        assertFalse(p.burstCyst(4, 7, 150), "a burst cyst can't burst again");
        assertTrue(p.burst(4, 7, 100 + FleshPlan.CYST_REGROW - 1));
        assertEquals(0, p.regrow(100 + FleshPlan.CYST_REGROW - 1).length);
        assertEquals(1, p.regrow(100 + FleshPlan.CYST_REGROW).length, "it grows back");
        assertFalse(p.burst(4, 7, 100 + FleshPlan.CYST_REGROW));

        FleshProgress c = p.copy();
        p.reset();
        assertFalse(p.burnt(2, 1));
        assertTrue(c.burnt(2, 1), "a copy keeps its own");
    }

    @Test
    void obstaclesAreFoundAsTheLayoutRolledThem() {
        for (long seed : SEEDS) {
            for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                var L = RingLayouts.of(seed, 1, d);
                FleshPlan.District m = FleshPlan.of(L);
                int crust = 0, gates = 0;
                for (var o : L.obstacles) {
                    if (o.type().equals("crust wall")) crust++;
                    if (o.type().equals("sphincter gate")) gates++;
                }
                assertEquals(crust, m.walls.size());
                assertEquals(gates, m.gates.size());
                assertTrue(m.cysts.size() <= FleshPlan.MAX_CYSTS);
                for (int l = 0; l < m.len; l++) {
                    for (int z = -m.half; z < m.half; z++) {
                        Ground g = m.ground(l, z);
                        if (g == Ground.CRUST) assertTrue(m.wall(l, z) >= 0, "every crust block is a wall's");
                        if (g == Ground.GATE) assertTrue(m.gate(l, z) >= 0, "every gate block is a gate's");
                        if (g == Ground.CYST) assertTrue(m.cyst(l, z) >= 0 || m.cysts.size() == FleshPlan.MAX_CYSTS, "every cyst block is a cyst's");
                    }
                }
            }
        }
    }
}
