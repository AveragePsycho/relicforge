package com.jams.relicforge.core;

import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.Pressure;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlenumMainsTest {
    static final long SEED = 0x1234ABCDL;

    /** Every chunk in a square, drawn into one map (last write wins, as the feature does). */
    static Map<Long, Mains.Part> draw(int cx0, int cz0, int n) {
        Map<Long, Mains.Part> out = new HashMap<>();
        for (int cx = cx0; cx < cx0 + n; cx++) {
            for (int cz = cz0; cz < cz0 + n; cz++) {
                final int fcx = cx, fcz = cz;
                Mains.slice(SEED, cx, cz, (x, y, z, p, f) -> {
                    assertTrue(x >> 4 == fcx && z >> 4 == fcz, "a chunk only draws its own columns");
                    assertTrue(y > 30 && y < 120, "between the lava sea and the roof: " + y);
                    out.put(key(x, y, z), p);
                });
            }
        }
        return out;
    }

    static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) y << 20) ^ (z & 0xFFFFF);
    }

    @Test
    void theGridHasMainsAndJunctions() {
        int edges = 0, junctions = 0;
        for (int i = -10; i < 10; i++) {
            for (int j = -10; j < 10; j++) {
                if (Mains.present(SEED, new Mains.Edge(0, i, j))) edges++;
                if (Mains.junction(SEED, i, j)) junctions++;
            }
        }
        assertTrue(edges > 200 && edges < 300, "about 62% of 400 row stretches: " + edges);
        assertTrue(junctions > 300, "most grid points have a junction: " + junctions);
    }

    @Test
    void edgeIdsRoundTrip() {
        for (Mains.Edge e : new Mains.Edge[] {new Mains.Edge(0, -3, 7), new Mains.Edge(1, 12, -40), new Mains.Edge(1, -1, -1)}) {
            assertEquals(e, Mains.Edge.of(e.id()));
        }
    }

    @Test
    void aMainIsAHollowOctagonWithAHatchAndGauges() {
        // Find a present row stretch and draw the chunks over its middle.
        Mains.Edge e = null;
        for (int i = 0; e == null; i++) if (Mains.present(SEED, new Mains.Edge(0, i, 0))) e = new Mains.Edge(0, i, 0);
        Mains.Line r = Mains.row(SEED, 0);
        int midX = (Mains.pointX(SEED, e.i()) + Mains.pointX(SEED, e.i() + 1)) / 2;
        Map<Long, Mains.Part> world = draw((midX >> 4) - 3, (r.at() >> 4) - 1, 6);
        // Across the middle: shell top and bottom, hollow inside.
        int x = midX;
        while (Math.floorMod(x, Mains.BAND) == 0) x++;
        assertEquals(Mains.Part.AIR, world.get(key(x, r.y(), r.at())));
        assertNotNull(world.get(key(x, r.y() + r.half(), r.at())), "roof");
        assertEquals(Mains.Part.SEAM, world.get(key(x, r.y() - r.half(), r.at())), "the lit seam down the floor's middle");
        int hatches = 0, gauges = 0;
        for (Mains.Part p : world.values()) {
            if (p == Mains.Part.HATCH) hatches++;
            if (p == Mains.Part.GAUGE) gauges++;
        }
        assertTrue(hatches >= 2, "hatches every 32: " + hatches);
        assertTrue(gauges >= 3, "gauges every 24: " + gauges);
        // The hatch is what a Tap finds its Main by.
        for (Map.Entry<Long, Mains.Part> en : world.entrySet()) {
            if (en.getValue() != Mains.Part.HATCH) continue;
            long k = en.getKey();
            int hx = (int) (k >> 40), hy = (int) ((k >> 20) & 0xFFFFF), hz = r.at();
            Mains.Edge found = Mains.edgeAt(SEED, hx, hy, hz);
            if (found != null) assertEquals(e.axis(), found.axis());
        }
        // Its gauges are where the readout looks for them.
        for (int[] g : Mains.gauges(SEED, e)) {
            if (g[0] >> 4 < (midX >> 4) - 3 || g[0] >> 4 >= (midX >> 4) + 3) continue;
            assertEquals(Mains.Part.GAUGE, world.get(key(g[0], g[1], g[2])), "gauge at " + g[0]);
        }
    }

    @Test
    void chunksAgreeAtTheirSeams() {
        // Drawing a region twice from different chunk origins gives the same blocks where they overlap.
        Map<Long, Mains.Part> a = draw(-8, -8, 12), b = draw(-4, -4, 12);
        int compared = 0;
        for (Map.Entry<Long, Mains.Part> en : b.entrySet()) {
            long k = en.getKey();
            int x = (int) (k >> 40), z = (int) (k << 44 >> 44);
            if ((x >> 4) >= 4 || (z >> 4) >= 4) continue;
            assertEquals(a.get(k), en.getValue());
            compared++;
        }
        assertTrue(compared > 0);
    }

    @Test
    void nearestRoofFindsAMain() {
        int[] roof = Mains.nearestRoof(SEED, 0, 0, 400);
        assertNotNull(roof);
        assertTrue(roof[1] > Mains.LOW && roof[1] < Mains.HIGH + 10);
    }

    @Test
    void edgesNearFindTheMainYouStandOn() {
        int[] roof = Mains.nearestRoof(SEED, 0, 0, 400);
        Mains.Edge on = Mains.edgeAt(SEED, roof[0], roof[1] - 1, roof[2]);
        assertNotNull(on, "the roof's top block is the shell");
        assertTrue(Mains.edgesNear(SEED, roof[0], roof[2], 16).contains(on));
        assertTrue(Mains.edgesNear(SEED, roof[0], roof[2], 16).size() <= 4);
    }

    @Test
    void pressureSettlesWithTaps() {
        // One Tap: the Main settles where it regrows what the Tap draws, near 60.
        double p = 100;
        for (int s = 0; s < 200_000; s++) p = Pressure.drawn(Pressure.regrown(p, 20), Pressure.tapFlow(p));
        assertEquals(60, p, 2);
        // Two: lower, but about the same Mana a second between them.
        double q = 100;
        for (int s = 0; s < 200_000; s++) q = Pressure.drawn(Pressure.regrown(q, 20), 2 * Pressure.tapFlow(q));
        assertEquals(3, 2 * Pressure.tapFlow(q), 0.2);
        assertEquals(4, Pressure.band(95));
        assertEquals(0, Pressure.band(5));
    }
}
