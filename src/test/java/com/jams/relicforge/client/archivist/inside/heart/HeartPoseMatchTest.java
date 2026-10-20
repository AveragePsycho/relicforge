package com.jams.relicforge.client.archivist.inside.heart;

import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.HeartModels;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The server's idea of the Heart's shape matches what HeartModels draws: the grip, and where a slammed tendril's bloom lies. */
class HeartPoseMatchTest {
    @Test
    void gripIsWhereTheHandDrawsIt() {
        assertEquals(HeartModels.GRIP_X, HeartMoves.GRIP_X, 1e-6);
        assertEquals(HeartModels.GRIP_Y, HeartMoves.GRIP_Y, 1e-6);
        assertEquals(HeartModels.GRIP_Z, HeartMoves.GRIP_Z, 1e-6);
    }

    @Test
    void bloomHurtboxSitsOnTheDrawnBloom() {
        CellMesh m = new CellMesh();
        double[][] tips = {{20, -28, 0}, {40, -28, 5}, {50, -28, -10}, {12, -28, 3}, {48, -20, 0}, {30, -28, 20}, {-35, -28, -30}};
        int at = Math.round(21 * HeartModels.BLOOM_AT);
        for (double[] tp : tips) {
            for (float t = 0; t < 300; t += 61) {
                m.clear();
                HeartModels.tendril(m, t, new float[] {0, 0, 0}, new float[] {(float) tp[0], (float) tp[1], (float) tp[2]}, 1, 1, 11);
                float[] p = m.joints;
                double mx = (p[at * 3] + p[at * 3 + 3]) / 2, my = (p[at * 3 + 1] + p[at * 3 + 4]) / 2, mz = (p[at * 3 + 2] + p[at * 3 + 5]) / 2;
                double[] e = HeartMoves.bloomAt(0, 0, 0, tp[0], tp[1], tp[2]);
                double d = Math.sqrt((mx - e[0]) * (mx - e[0]) + (my - e[1]) * (my - e[1]) + (mz - e[2]) * (mz - e[2]));
                // well inside the bloom's hurtbox (2.4 wide)
                assertTrue(d < 1.1, "bloom off by " + d + " for tip " + tp[0] + "," + tp[1] + "," + tp[2]);
            }
        }
    }
}
