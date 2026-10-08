package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Where someone riding a body sits (rf153, a Behemoth): inside its chest, like the pilot of a mech. In body pixels
 * (Y up from its soles, facing -Z, before its scale), from its trunk bones at rest (only their own cubes: wings and
 * other growths are left out). The chest is the highest trunk bone of a body that stands up, or the front one of a
 * body that is long and low (a crawler, a fish); {@link #cockpit} is where the rider's eyes go in it.
 * (rf141 sat the rider on its shoulder or back instead; Jams didn't like how that came out.)
 */
public final class RiderSeat {
    private RiderSeat() {}

    /** How high in the chest the rider's eyes are, as a share of its height. */
    static final double EYES_UP = 0.6;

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

    /** The chest: the trunk bone a rider sits in. Null for a body with no trunk. */
    public static HitParts.Part chest(List<HitParts.Part> parts) {
        boolean up = upright(parts);
        HitParts.Part best = null;
        for (HitParts.Part p : parts) {
            if (p.piece() != HitParts.Piece.TORSO) continue;
            if (best == null || (up ? p.max()[1] > best.max()[1] : mid(p, 2) < mid(best, 2))) best = p;
        }
        return best;
    }

    /** Where the rider's eyes go: in the middle of the chest, {@link #EYES_UP} of the way up it. Null with no trunk. */
    public static double[] cockpit(List<HitParts.Part> parts) {
        HitParts.Part c = chest(parts);
        if (c == null) return null;
        return new double[]{mid(c, 0), c.min()[1] + (c.max()[1] - c.min()[1]) * EYES_UP, mid(c, 2)};
    }

    private static double mid(HitParts.Part p, int k) {
        return (p.min()[k] + p.max()[k]) / 2;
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
