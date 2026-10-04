package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Which way a climbing body is turned, tick by tick: upright on the floor, onto a wall, or upside
 * down under a ceiling, easing from one to the next so it rolls over an edge rather than snapping.
 *
 * On a wall a body that lies along the ground (a crawler, a centipede) turns nose up, its belly to
 * the wall, its soles' plane on the wall's face and its tail where the wall meets the floor; one that
 * stands up (a biped) stays upright, leaning in, chest to the wall. Under a ceiling it rolls over, back
 * down, soles on the underside. Its feet plant on whatever it is on ({@link LimbRig}, given
 * {@link #surfaceUp}).
 *
 * On the floor, once settled, the frame is the plain upright one ({@link BodyFrame} with no turn), so
 * walking is exactly as it always was. Client side only.
 */
public final class SurfaceFrame {
    public enum Mode { GROUND, WALL, CEILING }

    /** How much of the way to the new turn a tick goes. */
    private static final double EASE = 0.22;
    /** How far a standing body leans its top in to a wall, degrees. */
    private static final double LEAN = 8;

    private final double planPitch;
    /** Standing on a wall, how far up it its feet are drawn under it (a climber's bent knees), body pixels. */
    private final double raise;
    /** Lying along a wall or a ceiling, how close it presses itself in, body pixels. */
    private final double hug;
    private final double scale;
    /** Points round the body at rest (bone origins and cube corners), body pixels: to sit its lowest on the floor. */
    private final List<double[]> hull = new ArrayList<>();

    private Mode mode = Mode.GROUND;
    private double[] normal = {0, 1, 0};
    /** Body to world turn and origin offset (world blocks), now and last tick; null while upright on the floor. */
    private double[] rot, prevRot, off = new double[3], prevOff = new double[3];
    private double lastYaw = Double.NaN;

    public SurfaceFrame(BodyAssembly.Assembled body) {
        this.planPitch = spine(body);
        this.scale = body.scale();
        double legs = 0;
        for (BodyLimbs.Limb l : BodyLimbs.walking(body)) legs = Math.max(legs, l.length());
        this.raise = planPitch >= 45 ? 0 : 0.4 * legs;
        this.hug = planPitch >= 45 ? 0.45 * legs : 0;
        Mat4[] rest = BodyPose.fk(body, null).world();
        for (int i = 0; i < rest.length; i++) {
            hull.add(rest[i].origin());
            BodyAssembly.Placed p = body.bones().get(i);
            Mat4 m = rest[i].scale(1, p.stretch(), 1);
            for (BodyPart.Cube c : p.cubes()) {
                for (int k = 0; k < 8; k++) {
                    hull.add(m.apply((k & 1) == 0 ? c.from()[0] : c.to()[0], (k & 2) == 0 ? c.from()[1] : c.to()[1],
                            (k & 4) == 0 ? c.from()[2] : c.to()[2]));
                }
            }
        }
    }

    /**
     * How far up a wall it reaches when it lies along it, blocks: its length (0 for one that stands
     * up on a wall rather than lying along it).
     */
    public static double wallLength(BodyAssembly.Assembled body) {
        return spine(body) < 45 ? 0 : (body.max()[2] - body.min()[2]) * body.scale() / 16.0;
    }

    /**
     * How far its body leans from upright towards lying along the ground, degrees, as it is actually
     * built: along its first torso's spine (a plan's own pitch can be undone by how a torso is made).
     */
    static double spine(BodyAssembly.Assembled body) {
        Mat4[] rest = BodyPose.fk(body, null).world();
        for (int i = 0; i < rest.length; i++) {
            BodyAssembly.Placed p = body.bones().get(i);
            if (p.kind() != BodyAssembly.Kind.TORSO || p.parent() >= 0) continue;
            double[] o = rest[i].origin(), tip = rest[i].apply(0, 8, 0);
            double dy = tip[1] - o[1], dz = -(tip[2] - o[2]);
            if (Math.hypot(dy, dz) < 1) break;
            return Math.max(0, Math.min(90, Math.toDegrees(Math.atan2(Math.abs(dz), dy))));
        }
        return body.pitch();
    }

    /** Whether a body of this plan turns nose up onto a wall (it lies along the ground) rather than standing on it. */
    public boolean liesDown() {
        return planPitch >= 45;
    }

    public Mode mode() {
        return mode;
    }

    /**
     * One tick.
     *
     * @param to       what it is on now
     * @param wall     on a wall: the wall's outward face normal (level), world
     * @param yaw      its body yaw, degrees
     * @param reach    on a wall: how far its feet position stands off the wall's face, blocks; under a
     *                 ceiling: how far the ceiling is above its feet position, blocks
     */
    public void tick(Mode to, double[] wall, double yaw, double reach) {
        tick(to, wall, yaw, reach, Double.POSITIVE_INFINITY);
    }

    /** As {@link #tick(Mode, double[], double, double)}; on a wall its head stays under a ceiling {@code headroom} above its feet position. */
    public void tick(Mode to, double[] wall, double yaw, double reach, double headroom) {
        prevRot = rot == null ? null : rot.clone();
        prevOff = off.clone();
        if (to == Mode.WALL && wall != null) normal = LimbIK.norm(new double[]{wall[0], 0, wall[2]});
        mode = to;
        double[] upright = BodyFrame.yawTurn(yaw);
        // On the floor a turn still easing off follows the body round as it turns, so nothing lags.
        if (rot != null && mode == Mode.GROUND && !Double.isNaN(lastYaw)) {
            rot = LimbIK.mul3(BodyFrame.yawTurn(yaw - lastYaw + 180), rot);
        }
        lastYaw = yaw;
        double[] want = target(yaw);
        double[] wantOff = offset(want, reach, headroom);
        if (rot == null && mode == Mode.GROUND) return;
        double[] from = rot == null ? upright : rot;
        rot = slerp(from, want, EASE);
        for (int k = 0; k < 3; k++) off[k] += (wantOff[k] - off[k]) * EASE;
        if (mode == Mode.GROUND && angle(rot, upright) < 0.4 && LimbIK.len(off) < 0.003) {
            rot = null;
            off = new double[3];
        }
    }

    /** The turn it is easing towards: body to world. */
    double[] target(double yaw) {
        return switch (mode) {
            case GROUND -> BodyFrame.yawTurn(yaw);
            case CEILING -> LimbIK.mul3(BodyFrame.yawTurn(yaw), new double[]{-1, 0, 0, 0, -1, 0, 0, 0, 1});
            case WALL -> {
                double p = Math.toRadians(planPitch);
                // Its spine (tail to head) runs up the wall; its belly (or, standing, its chest) faces it.
                double[] spine = {0, Math.cos(p), -Math.sin(p)}, belly = {0, -Math.sin(p), -Math.cos(p)};
                double lean = liesDown() ? 0 : Math.tan(Math.toRadians(LEAN));
                double[] up = LimbIK.norm(new double[]{-normal[0] * lean, 1, -normal[2] * lean});
                double[] in = LimbIK.scale(normal, -1);
                in = LimbIK.norm(LimbIK.sub(in, LimbIK.scale(up, LimbIK.dot(in, up))));
                yield fromAxes(spine, belly, up, in);
            }
        };
    }

    /** Where the body's origin goes for a turn: on the wall's face with its lowest point at its feet, or on the ceiling. */
    private double[] offset(double[] turn, double reach, double headroom) {
        return switch (mode) {
            case GROUND -> new double[3];
            case CEILING -> new double[]{0, reach, 0};
            case WALL -> {
                double k = scale / 16.0;
                if (!liesDown()) {
                    // Standing on it, chest in: back off just enough that nothing of it is in the wall, and
                    // down by as far as its feet are drawn up the wall under it (they lift it back up).
                    double in = 0;
                    for (double[] p : hull) {
                        double[] w = {turn[0] * p[0] + turn[1] * p[1] + turn[2] * p[2], 0, turn[6] * p[0] + turn[7] * p[1] + turn[8] * p[2]};
                        in = Math.max(in, -(w[0] * normal[0] + w[2] * normal[2]) * k);
                    }
                    double back = Math.min(0, reach - 0.06 - in);
                    yield new double[]{-normal[0] * back, -raise * k, -normal[2] * back};
                }
                double low = 0, high = 0;
                for (double[] p : hull) {
                    double y = turn[3] * p[0] + turn[4] * p[1] + turn[5] * p[2];
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                }
                // Its tail where the wall meets the floor; but never its head up through a ceiling over it.
                double up = Math.min(-low * k, headroom - 0.05 - high * k);
                yield new double[]{-normal[0] * reach, up, -normal[2] * reach};
            }
        };
    }

    /** The body's frame this frame: upright (exactly as before) when settled on the floor. */
    public BodyFrame frame(double x, double y, double z, double yaw, float partial) {
        double[] r = rot(partial);
        if (r == null) return new BodyFrame(x, y, z, yaw, scale);
        return new BodyFrame(x, y, z, yaw, scale, r, offset(partial));
    }

    /** The turn this frame (body to world), or null if upright. */
    public double[] rot(float partial) {
        if (rot == null && prevRot == null) return null;
        double[] a = prevRot == null ? (rot == null ? null : BodyFrame.yawTurn(lastYaw)) : prevRot;
        double[] b = rot == null ? BodyFrame.yawTurn(lastYaw) : rot;
        if (a == null) return b;
        return slerp(a, b, partial);
    }

    /** The origin's offset off the feet position this frame, world blocks. */
    public double[] offset(float partial) {
        return LimbIK.lerp(prevOff, off, partial);
    }

    /** How far up the surface its feet's home spots are drawn, body pixels: a standing climber's feet come up under it on a wall. */
    public double homeRaise() {
        return mode == Mode.WALL ? raise : 0;
    }

    /** How far it presses itself in to a wall or ceiling it lies along, body pixels (its legs folding to let it). */
    public double hug() {
        return mode == Mode.GROUND ? 0 : hug;
    }

    /** The way off what its feet are on, for {@link LimbRig}: null on the floor. */
    public double[] surfaceUp() {
        return switch (mode) {
            case GROUND -> null;
            case WALL -> normal.clone();
            case CEILING -> new double[]{0, -1, 0};
        };
    }

    /** Whether it is (or is still easing back from being) off upright. */
    public boolean turned() {
        return rot != null || prevRot != null;
    }

    // --- turns ----------------------------------------------------------------------------------

    /** The turn taking body axes {@code a}, {@code b} (orthonormal) onto world axes {@code wa}, {@code wb}. */
    static double[] fromAxes(double[] a, double[] b, double[] wa, double[] wb) {
        double[] c = LimbIK.cross(a, b), wc = LimbIK.cross(wa, wb);
        double[] out = new double[9];
        for (int r = 0; r < 3; r++) {
            for (int col = 0; col < 3; col++) out[r * 3 + col] = wa[r] * a[col] + wb[r] * b[col] + wc[r] * c[col];
        }
        return out;
    }

    /** The angle between two turns, degrees. */
    static double angle(double[] a, double[] b) {
        double tr = 0;
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) tr += a[k * 3 + i] * b[k * 3 + i];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (tr - 1) / 2))));
    }

    /** A turn as a unit quaternion {x, y, z, w}. */
    public static double[] quat(double[] m) {
        double tr = m[0] + m[4] + m[8];
        double x, y, z, w;
        if (tr > 0) {
            double s = Math.sqrt(tr + 1) * 2;
            w = 0.25 * s;
            x = (m[7] - m[5]) / s;
            y = (m[2] - m[6]) / s;
            z = (m[3] - m[1]) / s;
        } else if (m[0] > m[4] && m[0] > m[8]) {
            double s = Math.sqrt(1 + m[0] - m[4] - m[8]) * 2;
            w = (m[7] - m[5]) / s;
            x = 0.25 * s;
            y = (m[1] + m[3]) / s;
            z = (m[2] + m[6]) / s;
        } else if (m[4] > m[8]) {
            double s = Math.sqrt(1 + m[4] - m[0] - m[8]) * 2;
            w = (m[2] - m[6]) / s;
            x = (m[1] + m[3]) / s;
            y = 0.25 * s;
            z = (m[5] + m[7]) / s;
        } else {
            double s = Math.sqrt(1 + m[8] - m[0] - m[4]) * 2;
            w = (m[3] - m[1]) / s;
            x = (m[2] + m[6]) / s;
            y = (m[5] + m[7]) / s;
            z = 0.25 * s;
        }
        double l = Math.sqrt(x * x + y * y + z * z + w * w);
        return new double[]{x / l, y / l, z / l, w / l};
    }

    static double[] matrix(double[] q) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        return new double[]{
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)};
    }

    /** The turn {@code t} of the way from {@code a} to {@code b}, the short way round. */
    static double[] slerp(double[] a, double[] b, double t) {
        double[] p = quat(a), q = quat(b);
        double d = p[0] * q[0] + p[1] * q[1] + p[2] * q[2] + p[3] * q[3];
        if (d < 0) {
            for (int i = 0; i < 4; i++) q[i] = -q[i];
            d = -d;
        }
        double[] r = new double[4];
        if (d > 0.9995) {
            for (int i = 0; i < 4; i++) r[i] = p[i] + (q[i] - p[i]) * t;
        } else {
            double th = Math.acos(d), s = Math.sin(th);
            double wa = Math.sin((1 - t) * th) / s, wb = Math.sin(t * th) / s;
            for (int i = 0; i < 4; i++) r[i] = p[i] * wa + q[i] * wb;
        }
        double l = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2] + r[3] * r[3]);
        for (int i = 0; i < 4; i++) r[i] /= l;
        return matrix(r);
    }
}
