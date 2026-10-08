package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Where someone riding a body sits on it (rf141, a Behemoth): on the shoulder of one that stands up, on the back of
 * one that is long and low (a crawler, a fish). In body pixels (Y up from its soles, facing -Z, before its scale),
 * from its trunk and head bones at rest (only their own cubes: wings and other growths are left out, so nobody sits on
 * a wing); the point is the top of the surface, so a rider's seat goes there.
 *
 * <p>A winged body that stands up lies along its flight when it leans into it, which would leave its shoulder out in
 * front; so as it leans the seat slides round onto its back (the side that faces up then), see {@link #of}.
 */
public final class RiderSeat {
    private RiderSeat() {}

    /** How far in from the outside of the shoulder a rider sits, as a share of the trunk's width. */
    static final double SHOULDER_IN = 0.2;
    /** How far forward of the middle of a long body its rider sits, as a share of its length. */
    static final double BACK_FORWARD = 0.1;

    /** The seat on {@code body} (see {@link #of(List, double)}), body pixels; null for a body with no trunk. */
    public static double[] of(BodyAssembly.Assembled body, double lean) {
        return of(pieces(body), lean);
    }

    /** A box round each trunk bone and each head, neck or jaw bone at rest, by its own cubes only (body pixels). */
    public static List<HitParts.Part> pieces(BodyAssembly.Assembled body) {
        List<BodyAssembly.Placed> bones = body.bones();
        Mat4[] world = BodyPose.fk(body, null).world();
        List<HitParts.Part> out = new ArrayList<>();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            HitParts.Piece piece = switch (b.kind()) {
                case TORSO -> HitParts.Piece.TORSO;
                case NECK, HEAD, JAW -> HitParts.Piece.HEAD;
                default -> null;
            };
            if (piece == null || b.cubes().isEmpty()) continue;
            double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            Mat4 m = world[i].scale(1, b.stretch(), 1);
            for (BodyPart.Cube c : b.cubes()) {
                for (int corner = 0; corner < 8; corner++) {
                    double[] q = m.apply((corner & 1) == 0 ? c.from()[0] : c.to()[0], (corner & 2) == 0 ? c.from()[1] : c.to()[1],
                            (corner & 4) == 0 ? c.from()[2] : c.to()[2]);
                    for (int k = 0; k < 3; k++) {
                        lo[k] = Math.min(lo[k], q[k]);
                        hi[k] = Math.max(hi[k], q[k]);
                    }
                }
            }
            out.add(new HitParts.Part(piece, lo, hi));
        }
        return out;
    }

    /** Whether the body's trunk stands taller than it is long (a shoulder to sit on) rather than lying along the ground. */
    public static boolean upright(List<HitParts.Part> parts) {
        double[][] t = trunk(parts);
        return t != null && t[1][1] - t[0][1] > (t[1][2] - t[0][2]) * 1.1;
    }

    /**
     * The seat, body pixels. {@code lean} (0 to 1) is how far a flier is laid out along its flight: an upright one's
     * seat goes from its shoulder at 0 to the middle of its back at 1. Null for a body with no trunk.
     */
    public static double[] of(List<HitParts.Part> parts, double lean) {
        HitParts.Part top = top(parts);
        if (top == null) return null;
        if (!upright(parts)) return back(parts);
        double[] shoulder = shoulder(parts, top);
        if (lean <= 0) return shoulder;
        double l = Math.min(1, lean);
        double[] back = flightBack(parts);
        return new double[]{shoulder[0] + (back[0] - shoulder[0]) * l, shoulder[1] + (back[1] - shoulder[1]) * l,
                shoulder[2] + (back[2] - shoulder[2]) * l};
    }

    /**
     * The middle of the back of whichever trunk piece is highest once the body is laid out along its flight (tipped
     * about {@link #FLIGHT_LEAN} degrees nose down about its middle, its back turned up).
     */
    static double[] flightBack(List<HitParts.Part> parts) {
        double[][] t = trunk(parts);
        double mid = (t[0][1] + t[1][1]) / 2, a = Math.toRadians(FLIGHT_LEAN);
        double[] best = null;
        double high = -Double.MAX_VALUE;
        for (HitParts.Part p : parts) {
            if (p.piece() != HitParts.Piece.TORSO) continue;
            double[] c = {(p.min()[0] + p.max()[0]) / 2, (p.min()[1] + p.max()[1]) / 2, p.max()[2]};
            double up = (c[1] - mid) * Math.cos(a) + c[2] * Math.sin(a);
            if (up > high) {
                high = up;
                best = c;
            }
        }
        return best;
    }

    /** How far a flier is laid out at full lean, degrees (Facsimile's lean tops out about here). */
    public static final double FLIGHT_LEAN = 80;

    /** On top of the highest trunk piece, in toward its left edge, clear of any head on top of it. */
    static double[] shoulder(List<HitParts.Part> parts, HitParts.Part top) {
        double w = top.max()[0] - top.min()[0];
        double x = top.min()[0] + w * SHOULDER_IN;
        for (HitParts.Part p : parts) {
            // A head (or neck) rising out of the top there: sit outside it, if there's still shoulder left.
            if (p.piece() != HitParts.Piece.HEAD || p.max()[1] < top.max()[1] - 0.5 || p.min()[0] > x || p.max()[0] < x) continue;
            x = Math.max(top.min()[0] + 1, Math.min(x, p.min()[0] - 1));
        }
        return new double[]{x, top.max()[1], (top.min()[2] + top.max()[2]) / 2};
    }

    /** On top of the trunk, a little forward of the middle of its length. */
    static double[] back(List<HitParts.Part> parts) {
        double[][] t = trunk(parts);
        double z = (t[0][2] + t[1][2]) / 2 - (t[1][2] - t[0][2]) * BACK_FORWARD;   // (forward is -Z)
        HitParts.Part best = null;
        double far = Double.MAX_VALUE;
        for (HitParts.Part p : parts) {
            if (p.piece() != HitParts.Piece.TORSO) continue;
            double d = z < p.min()[2] ? p.min()[2] - z : z > p.max()[2] ? z - p.max()[2] : 0;
            if (d < far || d == far && best != null && p.max()[1] > best.max()[1]) {
                far = d;
                best = p;
            }
        }
        double cz = Math.max(best.min()[2], Math.min(best.max()[2], z));
        return new double[]{(best.min()[0] + best.max()[0]) / 2, best.max()[1], cz};
    }

    private static HitParts.Part top(List<HitParts.Part> parts) {
        HitParts.Part top = null;
        for (HitParts.Part p : parts) if (p.piece() == HitParts.Piece.TORSO && (top == null || p.max()[1] > top.max()[1])) top = p;
        return top;
    }

    /** The box round every trunk piece, {min, max}; null if none. */
    private static double[][] trunk(List<HitParts.Part> parts) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        boolean any = false;
        for (HitParts.Part p : parts) {
            if (p.piece() != HitParts.Piece.TORSO) continue;
            any = true;
            for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], p.min()[k]);
                hi[k] = Math.max(hi[k], p.max()[k]);
            }
        }
        return any ? new double[][]{lo, hi} : null;
    }
}
