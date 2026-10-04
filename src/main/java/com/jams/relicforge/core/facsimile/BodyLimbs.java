package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the limbs a body walks on, and measures each at rest: its joint chain, where its foot
 * naturally sits under the body (its home), how far the ankle stands above the sole, its length,
 * and which way its knee or elbow bends. Legs always walk; arms walk for crawlers, draggers and
 * centipedes. A biped's arms don't walk: they swing, and reach for whatever is near
 * ({@link #reaching}, {@link HandRig}).
 */
public final class BodyLimbs {
    private BodyLimbs() {}

    /**
     * @param chain   bones from hip (or shoulder) to ankle (or wrist): upper, lower..., end
     * @param home    where the sole rests under the body, body pixels (y 0)
     * @param drop    ankle height above the lowest point of the foot, pixels
     * @param length  hip to ankle along the bones at rest, pixels
     * @param pole    the way the knee or elbow bends, a unit vector in body space
     * @param endRest the foot's rest rotation in body space (3x3 row major): it stays flat
     * @param hip     where the limb joins the body at rest, body pixels
     * @param ankleY  the ankle's height at rest, pixels (above the sole's drop when the limb is short
     *                and dangles: a mismatched leg)
     * @param fold    the closest the ankle can come to the hip, folded right up (a shin longer than
     *                its thigh can't fold flat), pixels
     */
    public record Limb(int[] chain, BodyAssembly.Kind kind, int side, int segment, double[] home, double drop,
                       double length, double[] pole, double[] endRest, double[] hip, double ankleY, double fold) {}

    public static List<Limb> walking(BodyAssembly.Assembled body) {
        boolean armsWalk = !body.family().equals("biped");
        return chains(body, k -> k == BodyAssembly.Kind.LEG || (armsWalk && k == BodyAssembly.Kind.ARM));
    }

    /** The arms that don't walk (a biped's): free to swing, and to brace on walls and ceilings. */
    public static List<Limb> reaching(BodyAssembly.Assembled body) {
        if (!body.family().equals("biped")) return List.of();
        return chains(body, k -> k == BodyAssembly.Kind.ARM);
    }

    /**
     * Where a long body can bend to follow the ground: for each segment, the bone it turns about
     * (its torso's root, hung off the segment in front), or -1. Only segments laid out one behind
     * another bend (a centipede's), not ones stacked up.
     */
    public static int[] flexJoints(BodyAssembly.Assembled body) {
        List<BodyAssembly.Placed> bones = body.bones();
        int segs = 1;
        for (BodyAssembly.Placed p : bones) if (p.kind() == BodyAssembly.Kind.TORSO) segs = Math.max(segs, p.segment() + 1);
        int[] out = new int[segs];
        java.util.Arrays.fill(out, -1);
        if (segs < 2) return out;
        Mat4[] rest = BodyPose.fk(body, null).world();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (p.kind() != BodyAssembly.Kind.TORSO || p.segment() == 0 || p.parent() < 0) continue;
            BodyAssembly.Placed up = bones.get(p.parent());
            if (up.kind() != BodyAssembly.Kind.TORSO || up.segment() == p.segment() || out[p.segment()] >= 0) continue;
            // Laid out behind, not stacked up: the segment's spine runs along the body, not up it.
            double[] here = rest[i].origin(), tip = rest[i].apply(0, 8, 0);
            if (Math.abs(tip[2] - here[2]) > Math.abs(tip[1] - here[1])) out[p.segment()] = i;
        }
        return out;
    }

    private static List<Limb> chains(BodyAssembly.Assembled body, java.util.function.Predicate<BodyAssembly.Kind> kinds) {
        List<BodyAssembly.Placed> bones = body.bones();
        Mat4[] rest = BodyPose.fk(body, null).world();
        List<Limb> out = new ArrayList<>();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            boolean limbKind = kinds.test(p.kind());
            if (!limbKind || p.parent() < 0 || bones.get(p.parent()).kind() == p.kind() || !p.role().equals("upper")) continue;
            List<Integer> chain = new ArrayList<>();
            chain.add(i);
            int at = i;
            while (true) {
                int next = -1;
                for (int j = at + 1; j < bones.size(); j++) {
                    BodyAssembly.Placed c = bones.get(j);
                    if (c.parent() == at && (c.role().equals("lower") || c.role().equals("end"))) {
                        next = j;
                        break;
                    }
                }
                if (next < 0) break;
                chain.add(next);
                at = next;
                if (bones.get(next).role().equals("end")) break;
            }
            if (chain.size() < 3) continue; // needs at least a knee to bend
            int[] c = chain.stream().mapToInt(Integer::intValue).toArray();
            int end = c[c.length - 1];
            double[] ankle = rest[end].origin();
            double low = lowest(body, rest, end, ankle[1]);
            double length = 0, longestSegment = 0;
            for (int k = 0; k + 1 < c.length; k++) {
                double s = dist(rest[c[k]].origin(), rest[c[k + 1]].origin());
                length += s;
                longestSegment = Math.max(longestSegment, s);
            }
            double fold = Math.max(0, 2 * longestSegment - length);
            // Home is under the rest ankle, but drawn in towards the hip if the limb splays so wide that a
            // step either way would take the foot out of reach (centipede and crawler arms).
            double[] hip = rest[c[0]].origin();
            double hx = ankle[0] - hip[0], hz = ankle[2] - hip[2], spread = Math.hypot(hx, hz);
            double comfortable = 0.5 * length;
            double pull = spread > comfortable ? comfortable / spread : 1;
            double[] home = {hip[0] + hx * pull, 0, hip[2] + hz * pull};
            out.add(new Limb(c, p.kind(), p.side(), p.segment(), home, Math.max(0, ankle[1] - low),
                    length, pole(rest, c, p.kind(), p.side()), rest[end].rotation(), rest[c[0]].origin(), ankle[1], fold));
        }
        return out;
    }

    /** The lowest point of a bone and everything hung on it, at rest. */
    private static double lowest(BodyAssembly.Assembled body, Mat4[] rest, int root, double fallback) {
        double low = fallback;
        List<BodyAssembly.Placed> bones = body.bones();
        boolean[] under = new boolean[bones.size()];
        under[root] = true;
        for (int i = root; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            if (i != root && (p.parent() < 0 || !under[p.parent()])) continue;
            under[i] = true;
            Mat4 m = rest[i].scale(1, p.stretch(), 1);
            for (BodyPart.Cube cube : p.cubes()) {
                for (int corner = 0; corner < 8; corner++) {
                    double[] w = m.apply((corner & 1) == 0 ? cube.from()[0] : cube.to()[0],
                            (corner & 2) == 0 ? cube.from()[1] : cube.to()[1],
                            (corner & 4) == 0 ? cube.from()[2] : cube.to()[2]);
                    low = Math.min(low, w[1]);
                }
            }
        }
        return low;
    }

    /** Which way the middle joint bends: from the rest pose, or forward for knees and back-and-out for elbows. */
    private static double[] pole(Mat4[] rest, int[] c, BodyAssembly.Kind kind, int side) {
        double[] a = rest[c[0]].origin(), b = rest[c[1]].origin(), e = rest[c[c.length - 1]].origin();
        double[] axis = LimbIK.norm(LimbIK.sub(e, a));
        double[] off = LimbIK.sub(b, a);
        double along = LimbIK.dot(off, axis);
        double[] v = {off[0] - axis[0] * along, off[1] - axis[1] * along, off[2] - axis[2] * along};
        if (LimbIK.len(v) > 0.3) return LimbIK.norm(v);
        return kind == BodyAssembly.Kind.LEG ? new double[]{0, 0, -1} : LimbIK.norm(new double[]{side * 0.7, 0, 0.7});
    }

    static double dist(double[] a, double[] b) {
        return LimbIK.len(LimbIK.sub(a, b));
    }
}
