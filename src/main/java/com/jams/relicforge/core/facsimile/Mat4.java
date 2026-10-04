package com.jams.relicforge.core.facsimile;

/**
 * A minimal 4x4 affine matrix for assembling bodies outside Minecraft (hitboxes, tests).
 * Rotations follow Minecraft's model parts: Z, then Y, then X (M = M * Rz * Ry * Rx), in degrees.
 */
public final class Mat4 {
    final double[] m = new double[16]; // row major

    public static Mat4 identity() {
        Mat4 r = new Mat4();
        r.m[0] = r.m[5] = r.m[10] = r.m[15] = 1;
        return r;
    }

    public Mat4 copy() {
        Mat4 r = new Mat4();
        System.arraycopy(m, 0, r.m, 0, 16);
        return r;
    }

    public Mat4 mul(Mat4 o) {
        Mat4 r = new Mat4();
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                double s = 0;
                for (int k = 0; k < 4; k++) s += m[i * 4 + k] * o.m[k * 4 + j];
                r.m[i * 4 + j] = s;
            }
        }
        return r;
    }

    public Mat4 translate(double x, double y, double z) {
        Mat4 t = identity();
        t.m[3] = x;
        t.m[7] = y;
        t.m[11] = z;
        return mul(t);
    }

    public Mat4 scale(double x, double y, double z) {
        Mat4 s = identity();
        s.m[0] = x;
        s.m[5] = y;
        s.m[10] = z;
        return mul(s);
    }

    /** Rotates by Z, then Y, then X degrees (as a Minecraft model part does). */
    public Mat4 rotate(double xDeg, double yDeg, double zDeg) {
        return mul(rz(zDeg)).mul(ry(yDeg)).mul(rx(xDeg));
    }

    private static Mat4 rx(double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        Mat4 r = identity();
        r.m[5] = c;
        r.m[6] = -s;
        r.m[9] = s;
        r.m[10] = c;
        return r;
    }

    private static Mat4 ry(double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        Mat4 r = identity();
        r.m[0] = c;
        r.m[2] = s;
        r.m[8] = -s;
        r.m[10] = c;
        return r;
    }

    private static Mat4 rz(double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        Mat4 r = identity();
        r.m[0] = c;
        r.m[1] = -s;
        r.m[4] = s;
        r.m[5] = c;
        return r;
    }

    /** Where this frame's origin sits. */
    public double[] origin() {
        return new double[]{m[3], m[7], m[11]};
    }

    /** The 3x3 rotation part, row major. */
    public double[] rotation() {
        return new double[]{m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]};
    }

    /** A frame from a 3x3 rotation (row major) and an origin. */
    public static Mat4 of(double[] rot, double[] origin) {
        Mat4 r = identity();
        r.m[0] = rot[0]; r.m[1] = rot[1]; r.m[2] = rot[2]; r.m[3] = origin[0];
        r.m[4] = rot[3]; r.m[5] = rot[4]; r.m[6] = rot[5]; r.m[7] = origin[1];
        r.m[8] = rot[6]; r.m[9] = rot[7]; r.m[10] = rot[8]; r.m[11] = origin[2];
        return r;
    }

    /**
     * This frame's turn as the X, Y, Z degrees {@link #rotate} takes (Z, then Y, then X), so
     * {@code identity().rotate(euler())} gives back the same rotation.
     */
    public double[] euler() {
        double sy = Math.max(-1, Math.min(1, -m[8]));
        double y = Math.asin(sy), x, z;
        if (Math.abs(sy) < 0.999999) {
            x = Math.atan2(m[9], m[10]);
            z = Math.atan2(m[4], m[0]);
        } else {
            x = 0;
            z = Math.atan2(-m[1], m[5]);
        }
        return new double[]{Math.toDegrees(x), Math.toDegrees(y), Math.toDegrees(z)};
    }

    /** Entry at row r, column c. */
    public double get(int r, int c) {
        return m[r * 4 + c];
    }

    public double[] apply(double x, double y, double z) {
        return new double[]{
                m[0] * x + m[1] * y + m[2] * z + m[3],
                m[4] * x + m[5] * y + m[6] * z + m[7],
                m[8] * x + m[9] * y + m[10] * z + m[11]};
    }
}
