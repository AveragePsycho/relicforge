package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.core.archivist.ArchivistClient;

/**
 * The Archivist as the dark between sees it (Act 2): the sky's own body ({@link WitnessMesh}, the Witness, design
 * 6.1) at a tenth of its size, as the dish is here, hung over the torn roof with its arms down through the tear. The
 * anchors' threads tie on at the elbow of the arm each steers, and the Heart's at the core. Positions are world blocks
 * of the dark between, the dish's middle at 0,0.
 */
final class ArchivistFigure {
    private ArchivistFigure() {}

    static final int ARMS = WitnessMesh.ARMS;
    /** The body's size against the overworld sky's, as the dish here is against the real one. */
    static final float SCALE = 0.1f;
    /** How high the core hangs: the inner rings just over the roof's crown. */
    static final float CORE_Y = 2400;

    /** The core: bent over the tear, part way from the dish's middle towards it. */
    static double[] core(float time) {
        double[] t = BeyondSky.tear(BeyondSky.hole());
        return new double[] {t[0] * 0.6, CORE_Y + 20 * Math.sin(time * 0.002), t[1] * 0.6};
    }

    /** What the body is doing: its taken arms, its eyes on the camera, every arm down into the tear while it's open. */
    static WitnessMesh.Look look(float hole, float time, double[] cam) {
        double[] c = core(time);
        WitnessMesh.Look l = new WitnessMesh.Look();
        l.time = time;
        int taken = Math.max(0, ArchivistClient.armsBlighted() - ArchivistClient.armsFreed());
        l.armsTaken = taken;
        l.blight = taken / (float) ARMS;
        l.ex = (float) ((cam[0] - c[0]) / SCALE);
        l.ey = (float) ((cam[1] - c[1]) / SCALE);
        l.ez = (float) ((cam[2] - c[2]) / SCALE);
        if (hole > 0) {
            double[] t = BeyondSky.tear(hole);
            double down = BeyondSky.roofAt(t[0], t[1]) - (BeyondSky.roofY(0) - BeyondSky.roofY(hole)) - 260;
            l.reach = 1;
            l.reachTo = new float[ARMS][];
            for (int k = 0; k < ARMS; k++) {
                double a = k * 2 * Math.PI / ARMS + 0.5, in = hole * 0.55;
                l.reachTo[k] = new float[] {(float) ((t[0] + Math.cos(a) * in - c[0]) / SCALE), (float) ((down - c[1]) / SCALE),
                        (float) ((t[1] + Math.sin(a) * in - c[2]) / SCALE)};
            }
        }
        return l;
    }

    private static final SkyQuads BODY = new SkyQuads();

    /** The body, farthest quads first (it has see-through parts: the glare, the eyes' lids). */
    static void solid(BeyondSky.Mesh m, float hole, float time, double beat) {
        double[] c = core(time);
        double[] cam = {m.ox, m.oy, m.oz};
        WitnessMesh.Look l = look(hole, time, cam);
        BODY.clear();
        WitnessMesh.build(l, BODY);
        BODY.drawSorted(l.ex, l.ey, l.ez, (x, y, z, r, g, b, a) -> m.sink.vertex(
                (float) (c[0] + x * SCALE - m.ox), (float) (c[1] + y * SCALE - m.oy), (float) (c[2] + z * SCALE - m.oz), r, g, b, a));
    }

    /** The body draws its own glow; nothing more is added here. */
    static void glow(BeyondSky.Mesh m, float hole, float time, double beat) {
    }

    /** Where anchor {@code anchor}'s thread is tied to the body: the elbow of the arm it steers, or the core. */
    static double[] reach(int anchor, float hole, float time) {
        int arm = com.jams.relicforge.core.archivist.beyond.BeyondMap.arm(anchor);
        double[] c = core(time);
        if (arm < 0) return c;
        float[] e = WitnessMesh.elbowPoint(look(hole, time, new double[] {0, 0, 0}), arm);
        return new double[] {c[0] + e[0] * SCALE, c[1] + e[1] * SCALE, c[2] + e[2] * SCALE};
    }
}
