package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;

import javax.annotation.Nullable;

/**
 * What the finale has done to the sky, as the dark between sees it: the overworld sky's own tear ({@link DomeTear}) and
 * body ({@link WitnessMesh}), the very frame the dish's sky draws ({@code ArchivistSky.frame}), shrunk into this
 * dimension. The dome's units go across at a tenth ({@link #K}), the dome's floor sits {@link #YOFF} up, so the
 * dome's rim lands on the real wall's top here and the roof, the tear's rips, the flaps the hands hold and the body's
 * approach are all the same shapes, at the same moments, as from inside.
 */
final class BeyondView {
    /** Blocks out here to one of the dome's units, and where the dome's floor is. */
    static final float K = BeyondMap.DOME / DomeTear.WALL;
    static final float YOFF = BeyondMap.WALL_TOP + 1 - DomeTear.RIM * K;

    /** The tear, or null with the roof whole; the body and its centre (dome units), or null with none in sight. */
    @Nullable final DomeTear.State tear;
    @Nullable final WitnessMesh.Look look;
    @Nullable final float[] core;

    BeyondView(@Nullable DomeTear.State tear, @Nullable WitnessMesh.Look look, @Nullable float[] core) {
        this.tear = tear;
        this.look = look;
        this.core = core;
    }

    static final BeyondView NONE = new BeyondView(null, null, null);

    /**
     * A finished smash, for a look without the overworld's sky (the offline preview, or a stage set by command with no
     * blows landed): struck over dome (cx, cz), {@code ticks} after the dome opened, widened by {@code wound}.
     */
    static BeyondView opened(float cx, float cz, double ticks, float wound, int armsTaken, double time) {
        DomeTear.State s = new DomeTear.State();
        s.cx = cx;
        s.cz = cz;
        s.t = DomeTear.OPENED + ticks;
        s.wound = wound;
        s.seed = 1 + Math.round(cx) * 31 + Math.round(cz) * 17;
        WitnessMesh.Look l = new WitnessMesh.Look();
        l.time = time;
        l.blight = 0.5f;
        l.armsTaken = armsTaken;
        l.dish = 0.6f;
        l.reach = 1;
        l.grip = 0.85f;
        float[] core = {cx, 13500 - 4000 * wound, cz};
        l.reachTo = new float[WitnessMesh.ARMS][];
        for (int j = 0; j < WitnessMesh.ARMS; j++) {
            float[] g = DomeTear.grip(s, j);
            float[] p;
            if (g != null) {
                p = new float[] {g[0] + g[3] * 140, g[1] + g[4] * 140, g[2] + g[5] * 140};
            } else {
                float a = DomeTear.ripAngle(s, j), e = Math.max(DomeTear.edge(s, a), DomeTear.HOLE * 0.4f) + 500;
                float x = cx + e * (float) Math.cos(a), z = cz + e * (float) Math.sin(a);
                p = new float[] {x, DomeTear.vaultY((float) Math.hypot(x, z)) + 700, z};
            }
            l.reachTo[j] = new float[] {p[0] - core[0], p[1] - core[1], p[2] - core[2]};
        }
        return new BeyondView(s, l, core);
    }

    boolean open() {
        return tear != null && tear.burst();
    }

    /** Points in the dome's units to blocks out here, and back. */
    static double[] mine(float x, float y, float z) {
        return new double[] {x * K, y * K + YOFF, z * K};
    }

    static float[] dome(double x, double y, double z) {
        return new float[] {(float) (x / K), (float) ((y - YOFF) / K), (float) (z / K)};
    }

    /** Turns the eyes (and the torn pieces' faces) to the camera, out here at (x, y, z). */
    void eye(double x, double y, double z) {
        float[] e = dome(x, y, z);
        if (tear != null) {
            tear.ex = e[0];
            tear.ey = e[1];
            tear.ez = e[2];
        }
        if (look != null && core != null) {
            look.ex = e[0] - core[0];
            look.ey = e[1] - core[1];
            look.ez = e[2] - core[2];
        }
    }

    /** The tear's middle, out here (x, z). */
    double[] centre() {
        return tear == null ? new double[] {0, 0} : new double[] {tear.cx * K, tear.cz * K};
    }

    /** How far out the tear's edge is at angle {@code th} round its middle, out here; kept inside the wall. */
    double edge(double th) {
        if (!open()) return 0;
        double e = DomeTear.edge(tear, (float) th) * K;
        double[] c = centre();
        // no further than the wall, along that line from the middle
        double cx = Math.cos(th), cz = Math.sin(th), R = BeyondMap.DOME * 0.97;
        double b = c[0] * cx + c[1] * cz, q = c[0] * c[0] + c[1] * c[1] - R * R;
        double most = -b + Math.sqrt(Math.max(0, b * b - q));
        return Math.min(e, most);
    }

    /** The body's centre out here, or null. */
    @Nullable
    double[] core() {
        return core == null ? null : mine(core[0], core[1], core[2]);
    }

    /** Where anchor {@code anchor}'s thread ties to the body: its arm's elbow, or the core for the Heart; null with no body. */
    @Nullable
    double[] reach(int anchor) {
        if (look == null || core == null) return null;
        int arm = BeyondMap.arm(anchor);
        if (arm < 0) return core();
        float[] e = WitnessMesh.elbowPoint(look, arm);
        return mine(core[0] + e[0], core[1] + e[1], core[2] + e[2]);
    }

    /** A key that changes when the roof's shape does (the rips while they land, the wound as it widens). */
    long roofKey() {
        if (!open()) return 0;
        double t = Math.min(tear.t, DomeTear.BURST + 340);
        return com.jams.relicforge.core.random.Seeds.combine(
                com.jams.relicforge.core.random.Seeds.combine((long) tear.cx, (long) tear.cz),
                com.jams.relicforge.core.random.Seeds.combine((long) Math.floor(t), (long) (tear.wound * 1000)) + tear.seed);
    }
}
