package com.jams.relicforge.core.gate;

/**
 * Turning a walker through a gate (rf118). A gate is a doorway facing the way its caster looked when
 * they opened it: whoever walks into one along its facing walks out of the other along that one's, so
 * what they carry (their offset in the mouth, their motion, where they look) is turned by the angle
 * between the two facings. Facings are flat unit vectors (x, z).
 */
public final class GateTurn {
    private GateTurn() {}

    /** Degrees a walker turns from a gate facing (ax, az) to come out of one facing (bx, bz). */
    public static double degrees(double ax, double az, double bx, double bz) {
        double d = Math.toDegrees(Math.atan2(bz, bx) - Math.atan2(az, ax));
        while (d > 180) d -= 360;
        while (d <= -180) d += 360;
        return d;
    }

    /** (x, z) turned by {@code degrees} (the same sense as Minecraft's yaw: +90 takes south (0, 1) to west (-1, 0)). */
    public static double[] turn(double x, double z, double degrees) {
        double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        return new double[] {x * c - z * s, x * s + z * c};
    }

    /** An offset in a gate's mouth kept inside a mouth of half width {@code half}. */
    public static double[] clamp(double x, double z, double half) {
        return new double[] {Math.max(-half, Math.min(half, x)), Math.max(-half, Math.min(half, z))};
    }

    /**
     * How a walker leaves the far gate: their own motion turned, or with a fling (the slingshot motif)
     * at least {@code fling} blocks a tick along the far gate's facing plus a lift.
     *
     * @return {x, y, z}
     */
    public static double[] exit(double vx, double vy, double vz, double degrees, double bx, double bz, double fling) {
        double[] h = turn(vx, vz, degrees);
        if (fling <= 0) return new double[] {h[0], vy, h[1]};
        // Out the way they were going: forward through the far gate, or back out of it if they walked in backwards.
        double along = h[0] * bx + h[1] * bz;
        double speed = Math.max(fling, Math.abs(along) * 1.6) * (along < -1e-3 ? -1 : 1);
        return new double[] {bx * speed, Math.max(vy, 0) + GateSpec.FLING_LIFT, bz * speed};
    }
}
