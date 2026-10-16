package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.gate.GateTurn;

/**
 * A Gatehouse's opening as the walker crossing it sees it (rf401): a w by h rectangle standing upright, square to
 * {@code normal} (the side its keystone was carved on). Whoever walks into one gate's opening comes out of its twin's,
 * at the same place across and up it (squeezed in if the twin is smaller), still walking: someone going along the
 * first gate's normal comes out along the twin's, someone going against it comes out against it.
 *
 * @param cx     the opening's centre, x (a block's middle along the normal)
 * @param cz     the opening's centre, z
 * @param y0     the opening's floor
 * @param normal the side the keystone is carved on: the gate's front
 * @param w      the opening's width
 * @param h      its height
 */
public record GateMouth(double cx, double y0, double cz, Side normal, int w, int h) {
    /** How far out of a gate's plane a walker is set down on the far side (past the opening's half block of depth). */
    public static final double CLEAR = 0.65;

    /** The way across the opening. */
    public Side across() {
        return Shapes.gateAcross(normal);
    }

    /** A formed Gatehouse's opening (its shape's space), its keystone carved on {@code normal}. */
    public static GateMouth of(Shapes.Shape s, Side normal) {
        Side across = Shapes.gateAcross(normal);
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        Cell any = null;
        for (Cell c : s.space()) {
            any = c;
            double u = c.x() * across.dx + c.z() * across.dz;
            lo = Math.min(lo, u);
            hi = Math.max(hi, u);
            y0 = Math.min(y0, c.y());
            y1 = Math.max(y1, c.y());
        }
        if (any == null) return null;
        double mid = (lo + hi) / 2 + 0.5;
        // Along the normal every cell of the opening sits in the same block row.
        double cx = across.dx != 0 ? mid : any.x() + 0.5;
        double cz = across.dz != 0 ? mid : any.z() + 0.5;
        return new GateMouth(cx, y0, cz, normal, (int) (hi - lo + 1), (int) (y1 - y0 + 1));
    }

    /** How far a point is in front of the opening's plane (negative behind it). */
    public double depth(double x, double z) {
        return (x - cx) * normal.dx + (z - cz) * normal.dz;
    }

    /** How far a point is along the opening from its middle. */
    public double offset(double x, double z) {
        Side a = across();
        return (x - cx) * a.dx + (z - cz) * a.dz;
    }

    /** Whether a walker's feet at (x, y, z) stand in the opening. */
    public boolean inside(double x, double y, double z) {
        return Math.abs(depth(x, z)) <= 0.5 && Math.abs(offset(x, z)) <= w / 2.0 && y >= y0 - 0.5 && y < y0 + h;
    }

    /** The middle of the opening. */
    public double[] centre() {
        return new double[] {cx, y0 + h / 2.0, cz};
    }

    /** Degrees a walker turns going from this gate to {@code to} (by their fronts). */
    public double turn(GateMouth to) {
        return GateTurn.degrees(normal.dx, normal.dz, to.normal.dx, to.normal.dz);
    }

    /**
     * Where a walker comes out of {@code to} who went into this gate at (x, y, z), {@code forward} whether they walked
     * in along this gate's front (else against it), {@code half} half their width and {@code tall} their height.
     *
     * @return {x, y, z}
     */
    public double[] exit(GateMouth to, double x, double y, double z, boolean forward, double half, double tall) {
        double u = offset(x, z);
        // This gate's way across, turned as the walker turns: it lies along the twin's way across, or against it.
        double[] a = GateTurn.turn(across().dx, across().dz, turn(to));
        Side ta = to.across();
        double flip = a[0] * ta.dx + a[1] * ta.dz < 0 ? -1 : 1;
        double room = Math.max(0, to.w / 2.0 - half - 0.05);
        double tu = Math.max(-room, Math.min(room, u * flip));
        double ty = Math.max(to.y0, Math.min(to.y0 + Math.max(0, to.h - tall), y));
        double out = (forward ? 1 : -1) * (CLEAR + half);
        return new double[] {
                to.cx + ta.dx * tu + to.normal.dx * out,
                ty,
                to.cz + ta.dz * tu + to.normal.dz * out};
    }
}
