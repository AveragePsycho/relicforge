package com.jams.relicforge.core;

import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.core.plenum.ValvePuzzle;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlenumHallsTest {
    static final long SEED = 0x1234ABCDL;

    static ValveHalls.Hall someHall() {
        for (int i = -20; i < 20; i++) {
            for (int j = -20; j < 20; j++) {
                for (int axis = 0; axis < 2; axis++) {
                    ValveHalls.Hall h = ValveHalls.of(SEED, new Mains.Edge(axis, i, j));
                    if (h != null && h.rooms() >= 4) return h;
                }
            }
        }
        throw new AssertionError("no hall");
    }

    static Map<Long, ValveHalls.Part> draw(ValveHalls.Hall h) {
        Map<Long, ValveHalls.Part> out = new HashMap<>();
        for (int cx = (h.x() - 8) >> 4; cx <= (h.x() + 8) >> 4; cx++) {
            for (int cz = (h.z() - 8) >> 4; cz <= (h.z() + 8) >> 4; cz++) {
                final int fcx = cx, fcz = cz;
                ValveHalls.slice(SEED, cx, cz, (x, y, z, p, f, e) -> {
                    assertTrue(x >> 4 == fcx && z >> 4 == fcz, "a chunk only draws its own columns");
                    assertTrue(y >= ValveHalls.INC_MIN - 1, "over the lava sea: " + y);
                    out.put(PlenumMainsTest.key(x, y, z), p);
                });
            }
        }
        return out;
    }

    @Test
    void hallsAreRareAndHangUnderTheirMain() {
        int edges = 0, halls = 0;
        for (int i = -15; i < 15; i++) {
            for (int j = -15; j < 15; j++) {
                Mains.Edge e = new Mains.Edge(0, i, j);
                if (!Mains.present(SEED, e)) continue;
                edges++;
                ValveHalls.Hall h = ValveHalls.of(SEED, e);
                if (h == null) continue;
                halls++;
                Mains.Line l = Mains.lineOf(SEED, e);
                assertEquals(l.y() - l.half() - 1, h.top(), "just under the Main's floor");
                assertTrue(h.rooms() >= 3 && h.rooms() <= 5);
                assertTrue(h.bottom() >= ValveHalls.FLOOR_MIN);
                assertEquals(e, Mains.edgeAt(SEED, h.x(), h.top() + 1, h.z()), "its shaft opens into its own Main");
            }
        }
        assertTrue(halls > 0 && halls < edges / 3, halls + " of " + edges);
    }

    @Test
    void theHallHasItsWheelsSealAndCache() {
        ValveHalls.Hall h = someHall();
        Map<Long, ValveHalls.Part> w = draw(h);
        for (int i = 0; i < h.valves(); i++) {
            int[] v = h.valve(i), g = h.gauge(i);
            assertEquals(ValveHalls.Part.VALVE, w.get(PlenumMainsTest.key(v[0], v[1], v[2])), "wheel " + i);
            assertEquals(ValveHalls.Part.GAUGE, w.get(PlenumMainsTest.key(g[0], g[1], g[2])), "gauge " + i);
            assertEquals(i, h.wheelAt(v[0], v[1], v[2]));
        }
        int[] m = h.valve(ValveHalls.MASTER), s = h.seal(), c = h.cache();
        assertEquals(ValveHalls.Part.VALVE, w.get(PlenumMainsTest.key(m[0], m[1], m[2])));
        assertEquals(ValveHalls.MASTER, h.wheelAt(m[0], m[1], m[2]));
        assertEquals(ValveHalls.Part.SEAL, w.get(PlenumMainsTest.key(s[0], s[1], s[2])));
        assertEquals(ValveHalls.Part.CACHE, w.get(PlenumMainsTest.key(c[0], c[1], c[2])));
        assertEquals(h.edge(), ValveHalls.at(SEED, c[0], c[1], c[2]).edge());
        // The control room is sealed: casing all round it but the seal (and the ladder down into the Incinerator, sealed in turn).
        int top = h.floor(h.rooms() - 2), bot = h.floor(h.rooms() - 1);
        for (int a = -ValveHalls.HALF; a <= ValveHalls.HALF; a++) {
            for (int b = -ValveHalls.HALF; b <= ValveHalls.HALF; b++) {
                for (int y = bot; y <= top; y++) {
                    boolean shell = y == bot || y == top || Math.abs(a) == ValveHalls.HALF || Math.abs(b) == ValveHalls.HALF;
                    if (!shell) continue;
                    ValveHalls.Part p = w.get(PlenumMainsTest.key(h.bx(a, b), y, h.bz(a, b)));
                    boolean down = p == ValveHalls.Part.LADDER && y == bot && h.incinerator();
                    assertTrue(down || p == ValveHalls.Part.CASING || p == ValveHalls.Part.SEAL || p == ValveHalls.Part.GAUGE, a + "," + y + "," + b + ": " + p);
                }
            }
        }
    }

    @Test
    void everyPuzzleCanBeSolvedWithoutVenting() {
        for (long s = 0; s < 300; s++) {
            for (int v = 3; v <= 4; v++) {
                ValvePuzzle p = ValvePuzzle.of(s, v);
                assertFalse(p.solved(0));
                assertFalse(p.vents(0));
                int n = p.turnsToSolve();
                assertTrue(n >= 2, "seed " + s);
            }
        }
        ValvePuzzle p = ValvePuzzle.of(7, 4);
        // A turn that vents snaps back.
        for (int open = 0; open < 16; open++) {
            for (int i = 0; i < 4; i++) {
                int after = p.turn(open, i);
                if (p.vents(open ^ (1 << i))) assertEquals(open, after);
                else assertEquals(open ^ (1 << i), after);
            }
        }
    }
}
