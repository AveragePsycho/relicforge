package com.jams.relicforge.core.facsimile;

/**
 * Where a body stands in the world: its feet position, the way its body faces (Minecraft body
 * yaw, degrees) and its scale. Converts between world blocks and body space (the assembled
 * body's pixels: Y up, facing -Z), matching the living-entity renderer's own transform, so a
 * foot placed in the world lands on the same spot the renderer draws it.
 *
 * A body on a wall or a ceiling ({@link SurfaceFrame}) is turned onto it: {@code rot} is then its
 * whole turn, body to world (3x3 row major, the yaw included), and {@code off} moves its origin
 * (its soles' plane) off the entity's feet position onto the surface, in world blocks. Both null
 * for a body standing upright on the ground.
 */
public record BodyFrame(double x, double y, double z, double yaw, double scale, double[] rot, double[] off) {

    public BodyFrame(double x, double y, double z, double yaw, double scale) {
        this(x, y, z, yaw, scale, null, null);
    }

    private double k() {
        return scale / 16.0;
    }

    /** The upright turn for a body yaw: body to world, 3x3 row major. */
    public static double[] yawTurn(double yaw) {
        double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
        return new double[]{c, 0, s, 0, 1, 0, -s, 0, c};
    }

    /** Body pixels to world blocks. */
    public double[] toWorld(double px, double py, double pz) {
        if (rot == null) {
            double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
            double bx = px * k(), bz = pz * k();
            return new double[]{x + bx * c + bz * s, y + py * k(), z - bx * s + bz * c};
        }
        double bx = px * k(), by = py * k(), bz = pz * k();
        double ox = off == null ? 0 : off[0], oy = off == null ? 0 : off[1], oz = off == null ? 0 : off[2];
        return new double[]{x + ox + rot[0] * bx + rot[1] * by + rot[2] * bz,
                y + oy + rot[3] * bx + rot[4] * by + rot[5] * bz,
                z + oz + rot[6] * bx + rot[7] * by + rot[8] * bz};
    }

    /** World blocks to body pixels. */
    public double[] toBody(double wx, double wy, double wz) {
        if (rot == null) {
            double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
            double dx = wx - x, dz = wz - z;
            return new double[]{(dx * c - dz * s) / k(), (wy - y) / k(), (dx * s + dz * c) / k()};
        }
        double dx = wx - x - (off == null ? 0 : off[0]), dy = wy - y - (off == null ? 0 : off[1]), dz = wz - z - (off == null ? 0 : off[2]);
        // (The transpose undoes a turn.)
        return new double[]{(rot[0] * dx + rot[3] * dy + rot[6] * dz) / k(),
                (rot[1] * dx + rot[4] * dy + rot[7] * dz) / k(),
                (rot[2] * dx + rot[5] * dy + rot[8] * dz) / k()};
    }

    /** The body's own up (its back), in the world: straight up unless it is on a wall or a ceiling. */
    public double[] up() {
        return rot == null ? new double[]{0, 1, 0} : new double[]{rot[1], rot[4], rot[7]};
    }

    /** Whether the body is turned off upright (on a wall or a ceiling). */
    public boolean turned() {
        return rot != null;
    }
}
