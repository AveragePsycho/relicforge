package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.blight.HoldPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** rf227: the gate round a Hold's seal down: off the conduits, with headroom, standing whole beside the Knot. */
class SealFrameTest {
    @Test
    void theSealDownStandsInAWholeGateOffTheConduits() {
        int whole = 0, all = 0;
        for (HoldWorksTest.Built b : HoldWorksTest.floors()) {
            Shape s = b.layout().shape();
            HoldPlan.Chamber k = b.floor().chambers().get(b.floor().knot());
            // The Knot's own block counts as comb (the floors are shared: look, don't put).
            SealFrame.Free free = (x, y, z, floor) -> {
                Part p = x == k.x() && y == k.y() && z == k.z() ? Part.COMB : s.at(x, y, z);
                return floor ? p != null && p.built && p != Part.PIPE : p == null || p == Part.AIR || p == Part.CUT;
            };
            int[] d = SealFrame.down(k.x(), k.y(), k.z(), free);
            assertEquals(k.y() - 1, d[1], b.at());
            assertTrue(free.free(d[0], d[1], d[2], true), "seal on a conduit or over a hole, " + b.at());
            assertTrue(free.free(d[0], d[1] + 1, d[2], false) && free.free(d[0], d[1] + 2, d[2], false), "headroom, " + b.at());
            boolean ok = true;
            for (SealFrame.Cell c : SealFrame.cells())
                if (c.part() == Part.PILLAR) ok &= free.free(d[0] + c.dx(), d[1] + c.dy(), d[2] + c.dz(), false);
            if (ok) whole++;
            all++;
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
