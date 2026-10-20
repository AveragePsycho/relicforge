package com.jams.relicforge.client.archivist.inside.guardian;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.GuardianModels;
import com.jams.relicforge.core.archivist.inside.guardian.ScrivenerMoves;
import org.junit.jupiter.api.Test;

/** The server's idea of the Scrivener's frame (ScrivenerMoves) agrees with what GuardianModels draws. */
class ScrivenerFrameTest {
    @Test
    void strokeAndInkwellAgree() {
        assertEquals(GuardianModels.STROKE_X0, ScrivenerMoves.STROKE_X0, 1e-6);
        assertEquals(GuardianModels.STROKE_X1, ScrivenerMoves.STROKE_X1, 1e-6);
        assertEquals(GuardianModels.STROKE_Z, ScrivenerMoves.STROKE_Z, 1e-6);
        assertEquals(GuardianModels.INKWELL_X, ScrivenerMoves.INKWELL_X, 1e-6);
        assertEquals(GuardianModels.INKWELL_Z, ScrivenerMoves.INKWELL_Z, 1e-6);
    }

    /** Past 1 the write, dip and wipe ease back: at 2 the hand is in its rest pose again. */
    @Test
    void easingBackEndsAtRest() {
        float[] rest = mesh(0, 0, 0);
        for (float[] in : new float[][] {{2, 0, 0}, {0, 2, 0}, {0, 0, 2}}) {
            float[] at = mesh(in[0], in[1], in[2]);
            assertEquals(rest.length, at.length, "the same build");
            int off = 0;
            for (int i = 0; i < rest.length; i++) if (Math.abs(rest[i] - at[i]) > 1e-3) off++;
            assertEquals(0, off, "pose at 2 is the rest pose");
        }
    }

    private static float[] mesh(float write, float dip, float erase) {
        CellMesh m = new CellMesh();
        GuardianModels.scrivener(m, 10, write, dip, erase, 0, 7);
        int n = 0;
        for (int l = 0; l < CellMesh.LAYERS; l++) n += m.vertices(l) * 3;
        float[] out = new float[n];
        int k = 0;
        for (int l = 0; l < CellMesh.LAYERS; l++) {
            float[] d = m.data(l);
            for (int v = 0; v < m.vertices(l); v++) {
                out[k++] = d[v * CellMesh.STRIDE];
                out[k++] = d[v * CellMesh.STRIDE + 1];
                out[k++] = d[v * CellMesh.STRIDE + 2];
            }
        }
        return out;
    }
}
