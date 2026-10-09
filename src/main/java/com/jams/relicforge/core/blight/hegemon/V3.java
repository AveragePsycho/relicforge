package com.jams.relicforge.core.blight.hegemon;

/** A small immutable 3-vector for the Hegemon's body (blocks; y up). */
public record V3(double x, double y, double z) {
    public static final V3 ZERO = new V3(0, 0, 0), UP = new V3(0, 1, 0), X = new V3(1, 0, 0), Z = new V3(0, 0, 1);

    public V3 add(V3 o) {
        return new V3(x + o.x, y + o.y, z + o.z);
    }

    public V3 sub(V3 o) {
        return new V3(x - o.x, y - o.y, z - o.z);
    }

    public V3 mul(double k) {
        return new V3(x * k, y * k, z * k);
    }

    public double dot(V3 o) {
        return x * o.x + y * o.y + z * o.z;
    }

    public V3 cross(V3 o) {
        return new V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    public double length() {
        return Math.sqrt(dot(this));
    }

    public V3 unit() {
        double l = length();
        return l < 1e-9 ? UP : mul(1 / l);
    }

    /** Turned {@code angle} radians about the unit {@code axis} (Rodrigues). */
    public V3 rotate(V3 axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return mul(c).add(axis.cross(this).mul(s)).add(axis.mul(axis.dot(this) * (1 - c)));
    }

    /** Any unit vector square to this (unit) one. */
    public V3 perpendicular() {
        V3 p = Math.abs(y) < 0.9 ? UP.cross(this) : X.cross(this);
        return p.unit();
    }
}
