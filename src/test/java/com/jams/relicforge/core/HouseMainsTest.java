package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.HouseArrays;
import com.jams.relicforge.core.secret.HouseMains;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** "A working lab" step 1: the House's Mana mains are laid through the plant storey and settle like a player's works. */
class HouseMainsTest {
    @Test
    void everyWingHasABranchAndAValveAndTheTrunkRunsTheGalleries() {
        for (long seed : new long[] {5, 66, 1234, 31337}) {
            FloorLayout l = FloorLayout.roll(seed, 0);
            for (int shift = 0; shift <= 2; shift++) {
                if (shift > 0) l = FloorLayout.refile(l, seed, shift, new boolean[8]);
                ResearchPlan p = ResearchPlan.of(l);
                String at = " (seed " + seed + " shift " + shift + ")";
                int[] valves = new int[8], branch = new int[8];
                for (HouseMains.Valve v : p.mainValves) {
                    valves[v.socket()]++;
                    assertEquals(Kind.MAIN_VALVE, p.at(v.x(), v.y(), v.z()), "valve block" + at);
                    int[] d = step(v.face());
                    assertTrue(p.standable(v.x() + d[0], v.y(), v.z() + d[2]), "someone can stand at the valve" + at);
                }
                int trunk = 0;
                for (ResearchPlan.Carving c : p.carvings) {
                    if (c.role() != HouseArrays.Role.CONDUIT) continue;
                    if (c.cell() == HouseMains.TRUNK) trunk++;
                    else branch[c.cell()]++;
                    Kind k = p.at(c.x(), c.y(), c.z());
                    int[] d = step(c.face());
                    assertTrue(k == Kind.WALL || k == Kind.FRAME || k == Kind.VAULT || k == Kind.ROCK, "conduit in wall, not " + k + at);
                    assertEquals(Kind.AIR, p.at(c.x() + d[0], c.y(), c.z() + d[2]), "conduit faces the gallery" + at);
                }
                assertArrayEquals(new int[] {1, 1, 1, 1, 1, 1, 1, 1}, valves, "one valve a wing" + at);
                for (int s = 0; s < 8; s++) assertEquals(3, branch[s], "branch riser of socket " + s + at);
                assertTrue(trunk > 1500, "trunk faces " + trunk + at);
                assertEquals(4, p.boilers.size());
            }
        }
    }

    @Test
    void theMainsSettleAndValvesCutTheirWing() {
        HouseMains.Grid g = new HouseMains.Grid(HouseMains.COLUMN_START);
        double[] load = new double[8];
        Arrays.fill(load, HouseMains.BASE_LOAD);
        load[0] += HouseMains.LINE_LOAD;
        double making = 4 * HouseMains.BOILER_RATE;
        for (int i = 0; i < 60; i++) HouseMains.second(g, making, load);
        for (int s = 0; s < 8; s++) assertTrue(g.powered(s), "wing " + s + " powered");
        assertTrue(g.column > HouseMains.COLUMN_START, "the boilers out-make the floor's draw: the column fills");
        g.shut[3] = true;
        HouseMains.second(g, making, load);
        assertFalse(g.powered(3));
        assertTrue(g.powered(2));
        // The boilers go cold and the column runs dry: every wing goes dark, a little after.
        g.column = 50;
        int dark = -1;
        for (int i = 0; i < 300 && dark < 0; i++) {
            HouseMains.second(g, 0, load);
            boolean any = false;
            for (int s = 0; s < 8; s++) any |= g.powered(s);
            if (!any) dark = i;
        }
        assertTrue(dark > 0 && dark < 120, "dark after " + dark + " s");
        assertEquals(0, HouseMains.fill(g), 1e-3);
    }

    private static int[] step(int face) {
        return switch (face) {
            case 2 -> new int[] {0, 0, -1};
            case 3 -> new int[] {0, 0, 1};
            case 4 -> new int[] {-1, 0, 0};
            default -> new int[] {1, 0, 0};
        };
    }
}
