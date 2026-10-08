package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyClearance;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.facsimile.RiderSeat;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf141: a Behemoth's rider sits on it: on the shoulder of one that stands, on the back of a long one or a fish. */
class RiderSeatTest {

    @Test
    void theSeatIsOnTopOfTheTrunkNotInsideIt() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int shoulders = 0, backs = 0;
        for (long seed = 0; seed < 150; seed++) {
            for (String kind : List.of("any", "sky", "sea")) {
                BodyGenome g = Mutant.mountBody(pool, seed * 7_919 + 5, kind);
                BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
                List<HitParts.Part> pieces = RiderSeat.pieces(a);
                double[] seat = RiderSeat.of(pieces, 0);
                assertNotNull(seat, g.toJson());
                // On a trunk bone's top face, inside its footprint.
                boolean onTop = false;
                for (HitParts.Part p : pieces) {
                    if (p.piece() != HitParts.Piece.TORSO) continue;
                    if (Math.abs(seat[1] - p.max()[1]) < 1e-6 && seat[0] >= p.min()[0] - 1e-6 && seat[0] <= p.max()[0] + 1e-6
                            && seat[2] >= p.min()[2] - 1e-6 && seat[2] <= p.max()[2] + 1e-6) onTop = true;
                }
                assertTrue(onTop, "on a trunk's top: " + g.toJson());
                if (kind.equals("sea")) assertFalse(RiderSeat.upright(pieces), "a fish is ridden on its back");
                if (RiderSeat.upright(pieces)) shoulders++;
                else backs++;
            }
        }
        assertTrue(shoulders > 20 && backs > 150, shoulders + " shoulders, " + backs + " backs");
    }

    @Test
    void leaningIntoItsFlightTheSeatGoesRoundOntoItsBack() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int checked = 0;
        for (long seed = 0; seed < 80; seed++) {
            BodyGenome g = Mutant.mountBody(pool, seed * 31 + 7, "sky");
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            List<HitParts.Part> pieces = RiderSeat.pieces(a);
            if (!RiderSeat.upright(pieces)) continue;
            double mid = a.heightBlocks() * 0.5;
            Mat4 tilt = BodyClearance.tilt(a.scale(), 0, 0, mid, 80, 0);
            double[] seat = tilt.apply(RiderSeat.of(pieces, 1)[0], RiderSeat.of(pieces, 1)[1], RiderSeat.of(pieces, 1)[2]);
            double topY = -Double.MAX_VALUE, shoulderY;
            for (HitParts.Part p : pieces) {
                if (p.piece() != HitParts.Piece.TORSO) continue;
                for (double[] c : p.corners()) topY = Math.max(topY, tilt.apply(c[0], c[1], c[2])[1]);
            }
            double[] s0 = RiderSeat.of(pieces, 0);
            shoulderY = tilt.apply(s0[0], s0[1], s0[2])[1];
            assertTrue(seat[1] > topY - 4, "near the top laid flat: " + seat[1] + " vs " + topY + " " + g.toJson());
            assertTrue(seat[1] > shoulderY - 1e-6, "higher than the shoulder would be: " + seat[1] + " vs " + shoulderY);
            checked++;
        }
        assertTrue(checked > 5, "checked " + checked);
    }
}
