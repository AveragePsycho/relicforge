package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Nothing floats: every bone with anything on it touches the bone it hangs from (or, hung from an
 * empty bone, something else hung there), on land, sea and winged bodies of every kind, at rest and
 * moving.
 */
class ConnectedTest {
    /** How far apart (pixels, before the body's scale) two pieces may sit and still read as joined. */
    static final double SLACK = 0.6;

    @Test
    void noPartFloatsLooseOfTheBody() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<String, String> loose = new TreeMap<>();
        for (long seed = 0; seed < 400; seed++) {
            List<BodyGenome> bodies = List.of(BodyGenerator.sea(pool, seed, 99), BodyGenerator.generate(pool, seed),
                    BodyGenerator.generate(pool, seed, BodyGenerator.variantGrowths("aerial", seed)));
            for (BodyGenome g : bodies) {
                BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
                List<double[][]> poses = new ArrayList<>();
                poses.add(new double[a.bones().size()][3]);
                for (boolean swimming : new boolean[]{true, false}) {
                    poses.add(BodyAnimator.pose(a, new BodyAnimator.Input(30, 0.6f, 37, 0, 0, false, false, false, false, 0, seed, g.gait(),
                            false, 0, !swimming, swimming, null, FacsimileKit.Phase.NONE, 0)));
                }
                for (double[][] pose : poses) {
                    for (String s : loose(a, pose, SLACK)) loose.putIfAbsent(s, g.toJson());
                }
            }
        }
        assertTrue(loose.isEmpty(), loose.size() + " loose: " + loose);
    }

    static double[][] box(Mat4 m, BodyPart.Cube c) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int k = 0; k < 8; k++) {
            double[] p = m.apply((k & 1) == 0 ? c.from()[0] : c.to()[0], (k & 2) == 0 ? c.from()[1] : c.to()[1],
                    (k & 4) == 0 ? c.from()[2] : c.to()[2]);
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], p[i]);
                hi[i] = Math.max(hi[i], p[i]);
            }
        }
        return new double[][]{lo, hi};
    }

    static double gap(double[][] a, double[][] b) {
        double d = 0;
        for (int i = 0; i < 3; i++) {
            double g = Math.max(0, Math.max(a[0][i] - b[1][i], b[0][i] - a[1][i]));
            d += g * g;
        }
        return Math.sqrt(d);
    }

    /** Each bone (with cubes) further than {@code slack} from whatever it should be touching, described. */
    static List<String> loose(BodyAssembly.Assembled a, double[][] offsets, double slack) {
        Mat4[] w = BodyPose.fk(a, offsets).world();
        List<BodyAssembly.Placed> bones = a.bones();
        List<List<double[][]>> boxes = new ArrayList<>();
        for (int i = 0; i < bones.size(); i++) {
            Mat4 m = w[i].scale(1, bones.get(i).stretch(), 1);
            List<double[][]> l = new ArrayList<>();
            for (BodyPart.Cube c : bones.get(i).cubes()) l.add(box(m, c));
            boxes.add(l);
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < bones.size(); i++) {
            if (boxes.get(i).isEmpty()) continue;
            // What it may touch: the nearest bone above it with cubes, and, past any empty bones on
            // the way, everything else hung from those (a face on an empty head bone, a fin on an
            // empty root).
            List<Integer> near = new ArrayList<>();
            int p = bones.get(i).parent();
            List<Integer> empty = new ArrayList<>();
            while (p >= 0 && boxes.get(p).isEmpty()) {
                empty.add(p);
                p = bones.get(p).parent();
            }
            if (p < 0 && empty.isEmpty()) continue;
            if (p >= 0) near.add(p);
            for (int j = 0; j < bones.size(); j++) {
                if (j == i || descends(bones, j, i)) continue;
                for (int e : empty) if (descends(bones, j, e)) near.add(j);
            }
            double best = Double.MAX_VALUE;
            for (int n : near) for (double[][] x : boxes.get(i)) for (double[][] y : boxes.get(n)) best = Math.min(best, gap(x, y));
            if (best > slack) {
                BodyAssembly.Placed b = bones.get(i);
                out.add(b.kind() + "/" + b.role() + (b.side() != 0 ? (b.side() < 0 ? " left" : " right") : "") + " off by "
                        + Math.round(best * 10) / 10.0);
            }
        }
        return out;
    }

    /** Whether bone {@code j} hangs (at any depth) from bone {@code of}. */
    private static boolean descends(List<BodyAssembly.Placed> bones, int j, int of) {
        for (int p = bones.get(j).parent(); p >= 0; p = bones.get(p).parent()) if (p == of) return true;
        return false;
    }
}
