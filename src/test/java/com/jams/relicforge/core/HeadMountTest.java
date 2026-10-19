package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Every head sits on its neck, and looks where it's told: up is up and left is left, however it's put on. */
class HeadMountTest {

    /** The bones hung on {@code root} (itself included). */
    private static boolean under(List<BodyAssembly.Placed> bones, int i, int root) {
        for (int at = i; at >= 0; at = bones.get(at).parent()) if (at == root) return true;
        return false;
    }

    @Test
    void everyHeadSitsOnItsNeckWhateverTheStretch() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> seen = new HashSet<>();
        for (long seed = 0; seed < 1500; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 104729 + 7);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            if (a.head() < 0) continue;
            List<BodyAssembly.Placed> bones = a.bones();
            int neck = bones.get(a.head()).parent();
            if (neck < 0 || !bones.get(neck).role().equals("neck")) continue;
            seen.add(g.head());
            Mat4[] w = BodyPose.fk(a, null).world();
            BodyAssembly.Placed n = bones.get(neck);
            double top = 0;
            for (BodyPart.Cube c : n.cubes()) top = Math.max(top, c.to()[1]);
            double[] tip = w[neck].scale(1, n.stretch(), 1).apply(0, top, 0);
            double nearest = Double.MAX_VALUE;
            for (int i = 0; i < bones.size(); i++) {
                if (i == neck || !under(bones, i, a.head())) continue;
                Mat4 m = w[i].scale(1, bones.get(i).stretch(), 1);
                for (BodyPart.Cube c : bones.get(i).cubes()) {
                    // Sample the cube on a fine grid: the nearest sample to the neck's tip.
                    for (int x = 0; x <= 8; x++) for (int y = 0; y <= 8; y++) for (int z = 0; z <= 8; z++) {
                        double[] at = m.apply(c.from()[0] + (c.to()[0] - c.from()[0]) * x / 8,
                                c.from()[1] + (c.to()[1] - c.from()[1]) * y / 8, c.from()[2] + (c.to()[2] - c.from()[2]) * z / 8);
                        nearest = Math.min(nearest, Math.sqrt(Math.pow(at[0] - tip[0], 2) + Math.pow(at[1] - tip[1], 2) + Math.pow(at[2] - tip[2], 2)));
                    }
                }
            }
            // (A slack jaw hangs its head 1.5 px clear over the open mouth: that one is meant.)
            assertTrue(nearest < 2.0, g.head() + " floats " + nearest + " px off its neck: " + g.toJson());
        }
        assertTrue(seen.containsAll(java.util.Set.of("upside_down", "backwards", "split", "rent", "borrowed")), "every odd head came up: " + seen);
    }

    /** Where the head bone looks (its -Z), world, posed with the head turned. */
    private static double[] look(BodyAssembly.Assembled a, float yaw, float pitch) {
        double[][] off = BodyAnimator.pose(a, new BodyAnimator.Input(0, 0, 0, yaw, pitch, false, false, false, false, 0, 1, "stutter", false));
        Mat4[] w = BodyPose.fk(a, off).world();
        double[] o = w[a.head()].origin(), f = w[a.head()].apply(0, 0, -1);
        return new double[]{f[0] - o[0], f[1] - o[1], f[2] - o[2]};
    }

    /** {@code g}'s head turns and nods the way a plain head on the same body does. */
    static void turnsLikeAPlainHead(BodyPool pool, BodyGenome g) {
        BodyGenome plain = BodyGenome.fromJson(g.toJson().replace("\"head\": \"" + g.head() + "\"", "\"head\": \"blank\""));
        assertEquals("blank", plain.head());
        BodyAssembly.Assembled odd = BodyAssembly.assemble(pool, g), ref = BodyAssembly.assemble(pool, plain);
        for (float[] turn : new float[][]{{45, 0}, {-45, 0}, {0, 35}, {0, -35}}) {
            double[] a = look(odd, turn[0], turn[1]), b = look(ref, turn[0], turn[1]);
            double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
            assertTrue(dot > 0.95, g.head() + " looks " + java.util.Arrays.toString(a) + " where a plain head looks "
                    + java.util.Arrays.toString(b) + " (turn " + turn[0] + ", " + turn[1] + ")");
        }
    }

    @Test
    void oddHeadsTurnAndNodTheSameWayAsAPlainOne() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int checked = 0;
        for (long seed = 0; seed < 3000 && checked < 80; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 104729 + 7);
            if (!java.util.Set.of("upside_down", "backwards", "split", "rent", "borrowed").contains(g.head())) continue;
            turnsLikeAPlainHead(pool, g);
            checked++;
        }
        assertTrue(checked >= 10, "checked " + checked);
    }

    @Test
    void splitHeadsPartTheirHalvesAndBorrowedHeadsWearAPlayersFace() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyPart split = pool.get(BodyPart.Slot.HEAD, "split").orElseThrow();
        BodyPart rent = pool.get(BodyPart.Slot.HEAD, "rent").orElseThrow();
        BodyPart borrowed = pool.get(BodyPart.Slot.HEAD, "borrowed").orElseThrow();
        assertTrue(borrowed.provides().contains("borrowed"));
        assertTrue(borrowed.bones().stream().flatMap(b -> b.cubes().stream()).anyMatch(c -> c.mat().equals("player_head")));
        assertTrue(rent.bones().stream().filter(b -> b.role().equals("teeth")).count() >= 8, "jagged teeth spill out");
        for (long seed = 0; seed < 3000; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 104729 + 7);
            if (!g.head().equals("split") && !g.head().equals("rent")) continue;
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            double[][] off = BodyAnimator.pose(a, new BodyAnimator.Input(0, 0, 0, 0, 0, false, false, false, false, 0.5f, 1, "limp", false));
            for (int i = 0; i < a.bones().size(); i++) {
                String role = a.bones().get(i).role();
                if (role.equals("split_l")) assertTrue(off[i][2] > 10, "the left half parts: " + off[i][2]);
                if (role.equals("split_r")) assertTrue(off[i][2] < -10, "the right half parts: " + off[i][2]);
                if (role.equals("hinge")) assertTrue(off[i][2] < -10, "the lid lifts: " + off[i][2]);
            }
            Mat4[] w = BodyPose.fk(a, off).world();
            if (g.head().equals("split")) {
                int l = -1, r = -1;
                for (int i = 0; i < a.bones().size(); i++) {
                    if (a.bones().get(i).role().equals("split_l")) l = i;
                    if (a.bones().get(i).role().equals("split_r")) r = i;
                }
                double[] tl = w[l].apply(-2, 8, 0), tr = w[r].apply(2, 8, 0);
                assertTrue(tr[0] - tl[0] > 6, "the halves' tops stand well apart: " + (tr[0] - tl[0]));
            }
        }
        assertTrue(split.weight() > 0);
    }
}
