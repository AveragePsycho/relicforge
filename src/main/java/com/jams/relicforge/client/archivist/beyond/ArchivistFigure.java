package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.random.Seeds;

/**
 * The Archivist as the dark between sees it (Act 2): a stand-in for the body the "Archivist in the sky" work draws
 * (B1, the Witness, design 6.1), until that lands. Over the dish's torn roof: a burning core that was the sun, three
 * rings of pale stone turning slowly round it on their own axes with closed eyes along them, and six long arms down
 * through the tear. The Blight's part of it is black chitin with lit seams and moves on the beat; its own part is
 * pale gold and moves slowly, out of time. Positions are world blocks of the dark between, the dish's middle at 0,0.
 */
final class ArchivistFigure {
    private ArchivistFigure() {}

    static final int ARMS = 6;
    /** The core's height over the dish, its radius; the rings' radii. */
    static final float CORE_Y = BeyondMap.WALL_TOP + 1 + BeyondSky.ROOF + 1100, CORE_R = 220;
    static final float[] RINGS = {430, 580, 730};

    /** The core: bent over the tear, part way from the dish's middle towards it. */
    static double[] core(float time) {
        double[] t = BeyondSky.tear(BeyondSky.hole());
        return new double[] {t[0] * 0.6, CORE_Y + 20 * Math.sin(time * 0.002), t[1] * 0.6};
    }

    /** Whether arm {@code k} is the Blight's now (arms are taken in order, and freed in order). */
    static boolean blighted(int k) {
        return k < ArchivistClient.armsBlighted() && k >= ArchivistClient.armsFreed();
    }

    /** An arm's shoulder, elbow and hand. */
    static double[][] arm(int k, float hole, float time, double beat) {
        double a = k * 2 * Math.PI / ARMS + 0.3;
        boolean b = blighted(k);
        // its own arms drift slowly; the Blight's jerk on the beat
        double sway = b ? 18 * beat : 30 * Math.sin(time * 0.004 + k * 1.3);
        double[] c = core(time);
        double[] shoulder = {c[0] + Math.cos(a) * RINGS[1], c[1] - 160, c[2] + Math.sin(a) * RINGS[1]};
        double out = BeyondMap.DOME * 0.78 + sway;
        double[] elbow = {Math.cos(a + 0.12) * out, BeyondSky.roofY((float) Math.min(BeyondMap.DOME - 1, out)) + 520 + sway, Math.sin(a + 0.12) * out};
        // through the tear, round its middle; with the roof whole, laid on it
        double[] t = BeyondSky.tear(hole);
        double in = hole <= 0 ? BeyondMap.DOME * 0.5 : hole * 0.55;
        double hx = t[0] + Math.cos(a + 0.2) * in, hz = t[1] + Math.sin(a + 0.2) * in;
        double down = hole <= 0 ? BeyondSky.roofAt(hx, hz) + 30 : BeyondSky.roofAt(hx, hz) - (BeyondSky.roofY(0) - BeyondSky.roofY(hole)) - 260;
        double[] hand = {hx, down + sway * 0.5, hz};
        return new double[][] {shoulder, elbow, hand};
    }

    /** Where anchor {@code anchor}'s thread is tied to the body: the elbow of the arm it steers, or the core. */
    static double[] reach(int anchor, float hole, float time) {
        int arm = BeyondMap.arm(anchor);
        if (arm < 0) return core(time);
        return arm(arm, hole, time, 0)[1];
    }

    // ---- solid --------------------------------------------------------------------------------------------------

    static void solid(BeyondSky.Mesh m, float hole, float time, double beat) {
        double[] c = core(time);
        long seed = Seeds.ofString("relicforge:archivist/rings");
        double taken = Math.max(0, ArchivistClient.armsBlighted() - ArchivistClient.armsFreed()) / (double) ARMS;
        for (int ring = 0; ring < RINGS.length; ring++) {
            double[][] axes = ringAxes(ring, time);
            int n = 72;
            float w = 34 - ring * 4;
            for (int i = 0; i < n; i++) {
                double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
                boolean lattice = (Seeds.mix(seed + ring * 1000L + i) >>> 11) * 0x1.0p-53 < taken * 1.2;
                float[] col = lattice ? new float[] {0.07f, 0.06f, 0.09f} : new float[] {0.62f, 0.55f, 0.4f};
                double[] p0 = onRing(c, axes, RINGS[ring] - w, a0), p1 = onRing(c, axes, RINGS[ring] + w, a0);
                double[] q1 = onRing(c, axes, RINGS[ring] + w, a1), q0 = onRing(c, axes, RINGS[ring] - w, a1);
                m.quad(p0, p1, q1, q0, col[0], col[1], col[2], 1);
            }
        }
        if (hole > 0) {
            for (int k = 0; k < ARMS; k++) {
                double[][] j = arm(k, hole, time, beat);
                boolean b = blighted(k);
                float[] col = b ? new float[] {0.06f, 0.05f, 0.08f} : new float[] {0.66f, 0.58f, 0.42f};
                beam(m, j[0], j[1], 70, col);
                beam(m, j[1], j[2], 55, col);
            }
        }
    }

    // ---- glowing --------------------------------------------------------------------------------------------------

    static void glow(BeyondSky.Mesh m, float hole, float time, double beat) {
        double[] c = core(time);
        // the core: the sun, open
        m.billboard(c, CORE_R * 2.6, 1f, 0.75f, 0.4f, 0.35f, false);
        m.billboard(c, CORE_R * 1.3, 1f, 0.9f, 0.7f, 0.8f, false);
        m.billboard(c, CORE_R, 1f, 0.98f, 0.92f, 1f, true);
        int col = Aspect.ANNEX.colour;
        float lr = ((col >> 16) & 255) / 255f, lg = ((col >> 8) & 255) / 255f, lb = (col & 255) / 255f;
        long seed = Seeds.ofString("relicforge:archivist/eyes");
        double taken = Math.max(0, ArchivistClient.armsBlighted() - ArchivistClient.armsFreed()) / (double) ARMS;
        // the eyes along the rings: open pale ones its own, sealed ones the Blight's with a lit seam
        for (int ring = 0; ring < RINGS.length; ring++) {
            double[][] axes = ringAxes(ring, time);
            int eyes = 10 + ring * 4;
            for (int i = 0; i < eyes; i++) {
                double a = (i + 0.5) * 2 * Math.PI / eyes;
                double[] p = onRing(c, axes, RINGS[ring], a);
                boolean sealed = (Seeds.mix(seed + ring * 100L + i) >>> 11) * 0x1.0p-53 < taken * 1.4;
                if (sealed) m.billboard(p, 16, lr, lg, lb, 0.5f + 0.4f * (float) beat, true);
                else {
                    float open = (float) Math.max(0, Math.sin(time * 0.003 + i * 2.7 + ring));
                    m.billboard(p, 22, 1f, 0.93f, 0.75f, 0.25f + 0.5f * open, false);
                }
            }
        }
        // the Blight's seams down its arms
        if (hole > 0) {
            for (int k = 0; k < ARMS; k++) {
                if (!blighted(k)) continue;
                double[][] j = arm(k, hole, time, beat);
                Seam s = new Seam(m, lr, lg, lb, 0.55f + 0.45f * (float) beat);
                s.line(j[0], j[1], 10);
                s.line(j[1], j[2], 8);
            }
        }
    }

    private record Seam(BeyondSky.Mesh m, float r, float g, float b, float a) {
        void line(double[] p, double[] q, double w) {
            m.line(p, q, w, r, g, b, a, new net.minecraft.world.phys.Vec3(m.ox, m.oy, m.oz), 0);
        }
    }

    // ---- shapes ------------------------------------------------------------------------------------------------------

    /** A ring's two in-plane axes, turning slowly about its own tilt. */
    static double[][] ringAxes(int ring, float time) {
        double tilt = 0.35 + ring * 0.55, spin = time * (0.0006 + ring * 0.00025) * (ring % 2 == 0 ? 1 : -1);
        double[] u = {Math.cos(spin), 0, Math.sin(spin)};
        double[] n = {Math.sin(tilt) * Math.cos(ring * 2.1), Math.cos(tilt), Math.sin(tilt) * Math.sin(ring * 2.1)};
        double[] v = cross(n, u);
        double vl = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        v = new double[] {v[0] / vl, v[1] / vl, v[2] / vl};
        u = cross(v, n);
        return new double[][] {u, v};
    }

    static double[] onRing(double[] c, double[][] axes, double r, double a) {
        double ca = Math.cos(a) * r, sa = Math.sin(a) * r;
        return new double[] {c[0] + axes[0][0] * ca + axes[1][0] * sa, c[1] + axes[0][1] * ca + axes[1][1] * sa, c[2] + axes[0][2] * ca + axes[1][2] * sa};
    }

    /** A square beam from {@code p} to {@code q}, {@code w} thick. */
    static void beam(BeyondSky.Mesh m, double[] p, double[] q, double w, float[] col) {
        double[] d = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
        double l = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        d = new double[] {d[0] / l, d[1] / l, d[2] / l};
        double[] up = Math.abs(d[1]) > 0.9 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] a = cross(d, up);
        double al = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        a = new double[] {a[0] / al * w / 2, a[1] / al * w / 2, a[2] / al * w / 2};
        double[] b = cross(d, a);
        double[][] ring = {add(a, b), add(a, neg(b)), add(neg(a), neg(b)), add(neg(a), b)};
        for (int i = 0; i < 4; i++) {
            double[] r0 = ring[i], r1 = ring[(i + 1) % 4];
            float shade = 0.75f + 0.25f * (i % 2);
            m.quad(add(p, r0), add(p, r1), add(q, r1), add(q, r0), col[0] * shade, col[1] * shade, col[2] * shade, 1);
        }
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] neg(double[] a) {
        return new double[] {-a[0], -a[1], -a[2]};
    }
}
