package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Ring one's floor veins are clean 4-connected lines, so the tubes join side to side and never only at a corner. */
class VeinGridTest {
    private static boolean v(int r, int z) {
        return RingPlan.vein(r, z);
    }

    @Test
    void everyVeinJoinsANeighbourSideOn() {
        int veins = 0;
        for (int r = 0; r < RingPlan.LEN; r++) {
            for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
                if (!v(r, z)) continue;
                veins++;
                assertTrue(v(r - 1, z) || v(r + 1, z) || v(r, z - 1) || v(r, z + 1), "vein at " + r + "," + z + " stands alone");
            }
        }
        // about 60 lines round and 6 across, each a block wide or a little more where it steps
        assertTrue(veins > 60 * 193 && veins < 3 * (60 * 193 + 6 * RingPlan.LEN), veins + " vein blocks");
    }

    @Test
    void noVeinsTouchOnlyAtACorner() {
        for (int r = 0; r < RingPlan.LEN; r++) {
            for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
                if (!v(r, z)) continue;
                for (int dz = -1; dz <= 1; dz += 2) {
                    if (v(r + 1, z + dz)) {
                        assertTrue(v(r + 1, z) || v(r, z + dz), "veins at " + r + "," + z + " and " + (r + 1) + "," + (z + dz) + " meet only at a corner");
                    }
                }
            }
        }
    }

    @Test
    void theSeamIsSeamless() {
        for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
            for (int r = -3; r <= 3; r++) assertTrue(v(r, z) == v(r + RingPlan.LEN, z), "the grid meets itself at the seam, z " + z);
        }
    }

    @Test
    void theGridKeepsItsSpacing() {
        // about 34 blocks between lines along the ring, as the sky's mesh draws them
        int z = 17, lines = 0;
        for (int r = 0; r < RingPlan.LEN; r++) if (v(r, z) && !v(r - 1, z)) lines++;
        assertTrue(lines >= 55 && lines <= 66, lines + " lines round the ring");
    }
}
