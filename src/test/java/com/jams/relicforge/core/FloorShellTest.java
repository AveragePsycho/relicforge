package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorLayout;
import com.jams.relicforge.core.secret.ResearchPlan;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Nothing on the unstable floor opens onto its edge: past the shell is the void (Jams 2026-11-04, the plant galleries). */
class FloorShellTest {
    @Test
    void noOpeningReachesTheFloorsEdge() {
        for (long seed : new long[] {5, 66, 1234, 31337}) {
            FloorLayout l = FloorLayout.roll(seed, 0);
            for (int shift = 0; shift <= 2; shift++) {
                if (shift > 0) l = FloorLayout.refile(l, seed, shift, new boolean[8]);
                ResearchPlan p = ResearchPlan.of(l);
                for (int y = p.bottom; y < ResearchPlan.Y; y++) for (int i = 0; i < p.xs; i++) {
                    for (int[] at : new int[][] {{i, 0}, {i, p.zs - 1}, {0, i}, {p.xs - 1, i}}) {
                        ResearchPlan.Kind k = p.at(at[0], y, at[1]);
                        assertFalse(k == ResearchPlan.Kind.AIR || k == ResearchPlan.Kind.GRATE || k == ResearchPlan.Kind.STAIRS,
                                "open " + k + " on the edge at " + at[0] + "," + y + "," + at[1] + ", seed " + seed + " shift " + shift);
                    }
                }
            }
        }
    }
}
