package com.jams.relicforge.core;

import com.jams.relicforge.core.interstice.IntersticeLayout;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.Stitches;
import com.jams.relicforge.core.interstice.StrandWeb;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Interstice's Strands, Seams and Stitches (Nether/End expansion 4.0-4.2). */
class IntersticeTest {
    private static final long SEED = 2024;

    /** Every block the layout puts in chunk (cx, cz), keyed "x,y,z". */
    private static Map<String, String> chunk(StrandWeb web, int cx, int cz) {
        Map<String, String> out = new HashMap<>();
        IntersticeLayout.drawChunk(web, cx, cz, new IntersticeLayout.Sink() {
            @Override
            public void cell(int x, int y, int z, int code) {
                out.put(x + "," + y + "," + z, "cell:" + code);
            }

            @Override
            public void block(int x, int y, int z, String state, boolean soft) {
                out.putIfAbsent(x + "," + y + "," + z, state);
            }
        });
        return out;
    }

    @Test
    void theKnotTiesEightStrandsOneOfThemTheAnnexAndOneTheOverworld() {
        StrandWeb web = StrandWeb.of(SEED);
        List<StrandWeb.Strand> tied = new ArrayList<>();
        for (StrandWeb.Strand s : web.strandsAround(0, 0, 1)) if (s.a.knot() || s.b.knot()) tied.add(s);
        assertEquals(8, tied.size());
        Set<Room> rooms = EnumSet.noneOf(Room.class);
        for (StrandWeb.Strand s : tied) rooms.add(s.room);
        assertTrue(rooms.contains(Room.ANNEX));
        assertTrue(rooms.contains(Room.OVERWORLD));
        assertEquals(1, tied.stream().filter(s -> s.room == Room.ANNEX).count());
    }

    @Test
    void nothingIsDrawnNearTheMainIsland() {
        StrandWeb web = StrandWeb.of(SEED);
        for (int cx = -17; cx <= 16; cx++) {
            for (int cz = -17; cz <= 16; cz++) {
                for (String k : chunk(web, cx, cz).keySet()) {
                    String[] p = k.split(",");
                    double x = Integer.parseInt(p[0]), z = Integer.parseInt(p[2]);
                    assertTrue(Math.sqrt(x * x + z * z) > StrandWeb.CLEAR, "block at " + k);
                }
            }
        }
    }

    @Test
    void chunksDrawOnlyInsideThemselvesAndTheSameEveryTime() {
        StrandWeb web = StrandWeb.of(SEED);
        StrandWeb.Strand s = web.strandsAround(0, 0, 1).stream().filter(t -> t.a.knot() || t.b.knot()).findFirst().orElseThrow();
        double[] p = s.point(0.5);
        int cx = Math.floorDiv((int) p[0], 16), cz = Math.floorDiv((int) p[2], 16);
        Map<String, String> once = chunk(web, cx, cz);
        assertFalse(once.isEmpty(), "a Strand's middle chunk holds some of it");
        assertEquals(once, chunk(StrandWeb.of(SEED), cx, cz));
        for (String k : once.keySet()) {
            String[] q = k.split(",");
            assertEquals(cx, Math.floorDiv(Integer.parseInt(q[0]), 16), k);
            assertEquals(cz, Math.floorDiv(Integer.parseInt(q[2]), 16), k);
        }
    }

    @Test
    void theAnnexHasOneRoadOutOfTheKnot() {
        StrandWeb web = StrandWeb.of(SEED);
        int annex = 0;
        for (StrandWeb.Strand s : web.strandsAround(0, 0, 2)) if (s.room == Room.ANNEX && (s.a.knot() || s.b.knot())) annex++;
        assertEquals(1, annex);
    }

    @Test
    void everySeamIsPlaceableAndHasAStitchOrTheAnnexGate() {
        StrandWeb web = StrandWeb.of(SEED);
        Set<Room> seen = EnumSet.noneOf(Room.class);
        Set<Long> ids = new HashSet<>();
        for (StrandWeb.Strand s : web.strandsAround(0, 0, 4)) {
            SeamPlan.Seam seam = SeamPlan.of(s);
            if (!seam.placeable() || !ids.add(seam.id())) continue;
            seen.add(seam.room());
            Map<Long, String> all = SeamPlan.all(seam, web.webSeed());
            boolean stitch = all.values().stream().anyMatch(v -> v.startsWith("relicforge:stitch["));
            boolean gate = all.values().stream().anyMatch(v -> v.startsWith("relicforge:breach_gate"));
            if (seam.room() == Room.ANNEX) assertTrue(gate && !stitch, "the Annex's Seam is a Breach Gate");
            else assertTrue(stitch && !gate, seam.room() + " Seam has a Stitch");
            // The island's top is level with the Strand's.
            assertEquals(seam.sy(), seam.top());
        }
        assertTrue(seen.size() >= 6, "several rooms' Seams near the Knot: " + seen);
    }

    @Test
    void codesRoundTrip() {
        for (Room r : Room.values()) {
            for (int t = 0; t < 4; t++) {
                int c = StrandWeb.code(StrandWeb.BINDING, r, t, true);
                assertEquals(StrandWeb.BINDING, StrandWeb.kind(c));
                assertEquals(r, StrandWeb.room(c));
                assertEquals(t, StrandWeb.twist(c));
                assertTrue(StrandWeb.alongZ(c));
            }
        }
    }

    @Test
    void stitchesOncePerDayAndPopOneByOne() {
        assertTrue(Stitches.mayCross(0, 5));
        assertFalse(Stitches.mayCross(5, 5));
        assertTrue(Stitches.mayCross(5, 6));
        assertEquals(0, Stitches.picked(Stitches.PICK_TICKS - 1));
        assertEquals(1, Stitches.picked(Stitches.PICK_TICKS));
        assertEquals(Stitches.STITCHES, Stitches.picked(10_000));
    }

    @Test
    void overworldArrivalsStayInsideTheWall() {
        assertArrayEquals(new int[] {200, -400}, Stitches.overworld(100, -200, 0));
        int[] in = Stitches.overworld(5000, 0, 3000);
        assertEquals(3000 - Stitches.WALL_MARGIN, in[0]);
        assertEquals(0, in[1]);
    }

    @Test
    void theSpiralNeverRepeatsAPlace() {
        Set<String> seen = new HashSet<>();
        for (int n = 0; n < 49; n++) {
            int[] p = Stitches.spiral(0, 0, n, 1);
            assertTrue(seen.add(p[0] + "," + p[1]), "repeat at " + n);
            assertTrue(Math.abs(p[0]) <= 3 && Math.abs(p[1]) <= 3);
        }
        assertNotNull(Stitches.spiral(4, 4, 0, 8));
    }
}
