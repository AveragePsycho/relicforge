package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HitPartsTest {

    @Test
    void everyCubeIsInsideAPieceAndThereAreNeverTooMany() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 300; seed++) {
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            List<HitParts.Part> parts = HitParts.of(a);
            assertFalse(parts.isEmpty(), seed + "");
            assertTrue(parts.size() <= HitParts.SLOTS, seed + ": " + parts.size());
            Mat4[] world = BodyPose.fk(a, null).world();
            for (int i = 0; i < a.bones().size(); i++) {
                Mat4 m = world[i].scale(1, a.bones().get(i).stretch(), 1);
                for (BodyPart.Cube c : a.bones().get(i).cubes()) {
                    double[] mid = m.apply((c.from()[0] + c.to()[0]) / 2, (c.from()[1] + c.to()[1]) / 2, (c.from()[2] + c.to()[2]) / 2);
                    assertTrue(parts.stream().anyMatch(p -> inside(p, mid)), seed + ": bone " + i + " is in a piece");
                }
            }
        }
    }

    @Test
    void anUprightBodyHasAHeadAndLegsAndIsMuchLessThanItsBox() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int checked = 0;
        for (long seed = 0; seed < 300; seed++) {
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            if (!a.family().equals("biped")) continue;
            List<HitParts.Part> parts = HitParts.of(a);
            assertTrue(parts.stream().anyMatch(p -> p.piece() == HitParts.Piece.HEAD), seed + ": a head");
            assertTrue(parts.stream().filter(p -> p.piece() == HitParts.Piece.LEG).count() >= 2, seed + ": legs");
            double box = (a.max()[0] - a.min()[0]) * (a.max()[1] - a.min()[1]) * (a.max()[2] - a.min()[2]);
            double pieces = parts.stream().mapToDouble(p -> (p.max()[0] - p.min()[0]) * (p.max()[1] - p.min()[1]) * (p.max()[2] - p.min()[2])).sum();
            assertTrue(pieces < box * 0.8, seed + ": pieces " + pieces + " of " + box);
            checked++;
        }
        assertTrue(checked > 10, "bipeds: " + checked);
    }

    /** Gore: every drawn bone maps to the piece whose box holds it, so a gone limb hides just its own bones. */
    @Test
    void boneSlotsPointAtThePieceHoldingTheBone() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 200; seed++) {
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
            List<HitParts.Part> parts = HitParts.of(a);
            int[] slots = HitParts.boneSlots(a);
            assertEquals(a.bones().size(), slots.length);
            Mat4[] world = BodyPose.fk(a, null).world();
            for (int i = 0; i < a.bones().size(); i++) {
                if (a.bones().get(i).cubes().isEmpty()) continue;
                assertTrue(slots[i] >= 0 && slots[i] < parts.size(), seed + ": bone " + i + " has a piece");
                Mat4 m = world[i].scale(1, a.bones().get(i).stretch(), 1);
                for (BodyPart.Cube c : a.bones().get(i).cubes()) {
                    double[] mid = m.apply((c.from()[0] + c.to()[0]) / 2, (c.from()[1] + c.to()[1]) / 2, (c.from()[2] + c.to()[2]) / 2);
                    assertTrue(inside(parts.get(slots[i]), mid), seed + ": bone " + i + " inside its piece " + slots[i]);
                }
            }
        }
    }

    static boolean inside(HitParts.Part p, double[] q) {
        for (int k = 0; k < 3; k++) if (q[k] < p.min()[k] - 1e-6 || q[k] > p.max()[k] + 1e-6) return false;
        return true;
    }
}
