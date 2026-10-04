package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyClearance;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.Mat4;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BodyClearanceTest {

    /** Open ground with a flat ceiling at {@code top} and walls at x = ±{@code side} (NaN for none). */
    static LimbRig.Ground room(double top, double side) {
        return new LimbRig.Ground() {
            @Override
            public double surface(double x, double z, double nearY) {
                return 0;
            }

            @Override
            public boolean inside(double x, double y, double z) {
                return y < 0 || (!Double.isNaN(top) && y >= top) || (!Double.isNaN(side) && Math.abs(x) >= side);
            }

            @Override
            public double[] cast(double x0, double y0, double z0, double x1, double y1, double z1) {
                double best = Double.MAX_VALUE;
                double[] hit = null;
                double[][] planes = {{1, top, -1}, {0, side, -1}, {0, -side, 1}, {1, 0, 1}};
                for (double[] p : planes) {
                    if (Double.isNaN(p[1])) continue;
                    int axis = (int) p[0];
                    double a = axis == 0 ? x0 : y0, b = axis == 0 ? x1 : y1;
                    if (Math.abs(b - a) < 1e-9) continue;
                    double t = (p[1] - a) / (b - a);
                    if (t < 0 || t > 1 || t >= best) continue;
                    // Only faces met from the open side.
                    if ((b - a) * p[2] > 0) continue;
                    best = t;
                    hit = new double[]{x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t,
                            axis == 0 ? p[2] : 0, axis == 1 ? p[2] : 0, 0};
                }
                return hit;
            }
        };
    }

    record Drawn(BodyAssembly.Assembled body, BodyClearance clear, BodyFrame frame, Mat4[] pose) {
        void draw() {
            clear.drawn(pose, null, frame, 1f);
        }

        double top() {
            return clear.points(body).stream().mapToDouble(p -> p[1]).max().orElseThrow();
        }

        double bottom() {
            return clear.points(body).stream().mapToDouble(p -> p[1]).min().orElseThrow();
        }

        boolean clearOf(LimbRig.Ground g) {
            List<double[]> pts = clear.points(body);
            double[] o = clear.offset(1f);
            // (points() are where they were drawn: drawn again with this shift, they'd be here.)
            return pts.stream().noneMatch(p -> g.inside(p[0] + o[0], p[1] + o[1], p[2] + o[2]));
        }
    }

    static Drawn drawn(BodyPool pool, long seed) {
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, BodyGenerator.generate(pool, seed));
        Drawn d = new Drawn(a, new BodyClearance(a), new BodyFrame(0, 0, 0, 0, a.scale()), BodyPose.fk(a, null).world());
        d.draw();
        return d;
    }

    @Test
    void aLowCeilingPushesTheBodyDownAndLettingUpLetsItBackUp() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int tried = 0;
        for (long seed = 0; seed < 40; seed++) {
            Drawn d = drawn(pool, seed);
            if (d.clear.probes() == 0) continue;
            double top = d.top();
            // (Its trunk has room to go down: a body jammed floor to ceiling takes the middle, tested below.)
            if (d.bottom() < 0.3) continue;
            tried++;
            LimbRig.Ground low = room(top - 0.2, Double.NaN);
            double[] core = {0, 0.1, 0};
            d.clear.tick(d.body, low, core);
            double dy = d.clear.offset(1f)[1];
            assertTrue(dy < -0.19 && dy > -0.3, seed + ": pushed down by about the overlap, " + dy);
            assertTrue(d.clearOf(low), seed + ": nothing left in the ceiling");
            LimbRig.Ground open = room(Double.NaN, Double.NaN);
            for (int t = 0; t < 60; t++) d.clear.tick(d.body, open, core);
            assertEquals(0, Math.abs(d.clear.offset(1f)[1]), 1e-9, seed + ": back where its feet put it");
        }
        assertTrue(tried > 20, "bodies with probes: " + tried);
    }

    @Test
    void itOnlyEasesBackAsFarAsStaysClear() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Drawn d = drawn(pool, 3);
        LimbRig.Ground low = room(d.top() - 0.2, Double.NaN);
        double[] core = {0, 0.1, 0};
        d.clear.tick(d.body, low, core);
        double held = d.clear.offset(1f)[1];
        for (int t = 0; t < 20; t++) {
            d.clear.tick(d.body, low, core);
            assertTrue(d.clearOf(low), "still under the ceiling, still clear");
        }
        assertEquals(held, d.clear.offset(1f)[1], 0.05, "it stays down while the ceiling is there");
    }

    @Test
    void squeezedFromBothSidesItTakesTheMiddleAndNeverGoesFar() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 40; seed++) {
            Drawn d = drawn(pool, seed);
            if (d.clear.probes() == 0) continue;
            double wide = d.clear.points(d.body).stream().mapToDouble(p -> Math.abs(p[0])).max().orElseThrow();
            LimbRig.Ground narrow = room(Double.NaN, wide - 0.05);
            d.clear.tick(d.body, narrow, new double[]{0, 0.1, 0});
            double[] o = d.clear.offset(1f);
            double max = BodyClearance.MAX * Math.max(0.5, d.body.scale());
            assertTrue(Math.sqrt(o[0] * o[0] + o[1] * o[1] + o[2] * o[2]) <= max + 1e-9, seed + ": within its reach");
            assertTrue(Math.abs(o[0]) <= 0.1, seed + ": not shoved into one wall by the other, " + o[0]);
        }
    }
}
