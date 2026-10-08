package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.facsimile.RiderSeat;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf153: a Behemoth's rider sits inside its chest, like a mech's pilot. */
class RiderSeatTest {

    @Test
    void theRidersEyesAreInsideTheChest() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 150; seed++) {
            for (String kind : List.of("any", "sky", "sea")) {
                BodyGenome g = Mutant.mountBody(pool, seed * 7_919 + 5, kind);
                List<HitParts.Part> pieces = RiderSeat.pieces(BodyAssembly.assemble(pool, g));
                HitParts.Part chest = RiderSeat.chest(pieces);
                double[] eye = RiderSeat.cockpit(pieces);
                assertNotNull(eye, g.toJson());
                for (int k = 0; k < 3; k++) assertTrue(eye[k] > chest.min()[k] && eye[k] < chest.max()[k], "inside the chest: " + g.toJson());
                // Upright: the top trunk bone; long and low: the front one.
                for (HitParts.Part p : pieces) {
                    if (p.piece() != HitParts.Piece.TORSO) continue;
                    if (RiderSeat.upright(pieces)) assertTrue(p.max()[1] <= chest.max()[1]);
                    else assertTrue(p.min()[2] + p.max()[2] >= chest.min()[2] + chest.max()[2] - 1e-9);
                }
            }
        }
    }
}
