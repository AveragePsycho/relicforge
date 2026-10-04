package com.jams.relicforge.core.facsimile;

/**
 * Where a body stands in the world: its feet position, the way its body faces (Minecraft body
 * yaw, degrees) and its scale. Converts between world blocks and body space (the assembled
 * body's pixels: Y up, facing -Z), matching the living-entity renderer's own transform, so a
 * foot placed in the world lands on the same spot the renderer draws it.
 */
public record BodyFrame(double x, double y, double z, double yaw, double scale) {

    private double k() {
        return scale / 16.0;
    }

    /** Body pixels to world blocks. */
    public double[] toWorld(double px, double py, double pz) {
        double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
        double bx = px * k(), bz = pz * k();
        return new double[]{x + bx * c + bz * s, y + py * k(), z - bx * s + bz * c};
    }

    /** World blocks to body pixels. */
    public double[] toBody(double wx, double wy, double wz) {
        double a = Math.toRadians(180 - yaw), c = Math.cos(a), s = Math.sin(a);
        double dx = wx - x, dz = wz - z;
        return new double[]{(dx * c - dz * s) / k(), (wy - y) / k(), (dx * s + dz * c) / k()};
    }
}
