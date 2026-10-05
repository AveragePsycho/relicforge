package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a body out of the terrain: an IK point for the whole body, as each foot has its foothold.
 * Its trunk, neck, head and growths carry probe points (each cube's corners, a little inside, and
 * its middle). Once a tick it looks at the body as it was last drawn: any probe inside something
 * solid is pushed back out through the face it went in by (found by a ray from the middle of the
 * hitbox, which is always clear), and the whole body moves by the least that clears them all,
 * axis by axis (pressed from both sides, it takes the middle). Clear again, it eases back toward
 * where its feet put it, but only as far as stays clear. The shift is in the world and goes in
 * before the limbs reach for their footholds, so the feet stay planted and the legs fold or
 * stretch to take it up. A head ducks out of the way first (its neck and chest bowing, see
 * BodyPose.duck), and only moves the body too once it's ducked a fair way. Limbs look after
 * themselves (feet on the ground, hands on what they touch).
 */
public final class BodyClearance {
    /** How far clear of a face a pushed-out probe ends up, how far it can shift the body (times its scale), blocks. */
    public static final double MARGIN = 0.03, MAX = 0.6;
    /** Each tick with room, the shift keeps this share of itself (if that stays clear). */
    public static final double RELAX = 0.8;
    /**
     * A head still in something once the body has moved as far as it can ducks this much more a tick,
     * up to {@code DUCK_MAX} degrees; it comes back up {@code DUCK_BACK} a tick once there's
     * {@code DUCK_ROOM} blocks of room above it.
     */
    public static final double DUCK_STEP = 10, DUCK_MAX = 75, DUCK_BACK = 4, DUCK_ROOM = 0.15;
    /** Ducked this far, a head still in something moves the whole body too (its knees bend). */
    public static final double DUCK_SHOVE = 40;
    /** Probes sit this far from each corner toward the cube's middle (a share of the way). */
    static final double INSET = 0.1;

    private final List<int[]> owners = new ArrayList<>();   // {bone, 1 if a head's (neck, head, jaw)}
    private double duck, duckO;
    private final List<double[]> local = new ArrayList<>(); // bone-space pixels (before its stretch)
    private final double max;
    private double[] offset = new double[3], previous = new double[3];
    private Mat4[] drawn;
    private Mat4 drawnTilt;
    private BodyFrame drawnFrame;
    private double[] drawnWith = new double[3];

    public BodyClearance(BodyAssembly.Assembled body) {
        for (int i = 0; i < body.bones().size(); i++) {
            BodyAssembly.Placed p = body.bones().get(i);
            switch (p.kind()) {
                case TORSO, NECK, HEAD, JAW, GROWTH -> {}
                default -> {
                    continue;
                }
            }
            for (BodyPart.Cube c : p.cubes()) {
                double[] mid = new double[3];
                for (int k = 0; k < 3; k++) mid[k] = (c.from()[k] + c.to()[k]) / 2;
                int head = p.kind() == BodyAssembly.Kind.TORSO || p.kind() == BodyAssembly.Kind.GROWTH ? 0 : 1;
                owners.add(new int[]{i, head});
                local.add(mid);
                for (int corner = 0; corner < 8; corner++) {
                    double[] q = {(corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]};
                    for (int k = 0; k < 3; k++) q[k] += (mid[k] - q[k]) * INSET;
                    owners.add(new int[]{i, head});
                    local.add(q);
                }
            }
        }
        max = MAX * Math.max(0.5, body.scale());
    }

    /** How many probe points it carries. */
    public int probes() {
        return local.size();
    }

    /**
     * The pose as just drawn: every bone's frame in body space, the renderer's own tilt on top of it
     * (a flier's lean, a squeezed body lying down; body pixels, null for none), and where the body stood.
     */
    public void drawn(Mat4[] world, Mat4 tilt, BodyFrame frame, float partial) {
        drawn = world;
        drawnTilt = tilt;
        drawnFrame = frame;
        drawnWith = offset(partial);
    }

    /**
     * Once a tick: eases off where there's room, then pushes the body out of whatever it's in.
     *
     * @param body   the body (for its bones' stretch)
     * @param core   a point in the world that's always clear (the middle of its hitbox, low down)
     */
    public void tick(BodyAssembly.Assembled body, LimbRig.Ground ground, double[] core) {
        previous = offset.clone();
        duckO = duck;
        if (drawn == null || drawnFrame == null || drawn.length != body.bones().size()) return;
        List<double[]> pts = points(body);
        double[] relaxed = scale(offset, RELAX);
        if (len(offset) < 1e-4 || clear(ground, pts, relaxed)) offset = len(relaxed) < 1e-3 ? new double[3] : relaxed;
        for (int round = 0; round < 3; round++) {
            double[] plus = new double[3], minus = new double[3];
            boolean any = false;
            for (int j = 0; j < pts.size(); j++) {
                if (!moves(j)) continue;
                double[] q = at(pts.get(j), offset);
                if (!ground.inside(q[0], q[1], q[2])) continue;
                any = true;
                double[] c = push(ground, core, q);
                for (int k = 0; k < 3; k++) {
                    plus[k] = Math.max(plus[k], c[k]);
                    minus[k] = Math.min(minus[k], c[k]);
                }
            }
            if (!any) break;
            for (int k = 0; k < 3; k++) offset[k] += plus[k] > 0 && minus[k] < 0 ? (plus[k] + minus[k]) / 2 : plus[k] + minus[k];
            double l = len(offset);
            if (l > max) offset = scale(offset, max / l);
        }
        // A head in something ducks (ducked a fair way, it moves the body as well); with room
        // above it, it comes back up.
        boolean stuck = false, roomy = true;
        for (int j = 0; j < pts.size(); j++) {
            if (owners.get(j)[1] == 0) continue;
            double[] q = at(pts.get(j), offset);
            if (ground.inside(q[0], q[1], q[2])) stuck = true;
            if (ground.inside(q[0], q[1] + DUCK_ROOM, q[2])) roomy = false;
        }
        if (stuck) duck = Math.min(DUCK_MAX, duck + DUCK_STEP);
        else if (roomy) duck = Math.max(0, duck - DUCK_BACK);
    }

    /** Degrees its head is ducked this frame (BodyPose.duck). */
    public double duck(float partial) {
        return duckO + (duck - duckO) * partial;
    }

    /** The body's shift out of the terrain this frame, world blocks. */
    public double[] offset(float partial) {
        return new double[]{previous[0] + (offset[0] - previous[0]) * partial, previous[1] + (offset[1] - previous[1]) * partial,
                previous[2] + (offset[2] - previous[2]) * partial};
    }

    /** Every probe in the world, as drawn (with the shift it was drawn with). */
    public List<double[]> points(BodyAssembly.Assembled body) {
        List<double[]> out = new ArrayList<>(local.size());
        for (int j = 0; j < local.size(); j++) {
            int i = owners.get(j)[0];
            double[] l = local.get(j);
            double[] b = drawn[i].scale(1, body.bones().get(i).stretch(), 1).apply(l[0], l[1], l[2]);
            if (drawnTilt != null) b = drawnTilt.apply(b[0], b[1], b[2]);
            out.add(drawnFrame.toWorld(b[0], b[1], b[2]));
        }
        return out;
    }

    /** A drawn probe moved to where it would be with shift {@code o} instead. */
    private double[] at(double[] p, double[] o) {
        return new double[]{p[0] + o[0] - drawnWith[0], p[1] + o[1] - drawnWith[1], p[2] + o[2] - drawnWith[2]};
    }

    /**
     * Whether a probe moves the whole body: the trunk's always do; a head's only once it has ducked
     * {@link #DUCK_SHOVE} degrees (until then it ducks rather than shoving its body about).
     */
    private boolean moves(int probe) {
        return owners.get(probe)[1] == 0 || duck >= DUCK_SHOVE - 1e-6;
    }

    private boolean clear(LimbRig.Ground ground, List<double[]> pts, double[] o) {
        for (int j = 0; j < pts.size(); j++) {
            if (!moves(j)) continue;
            double[] q = at(pts.get(j), o);
            if (ground.inside(q[0], q[1], q[2])) return false;
        }
        return true;
    }

    /** Out the way it went in: back through the first face on the way from the clear core to it, and a little more. */
    static double[] push(LimbRig.Ground ground, double[] core, double[] q) {
        double[] hit = ground.cast(core[0], core[1], core[2], q[0], q[1], q[2]);
        if (hit != null) {
            double nx = hit[3], ny = hit[4], nz = hit[5];
            double depth = (hit[0] - q[0]) * nx + (hit[1] - q[1]) * ny + (hit[2] - q[2]) * nz;
            if (depth > -1e-6) {
                double d = depth + MARGIN;
                return new double[]{nx * d, ny * d, nz * d};
            }
        }
        // No face on the way (the core is wedged too): a small step back toward it.
        double[] to = {core[0] - q[0], core[1] - q[1], core[2] - q[2]};
        double l = len(to);
        return l < 1e-6 ? new double[3] : scale(to, Math.min(l, 0.1) / l);
    }

    /**
     * The renderer's tilt on top of the posed body, in body pixels: lying down to squeeze (about a
     * point {@code pronePivot} blocks up, {@code prone} degrees forward), then a flier's lean (about
     * {@code leanPivot} blocks up: {@code bank} degrees rolled, {@code pitch} degrees nose down).
     * Null when there's none. FacsimileRenderer turns the drawn body the same way.
     */
    public static Mat4 tilt(double scale, double pronePivot, double prone, double leanPivot, double pitch, double bank) {
        if (Math.abs(prone) < 0.01 && Math.abs(pitch) < 0.01 && Math.abs(bank) < 0.01) return null;
        double k = 16.0 / scale;
        Mat4 m = Mat4.identity();
        if (Math.abs(prone) >= 0.01) m = m.translate(0, pronePivot * k, 0).rotate(-prone, 0, 0).translate(0, -pronePivot * k, 0);
        if (Math.abs(pitch) >= 0.01 || Math.abs(bank) >= 0.01) {
            m = m.translate(0, leanPivot * k, 0).rotate(0, 0, -bank).rotate(-pitch, 0, 0).translate(0, -leanPivot * k, 0);
        }
        return m;
    }

    /**
     * A world shift as a shift of the posed body (body pixels, before the tilt): what moves every
     * bone so the drawn body moves by {@code o} in the world.
     */
    public static double[] toBody(double[] o, BodyFrame frame, Mat4 tilt) {
        double[] a = frame.toBody(frame.x(), frame.y(), frame.z());
        double[] b = frame.toBody(frame.x() + o[0], frame.y() + o[1], frame.z() + o[2]);
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        if (tilt == null) return d;
        double[] r = tilt.rotation();
        // (The transpose undoes the tilt's turn.)
        return new double[]{r[0] * d[0] + r[3] * d[1] + r[6] * d[2], r[1] * d[0] + r[4] * d[1] + r[7] * d[2],
                r[2] * d[0] + r[5] * d[1] + r[8] * d[2]};
    }

    private static double len(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static double[] scale(double[] v, double s) {
        return new double[]{v[0] * s, v[1] * s, v[2] * s};
    }
}
