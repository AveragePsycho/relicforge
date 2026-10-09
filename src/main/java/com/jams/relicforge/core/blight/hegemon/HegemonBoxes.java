package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.blight.hegemon.HegemonPose.Posed;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a posed Hegemon can be hit (part 3, section 12): its parts' hitboxes in the body's frame, from the same pose
 * the client draws. A long part is cut into a box per {@link HegemonPart#hitboxes} along it; a plate is its disc;
 * a core, bud or cage a ball. Severed parts (and all that hangs from them) have none.
 */
public final class HegemonBoxes {
    private HegemonBoxes() {}

    /**
     * A hitbox: the segment {@code a} to {@code b} thickened by {@code radius}, or (a plate) the disc of that radius
     * round {@code a} facing {@code normal} (null for the rest).
     */
    public record Box(int index, V3 a, V3 b, double radius, V3 normal) {}

    /** Which parts still stand: a part whose bit is clear in {@code bits}, or any of its ancestors', is gone. */
    public static boolean[] alive(List<HegemonPart> parts, long[] bits) {
        boolean[] out = new boolean[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            boolean own = bits == null || i / 64 >= bits.length || (bits[i / 64] & (1L << (i % 64))) != 0;
            int p = parts.get(i).parent();
            out[i] = own && (p < 0 || out[p]);
        }
        return out;
    }

    /** Every part standing, as bits for {@link #alive}. */
    public static long[] all(int parts) {
        long[] bits = new long[(parts + 63) / 64];
        for (int i = 0; i < parts; i++) bits[i / 64] |= 1L << (i % 64);
        return bits;
    }

    /** Its boxes now, at most {@code max}, the parts nearest its root first. */
    public static List<Box> of(List<Posed> posed, boolean[] alive, int max) {
        List<Box> out = new ArrayList<>();
        for (Posed p : posed) {
            if (out.size() >= max) break;
            HegemonPart part = p.part();
            int n = part.hitboxes();
            if (n <= 0 || (alive != null && !alive[p.index()])) continue;
            double r = Math.max(0.5, part.radius());
            if (part.kind() == Kind.PLATE) {
                out.add(new Box(p.index(), p.at(), p.at(), r, p.axis()));
            } else if (HegemonPose.longPart(part)) {
                V3 d = p.end().sub(p.at());
                for (int s = 0; s < n && out.size() < max; s++) {
                    out.add(new Box(p.index(), p.at().add(d.mul(s / (double) n)), p.at().add(d.mul((s + 1) / (double) n)), r, null));
                }
            } else {
                double ball = part.kind() == Kind.CAGE ? r * 0.8 : r;
                out.add(new Box(p.index(), p.at(), p.at(), ball, null));
            }
        }
        return out;
    }

    /** The half-extents (x, y, z) of a box round its segment: a disc's flattened along its normal. */
    public static double[] extent(Box b) {
        if (b.normal() == null) return new double[]{b.radius(), b.radius(), b.radius()};
        V3 n = b.normal().unit();
        double t = 0.35;
        return new double[]{b.radius() * Math.sqrt(Math.max(0, 1 - n.x() * n.x())) + t,
                b.radius() * Math.sqrt(Math.max(0, 1 - n.y() * n.y())) + t,
                b.radius() * Math.sqrt(Math.max(0, 1 - n.z() * n.z())) + t};
    }
}
