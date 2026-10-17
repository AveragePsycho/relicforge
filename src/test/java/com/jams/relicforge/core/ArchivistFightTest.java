package com.jams.relicforge.core;

import com.jams.relicforge.core.archivist.fight.Bleed;
import com.jams.relicforge.core.archivist.fight.CoreShape;
import com.jams.relicforge.core.archivist.fight.CrackShape;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.core.archivist.fight.Rewind;
import com.jams.relicforge.core.archivist.fight.Slab;
import com.jams.relicforge.core.archivist.fight.Station;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchivistFightTest {
    @Test
    void journalKeysRoundTrip() {
        for (int y : new int[]{-64, -1, 0, 63, 319, 2047, -2048}) {
            int k = Rewind.key(7, y, 13);
            assertEquals(7, Rewind.x(k));
            assertEquals(13, Rewind.z(k));
            assertEquals(y, Rewind.y(k));
        }
        assertTrue(Rewind.compare(Rewind.key(15, 3, 15), Rewind.key(0, 4, 0)) < 0, "bottom up");
    }

    @Test
    void rewindKeepsWhatPlayersBuilt() {
        assertTrue(Rewind.restore(true, false), "still the fight's work");
        assertTrue(Rewind.restore(false, true), "a player mined the fight's block, or water ran in");
        assertFalse(Rewind.restore(false, false), "a player built here since");
    }

    @Test
    void coresAreRaggedBowls() {
        CoreShape c = CoreShape.pick(100, -40, 12345L, 0.5);
        assertTrue(c.radius() >= CoreShape.MIN_RADIUS && c.radius() <= CoreShape.MAX_RADIUS);
        assertTrue(c.depthAt(100, -40) >= c.depth() / 2, "deepest near the middle");
        assertEquals(0, c.depthAt(100 + c.radius() * 2, -40), "nothing far outside");
        int[] box = c.box();
        int in = 0;
        for (int x = box[0]; x <= box[2]; x++) for (int z = box[1]; z <= box[3]; z++) if (c.depthAt(x, z) > 0) in++;
        assertTrue(Math.abs(in - c.columns()) < c.columns() * 0.4, "about a disc: " + in + " vs " + c.columns());
    }

    @Test
    void tonguesRunInlandFromTheWall() {
        Bleed b = Bleed.tongue(15000, 0, 77L);
        assertEquals(Bleed.TONGUE, b.kind());
        // just inside the wall on the +x axis is the tongue's root; not yet past where it has reached
        assertTrue(b.inside(14995, 0, 50) < 1);
        assertTrue(b.inside(14800, 0, 50) > 1, "not reached yet");
        assertTrue(b.along(14800, 0) > 150);
        int[] box = b.box(0, 100);
        assertTrue(box[0] <= 14900 && box[2] >= 15000);
        Bleed p = Bleed.pool(10, 10, 12, 5L);
        assertTrue(p.inside(10, 10, 4) < 1);
        assertTrue(p.inside(30, 10, 4) > 1);
    }

    @Test
    void cracksAreWidestAtTheirFoot() {
        CrackShape c = CrackShape.pick(500, 9L);
        assertTrue(c.half(0) > c.half(c.height() - 1));
        assertTrue(c.covers(500, 0));
        assertTrue(c.passage(500, 1));
        assertFalse(c.covers(500, c.height() + 5));
    }

    @Test
    void stationHasAHeartLensAndFourLegs() {
        List<Station.Voxel> pod = Station.pod(3);
        assertEquals(1, pod.stream().filter(v -> v.kind() == Station.HEART).count());
        assertTrue(pod.stream().anyMatch(v -> v.kind() == Station.LATTICE));
        assertTrue(pod.stream().anyMatch(v -> v.kind() == Station.SHELL));
        assertEquals(4, Station.legs(3).size());
        List<int[]> line = Station.line(0, 0, 0, 5, -20, 3);
        assertEquals(21, line.size());
    }

    @Test
    void paceStrikesThenTakes() {
        assertEquals(0, Pace.strikeAt(0));
        assertEquals(Pace.BURST, Pace.strikeAt(2));
        assertTrue(Pace.strikeAt(3) > Pace.BURST);
        assertTrue(Pace.tear(3) > Pace.tear(2));
        assertFalse(Pace.takeDue(10, Long.MIN_VALUE, 0, 1), "not before the burst");
        assertTrue(Pace.takeDue(Pace.BURST + Pace.FIRST_TAKE, Long.MIN_VALUE, 0, 1));
        assertTrue(Pace.takeGap(9) < Pace.takeGap(1), "busier with more online");
        assertFalse(Pace.takeDue(1_000_000, Long.MIN_VALUE, Pace.MAX_TAKEN, 1), "capped");
        assertTrue(Pace.putsBack(3));
        assertFalse(Pace.putsBack(2));
        assertEquals(0, Pace.cracks(0));
        assertEquals(Pace.CRACKS.length, Pace.cracks(1_000_000));
        assertTrue(Pace.debris(Pace.BURST + 10, 3, Pace.BURST) > 0.9f);
        assertEquals(0, Pace.debris(Pace.BURST + Pace.DEBRIS + 1, 3, Pace.BURST));
    }

    @Test
    void slabsFindTheBottomStorey() {
        for (LevelPlan plan : new LevelPlan[]{new BackroomsLayout(42L), new HotelLevel(42L)}) {
            Slab s = Slab.of(plan, 0, 0, Epochs.NONE);
            assertTrue(s.height() >= 4 && s.height() <= 17, plan.id() + ": " + s);
        }
    }

    @Test
    void tonguesMiddleLineIsInsideIt() {
        for (long seed = 0; seed < 20; seed++) {
            Bleed b = Bleed.tongue(15000, seed * 0.7, seed);
            for (double t = 10; t < b.length() - 10; t += 37) {
                int[] c = b.centre(t);
                assertTrue(b.inside(c[0], c[1], b.length()) < 0.6, "seed " + seed + " t " + t);
                assertTrue(Math.abs(b.along(c[0], c[1]) - t) < 2, "seed " + seed + " t " + t);
            }
        }
    }
}
