package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.blight.HoldPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf227: the gate round a Hold's seal down: off the conduits, with headroom, standing whole beside the Knot. */
class SealFrameTest {
    @Test
    void theSealDownStandsInAWholeGateOffTheConduits() {
        int whole = 0, all = 0;
        for (long seed = 1; seed <= 12; seed++) {
            for (int index = 0; index < 3; index++) {
                for (int order : new int[]{3, 5, 6, 7}) {
                    HoldPlan.Floor f = HoldPlan.floor(seed, index, 60, new HoldPlan.Spokes(order, 0.4, List.of(
                            new HoldPlan.Mirror(0.4, HoldPlan.Room.LARDER), new HoldPlan.Mirror(0.4 + Math.PI, HoldPlan.Room.NEST))));
                    Shape s = HoldWorks.floor(f).shape();
                    HoldPlan.Chamber k = f.chambers().get(f.knot());
                    s.put(k.x(), k.y(), k.z(), Part.COMB);
                    SealFrame.Free free = (x, y, z, floor) -> {
                        Part p = s.at(x, y, z);
                        return floor ? p != null && p.built && p != Part.PIPE : p == null || p == Part.AIR || p == Part.CUT;
                    };
                    int[] d = SealFrame.down(k.x(), k.y(), k.z(), free);
                    String at = "seed " + seed + " floor " + index + " order " + order;
                    assertEquals(k.y() - 1, d[1], at);
                    assertTrue(free.free(d[0], d[1], d[2], true), "seal on a conduit or over a hole, " + at);
                    assertTrue(free.free(d[0], d[1] + 1, d[2], false) && free.free(d[0], d[1] + 2, d[2], false), "headroom, " + at);
                    boolean ok = true;
                    for (SealFrame.Cell c : SealFrame.cells())
                        if (c.part() == Part.PILLAR) ok &= free.free(d[0] + c.dx(), d[1] + c.dy(), d[2] + c.dz(), false);
                    if (ok) whole++;
                    all++;
                }
            }
        }
        assertTrue(whole * 10 >= all * 9, "gates standing whole: " + whole + " of " + all);
    }

    @Test
    void theGateLeavesEverySideOpen() {
        for (SealFrame.Cell c : SealFrame.cells()) {
            if (c.floor() || c.dy() > SealFrame.PILLAR) continue;
            assertTrue(c.dx() != 0 && c.dz() != 0, "a pillar across a way in at " + c);
        }
    }
}
