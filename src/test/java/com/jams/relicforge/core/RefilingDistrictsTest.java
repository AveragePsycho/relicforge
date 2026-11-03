package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import org.junit.jupiter.api.Test;

import static com.jams.relicforge.core.FloorLayoutTest.beside;
import static com.jams.relicforge.core.FloorLayoutTest.idx;
import static com.jams.relicforge.core.FloorLayoutTest.reach;
import static org.junit.jupiter.api.Assertions.*;

/** The alien lab, step 5: the building's shift re-grows each moving wing's district and moves its set piece in it. */
class RefilingDistrictsTest {
    @Test
    void everyMovedDistrictIsGrownAfresh() {
        int moved = 0, regrown = 0, shifted = 0;
        for (long seed : new long[] {3, 41, 977, 31337}) {
            FloorLayout was = FloorLayout.roll(seed, 0);
            ResearchPlan a = ResearchPlan.of(was);
            FloorLayout now = FloorLayout.refile(was, seed, 1, new boolean[8]);
            ResearchPlan b = ResearchPlan.of(now);
            for (int s = 0; s < 8; s++) {
                FloorLayout.Socket x = was.sockets.get(s), y = now.sockets.get(s);
                assertNotEquals(0, y.roomSeed(), "every socket has a seed to grow from");
                if (!was.changed(now, s)) continue;
                moved++;
                int diff = 0;
                for (int px = x.x0(); px < x.x0() + FloorLayout.TILE; px++) for (int pz = x.z0(); pz < x.z0() + FloorLayout.TILE; pz++)
                    if (a.at(px, ResearchPlan.FLOOR + 1, pz) != b.at(px, ResearchPlan.FLOOR + 1, pz)) diff++;
                if (diff > 400) regrown++;
            }
            // The same fixed wing landing anywhere stands off its tile's middle by its own seed.
            for (FloorLayout.Wing w : new FloorLayout.Wing[] {FloorLayout.Wing.SECURITY, FloorLayout.Wing.CONTAINMENT}) {
                FloorLayout.Socket s = now.socket(w);
                int[] o = offsetOf(s.roomSeed());
                if (o[0] != 0 || o[1] != 0) shifted++;
            }
        }
        assertTrue(moved > 10 && regrown == moved, regrown + " of " + moved + " moved districts regrown");
        assertTrue(shifted >= 4, "set pieces moved off the middle: " + shifted);
    }

    private static int[] offsetOf(long seed) {
        // (Security's hall is 28 by 51, so it has room to move both ways)
        int sx = FloorLayout.TILE - 28, sz = FloorLayout.TILE - 51;
        int kx = Math.max(0, Math.min(16, sx / 2 - 12)), kz = Math.max(0, Math.min(16, sz / 2 - 12));
        return new int[] {(int) Math.floorMod(seed >>> 8, 2L * kx + 1) - kx, (int) Math.floorMod(seed >>> 24, 2L * kz + 1) - kz};
    }

    @Test
    void theFloorCanStillBeWalkedShiftAfterShift() {
        for (long seed : new long[] {5, 66, 1234}) {
            FloorLayout l = FloorLayout.roll(seed, 0);
            for (int shift = 1; shift <= 3; shift++) {
                boolean[] keep = new boolean[8];
                keep[(int) ((seed + shift) % 8)] = true;
                l = FloorLayout.refile(l, seed, shift, keep);
                ResearchPlan p = ResearchPlan.of(l);
                boolean[] r = reach(p);
                String at = ", seed " + seed + " shift " + shift;
                assertTrue(beside(p, r, p.chair), "the office chair" + at);
                assertNotNull(p.checkpoint, "Security's checkpoint" + at);
                for (ResearchPlan.Cell c : p.cells) if (c.valve() != null) assertTrue(beside(p, r, c.valve()), "valve " + c.index() + at);
                for (int[] cab : p.cabinets) assertTrue(beside(p, r, cab), "cabinet" + at);
                for (ResearchPlan.Dock d : p.docks) assertTrue(r[idx(d.x(), d.y(), d.z())], "dock " + d + at);
                for (ResearchPlan.Line line : p.lines) assertTrue(beside(p, r, line.valve()), "line valve" + at);
                for (FloorLayout.Socket s : l.sockets) for (FloorLayout.Room room : s.rooms()) {
                    int c = FloorLayout.CELL, wx = s.x0() + FloorLayout.MARGIN, wz = s.z0() + FloorLayout.MARGIN;
                    boolean any = false;
                    for (int x = wx + room.c0() * c + 1; x <= wx + (room.c1() + 1) * c - 2 && !any; x++)
                        for (int z = wz + room.r0() * c + 1; z <= wz + (room.r1() + 1) * c - 2 && !any; z++)
                            for (int y = ResearchPlan.FLOOR - 3; y <= ResearchPlan.FLOOR + 1 && !any; y++) any = r[idx(x, y, z)];
                    assertTrue(any, s.department() + " " + room.template() + at);
                }
            }
        }
    }
}
