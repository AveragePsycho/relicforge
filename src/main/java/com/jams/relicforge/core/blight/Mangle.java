package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * How the Blight mangles one creature (step 2; look in project files blight/blight-visual-identity.md): which of its
 * own parts come away and hover on threads, whether its head lifts off a glowing core, and the Blight's growths (comb,
 * crowns of spines, resin nodules, cores, chitin blooms, buds of its own head). Everything is the creature's own model
 * moved, or chitin and hive light added: never an eye, a mouth or flesh.
 *
 * <p>Pure and seeded: the same creature, model and strain always mangle the same way. Positions are model pixels in a
 * part's own frame (Y down). A {@link Piece} is a unit cube scaled by {@code size} then placed by {@code at}.
 */
public final class Mangle {

    /** A cube of chitin ({@code lit} false) or hive light ({@code lit} true), in part {@code frame}'s frame (-1 = the model's). */
    public record Piece(int frame, Mat4 at, double sx, double sy, double sz, boolean lit) {}

    /**
     * A limb come away at its root: shrunk along its length axis ({@code axis} 0/1/2 in its own frame, toward
     * {@code sign}) to {@code keep} of its length and slid down that axis by the rest, so its far end (a foot, a hand)
     * stays where it was and a gap opens at the joint, bridged by threads. It bobs by {@code bob} pixels.
     */
    public record Detach(int part, int axis, int sign, double length, double keep, double bob, double phase) {}

    /** The head lifted clear of its neck: moved {@code dy} up and tilted; a core and a bloom of plates fill the neck. */
    public record Lift(int part, double dy, double xRot, double zRot) {}

    /** A copy of a part (its whole subtree) drawn small: in part {@code frame}'s frame, placed by {@code at}. */
    public record Bud(int part, int frame, Mat4 at, double scale) {}

    /** A rising thread from a point in the model's frame, {@code length} pixels up, fading out. */
    public record Tether(double x, double y, double z, double length, double lean) {}

    /**
     * Hollowed: a part floating out from the body along (dx, dy, dz) (model space, unit), {@code distance} pixels, bobbing
     * and turning slowly.
     */
    public record Explode(int part, double dx, double dy, double dz, double distance, double phase, double tiltX, double tiltZ) {}

    /** Hollowed: the part's bulk shrunk to a husk ({@code keep} of its size) in a chitin cage the size it was, a core inside. */
    public record Hollow(int part, double keep) {}

    /**
     * Hollowed: copies of a part ({@code part}, its main cube's centre at {@code centre}) at {@code scale}, {@code count}
     * of them in a ring of {@code radius} round {@code at} (in frame {@code frame}), turning {@code speed} degrees a tick.
     */
    public record Ring(int frame, Mat4 at, double radius, int count, int part, double[] centre, double scale, double speed) {}

    /**
     * Hollowed: a chitin stilt it walks on. {@code hip} is in the body part's frame (pixels); {@code home} where its foot
     * rests, in the model's space as drawn (grown and raised, pixels, Y down, on the ground); {@code lengths} its
     * segments, hip first; {@code out} the way its knees bend (model space, unit).
     */
    public record Stilt(double[] hip, double[] home, double[] lengths, double[] out, int side) {
        public double length() {
            double t = 0;
            for (double l : lengths) t += l;
            return t;
        }
    }

    public final List<Detach> detached = new ArrayList<>();
    public final List<Stilt> stilts = new ArrayList<>();
    /** Hollowed: how far up the whole creature is held on its stilts, pixels (model space, as drawn). */
    public double raise;
    public final List<Explode> exploded = new ArrayList<>();
    public final List<Hollow> hollows = new ArrayList<>();
    public final List<Ring> rings = new ArrayList<>();
    /** How much bigger the whole creature is drawn (1 until hollowed). */
    public double grow = 1;
    public final List<Lift> lifts = new ArrayList<>();
    public final List<Piece> pieces = new ArrayList<>();
    public final List<Bud> buds = new ArrayList<>();
    public final List<Tether> tethers = new ArrayList<>();

    /** Whether any of the creature's own parts move (then the client draws its model itself). */
    public boolean distorts() {
        return !detached.isEmpty() || !lifts.isEmpty() || !exploded.isEmpty() || !hollows.isEmpty() || grow != 1 || raise != 0;
    }

    public static Mangle plan(Anatomy a, long seed, int stage, List<Mutation> mutations) {
        Mangle m = new Mangle();
        if (stage < Strain.BLIGHTED || a.body < 0) return m;
        SeededRandom rng = new SeededRandom(seed ^ 0x510E527FADE682D1L);
        boolean deep = stage >= Strain.DEEP;
        if (stage >= Strain.HOLLOWED) {
            m.hollowed(a, rng, mutations);
            return m;
        }

        // Comb on the body's back: a small crust on every blighted creature, a spread with COMB, filled with RESIN.
        boolean comb = mutations.contains(Mutation.COMB);
        boolean resin = mutations.contains(Mutation.RESIN);
        double combRadius = (comb ? 0.42 : 0.24) * faceSpan(a, a.body);
        m.comb(a, a.body, combRadius, comb ? 3.2 : 1.8, resin ? 0.55 : 0.3, rng);
        if (resin) m.nodules(a, a.body, rng);

        if (a.head >= 0 && mutations.contains(Mutation.CROWN)) m.crown(a, a.head, rng);
        if (mutations.contains(Mutation.CORE)) m.core(a, a.body, rng);
        if (a.head >= 0 && mutations.contains(Mutation.BUDDING)) m.buds(a, a.head, rng);

        // Limbs coming away: one with REACH, two more when deep.
        List<Integer> limbs = new ArrayList<>();
        for (int l : a.limbs) {
            boolean twin = false;
            for (int k : a.limbs) if (k < l && contains(a.twins[k], l)) twin = true;
            if (!twin) limbs.add(l);
        }
        int count = (mutations.contains(Mutation.REACH) ? 1 : 0) + (deep ? 2 : 0);
        for (int k = 0; k < count && !limbs.isEmpty(); k++) m.detach(a, limbs.remove(rng.nextInt(limbs.size())), rng);

        // The head lifts off a core when deep (or with BLOOM, a bloom without the lift).
        boolean bloom = mutations.contains(Mutation.BLOOM);
        if (a.head >= 0 && (deep || bloom)) {
            boolean lift = deep && rng.chance(0.65);
            if (lift) m.lifts.add(new Lift(a.head, rng.nextDouble(3, 5), rng.nextDouble(-18, 8), rng.nextDouble(-16, 16)));
            m.neck(a, a.head, lift, rng);
        }

        // Threads up to the Hive: one from the back, three with TETHER.
        int threads = mutations.contains(Mutation.TETHER) ? 3 : 1;
        double[] top = topPoint(a, a.body);
        for (int k = 0; k < threads; k++) {
            m.tethers.add(new Tether(top[0] + rng.nextDouble(-2, 2), top[1], top[2] + rng.nextDouble(-3, 3),
                    rng.nextDouble(28, 44), rng.nextDouble(-0.15, 0.15)));
        }
        return m;
    }

    /**
     * Beyond recognition (Strain.HOLLOWED): the body a husk in a chitin cage round a lit core; its limbs and head
     * floating out from it like a diagram of what it was; copies of its head turning in a ring over it; buds on both
     * cheeks; comb and core always; drawn a quarter bigger.
     */
    private void hollowed(Anatomy a, SeededRandom rng, List<Mutation> mutations) {
        grow = 1.25;
        comb(a, a.body, 0.45 * faceSpan(a, a.body), 3.6, 0.6, rng);
        hollows.add(new Hollow(a.body, rng.nextDouble(0.5, 0.6)));
        if (a.head >= 0 && mutations.contains(Mutation.CROWN)) crown(a, a.head, rng);
        if (a.head >= 0) {
            buds(a, a.head, rng, true);
            buds(a, a.head, rng, false);
        }
        double[] bc = a.centre(a.body);
        List<Integer> out = new ArrayList<>();
        for (int l : a.limbs) {
            boolean twin = false;
            for (int k : a.limbs) if (k < l && contains(a.twins[k], l)) twin = true;
            if (!twin) out.add(l);
        }
        if (a.head >= 0) out.add(a.head);
        for (int p : out) {
            double[] c = a.centre(p);
            double dx = c[0] - bc[0], dz = c[2] - bc[2];
            double flat = Math.sqrt(dx * dx + dz * dz);
            if (flat < 1e-6) { dx = 0; dz = -1; flat = 1; }
            dx /= flat;
            dz /= flat;
            // Straight out round the body and up (model up is -Y): the diagram hangs round the core, nothing stands
            // on the ground where its legs were. Limbs swing out flat as they go, the head just lifts.
            boolean limb = p != a.head;
            double dy = limb ? -0.55 : -0.9;
            double l2 = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double tilt = limb ? rng.nextDouble(45, 75) : 0;
            exploded.add(new Explode(p, dx / l2, dy / l2, dz / l2, limb ? rng.nextDouble(6, 9) : rng.nextDouble(5, 7),
                    rng.nextDouble(0, Math.PI * 2), tilt * dz, -tilt * dx));
        }
        if (a.head >= 0) {
            double[] box = a.mainBox(a.head);
            double[] hc = {(box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2};
            Face top = upFace(a, a.body);
            double span = Math.max(top.w, top.h);
            int n = 3 + rng.nextInt(4);
            rings.add(new Ring(a.body, top.at(top.cu, top.cv, span * 0.2 + 3), span * 0.5, n, a.head, hc, 0.45,
                    rng.chance(0.5) ? 0.9 : -0.9));
        }
        stilts(a, rng);
        int threads = mutations.contains(Mutation.TETHER) ? 5 : 3;
        double[] top = topPoint(a, a.body);
        for (int k = 0; k < threads; k++) {
            tethers.add(new Tether(top[0] + rng.nextDouble(-3, 3), top[1], top[2] + rng.nextDouble(-4, 4),
                    rng.nextDouble(34, 52), rng.nextDouble(-0.2, 0.2)));
        }
    }

    /**
     * Chitin stilts under the body, 3, 4, 6 or 8 of them, always symmetrical (in a ring, or mirrored pairs), splayed out
     * so it stands like a table on legs; the body held up by half its old legs' length. Two to four segments each, long
     * enough that the knees stand well up and out.
     */
    private void stilts(Anatomy a, SeededRandom rng) {
        double[] bb = a.bounds[a.body];
        double ground = a.ground, g = grow;
        double legs = Math.max(4, ground - bb[4]);
        raise = Math.min(10, legs * 0.5 + 2);
        int[] counts = {3, 4, 6, 8};
        int n = counts[rng.nextInt(counts.length)];
        int segments = 2 + rng.nextInt(3);
        double rx = (bb[3] - bb[0]) * 0.42, rz = (bb[5] - bb[2]) * 0.42;
        double cx = (bb[0] + bb[3]) / 2, cz = (bb[2] + bb[5]) / 2;
        Mat4 inv = invertRigid(a.frames[a.body]);
        double phase = n % 2 == 1 ? -90 : 180.0 / n; // an odd ring points one leg forward, an even one mirrors in pairs
        for (int k = 0; k < n; k++) {
            double ang = Math.toRadians(phase + 360.0 * k / n);
            double ux = Math.cos(ang), uz = Math.sin(ang);
            double[] hipModel = {cx + ux * rx, bb[4] - 0.5, cz + uz * rz};
            double[] hip = inv.apply(hipModel[0], hipModel[1], hipModel[2]);
            // Drawn: grown about the ground and raised.
            double hx = hipModel[0] * g, hy = ground - (ground - hipModel[1]) * g - raise, hz = hipModel[2] * g;
            double spread = 1.6 + rng.nextDouble(0, 0.3);
            double[] home = {cx * g + ux * rx * g * spread, ground, cz * g + uz * rz * g * spread};
            double reach = Math.sqrt((home[0] - hx) * (home[0] - hx) + (home[1] - hy) * (home[1] - hy) + (home[2] - hz) * (home[2] - hz));
            double total = reach * 1.6;
            double[] lengths = new double[segments];
            for (int j = 0; j < segments; j++) lengths[j] = total / segments * (j == segments - 1 ? 1.1 : 0.95 + 0.1 * j / Math.max(1, segments - 1));
            double sum = 0;
            for (double l : lengths) sum += l;
            for (int j = 0; j < segments; j++) lengths[j] *= total / sum;
            // Knees up and out (model up is -Y).
            double ox = ux, oy = -1.2, oz = uz, ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
            int side = Math.abs(ux) < 0.2 ? 0 : ux < 0 ? 1 : -1; // model +x is the body's left (x flips)
            stilts.add(new Stilt(hip, home, lengths, new double[]{ox / ol, oy / ol, oz / ol}, side));
        }
    }

    /** The inverse of a rotation-and-translation frame. */
    static Mat4 invertRigid(Mat4 m) {
        double[] r = m.rotation(), o = m.origin();
        double[] t = {r[0], r[3], r[6], r[1], r[4], r[7], r[2], r[5], r[8]};
        double[] io = {-(t[0] * o[0] + t[1] * o[1] + t[2] * o[2]), -(t[3] * o[0] + t[4] * o[1] + t[5] * o[2]), -(t[6] * o[0] + t[7] * o[1] + t[8] * o[2])};
        return Mat4.of(t, io);
    }

    // --- growths ------------------------------------------------------------------------------------

    /** Hexagonal comb cells on the part's upward face: chitin prisms, some filled with lit resin. */
    private void comb(Anatomy a, int part, double radius, double height, double lit, SeededRandom rng) {
        Face f = upFace(a, part);
        double cell = 1.6;
        int r = (int) Math.ceil(radius / cell);
        for (int q = -r; q <= r; q++) {
            for (int s = -r; s <= r; s++) {
                double u = cell * (q + s * 0.5), v = cell * s * 0.866;
                double d = Math.hypot(u, v);
                if (d > radius) continue;
                double h = Math.max(0.5, height * (1 - d / (radius + 0.01)) * rng.nextDouble(0.6, 1.1));
                Mat4 at = f.at(u + f.cu, v + f.cv, h / 2);
                pieces.add(new Piece(part, at, cell * 0.86, h, cell * 0.86, false));
                if (rng.chance(lit)) pieces.add(new Piece(part, f.at(u + f.cu, v + f.cv, h + 0.1), cell * 0.6, 0.25, cell * 0.6, true));
            }
        }
    }

    private void nodules(Anatomy a, int part, SeededRandom rng) {
        Face f = sideFace(a, part, rng.chance(0.5));
        for (int k = 0; k < 3; k++) {
            double u = rng.nextDouble(-0.35, 0.35) * f.w, v = rng.nextDouble(-0.35, 0.35) * f.h, s = rng.nextDouble(1, 1.8);
            pieces.add(new Piece(part, f.at(u + f.cu, v + f.cv, s / 2), s, s, s, true));
        }
    }

    /** A fan of chitin spines with lit tips from the top of the head, radial. */
    private void crown(Anatomy a, int head, SeededRandom rng) {
        Face f = upFace(a, head);
        int n = 5 + rng.nextInt(3);
        for (int k = 0; k < n; k++) {
            double ang = -70 + 140.0 * k / (n - 1);
            double len = rng.nextDouble(4, 6.5) * (1 - Math.abs(ang) / 200);
            Mat4 base = f.at(f.cu, f.cv + f.h * 0.15, 0).rotate(0, 0, 0).mul(tilt(ang, 18));
            pieces.add(new Piece(head, base.translate(0, len * 0.4, 0), 0.8, len * 0.8, 0.8, false));
            pieces.add(new Piece(head, base.translate(0, len * 0.85, 0), 0.55, len * 0.22, 0.55, true));
        }
    }

    /** A glowing core set into the side of the body, ringed by chitin plates. */
    private void core(Anatomy a, int body, SeededRandom rng) {
        Face f = sideFace(a, body, rng.chance(0.5));
        double s = Math.min(3.2, Math.min(f.w, f.h) * 0.4);
        pieces.add(new Piece(body, f.at(f.cu, f.cv, s * 0.25), s, s, s, true));
        ring(body, f.at(f.cu, f.cv, 0), s * 0.7, 6, s * 0.9, 35, rng);
    }

    /**
     * Small copies of the head budding off its cheek, and one more off that. A bud is the head's own cubes at half
     * size (then a quarter), centred just off the face, turned a little: upright like the head, not laid on the face.
     */
    private void buds(Anatomy a, int head, SeededRandom rng) {
        buds(a, head, rng, rng.chance(0.5));
    }

    private void buds(Anatomy a, int head, SeededRandom rng, boolean left) {
        Face f = sideFace(a, head, left);
        double[] box = a.mainBox(head);
        double[] c = {(box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2};
        double size = Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2]));
        double[] rot = f.base().rotation();
        double[] n = {rot[1], rot[4], rot[7]};
        double[] o = f.base().origin();
        double[] p1 = {o[0] + n[0] * size * 0.3, o[1] + n[1] * size * 0.3 + size * 0.1, o[2] + n[2] * size * 0.3};
        buds.add(new Bud(head, head, placed(p1, c, 0.5, rng.nextDouble(-15, 15), rng.nextDouble(-35, 35), rng.nextDouble(-25, 25)), 0.5));
        double[] p2 = {p1[0] + n[0] * size * 0.32, p1[1] - size * 0.18, p1[2] + n[2] * size * 0.32 + size * 0.1 * (rng.chance(0.5) ? 1 : -1)};
        buds.add(new Bud(head, head, placed(p2, c, 0.25, rng.nextDouble(-20, 20), rng.nextDouble(-50, 50), rng.nextDouble(-35, 35)), 0.25));
    }

    /** Puts a copy scaled by {@code scale} (scaled after this matrix) so its centre {@code c} lands on {@code at}. */
    private static Mat4 placed(double[] at, double[] c, double scale, double xr, double yr, double zr) {
        return Mat4.identity().translate(at[0], at[1], at[2]).rotate(xr, yr, zr).translate(-c[0] * scale, -c[1] * scale, -c[2] * scale);
    }

    /**
     * Where the head meets the body. Lifted: a lit core at the head's pivot in its parent's frame (where the head was),
     * ringed by chitin plates opening up round it. Not lifted: a collar of plates on the head's face toward the body.
     */
    private void neck(Anatomy a, int head, boolean lifted, SeededRandom rng) {
        if (lifted) {
            Anatomy.Part p = a.parts.get(head);
            Mat4 at = Mat4.identity().translate(p.x(), p.y(), p.z());
            pieces.add(new Piece(p.parent(), at, 2.6, 2.6, 2.6, true));
            ring(p.parent(), at.rotate(180, 0, 0), 1.4, 8, 4.5, 40, rng);
            return;
        }
        double[] hc = a.centre(head), bc = a.centre(a.body);
        Face f = bestFace(a, head, new double[]{bc[0] - hc[0], bc[1] - hc[1], bc[2] - hc[2]});
        ring(head, f.at(f.cu, f.cv, 0), Math.min(f.w, f.h) * 0.3, 8, 3.5, 55, rng);
    }

    /**
     * {@code n} chitin plates round a point, each leaning {@code open} degrees out from the frame's +Y.
     */
    private void ring(int frame, Mat4 at, double radius, int n, double length, double open, SeededRandom rng) {
        double phase = rng.nextDouble(0, 360);
        for (int k = 0; k < n; k++) {
            double ang = phase + 360.0 * k / n;
            Mat4 m = at.rotate(0, ang, 0).translate(0, 0, radius).rotate(open, 0, 0).translate(0, length / 2, 0);
            pieces.add(new Piece(frame, m, length * 0.55, length, 0.6, false));
        }
    }

    private void detach(Anatomy a, int limb, SeededRandom rng) {
        double[] b = a.mainBox(limb);
        double[] lo = {b[0], b[1], b[2]}, hi = {b[3], b[4], b[5]};
        int axis = 0;
        for (int k = 1; k < 3; k++) if (hi[k] - lo[k] > hi[axis] - lo[axis]) axis = k;
        // Toward whichever end lies further from the joint (a leg hangs +Y from its hip).
        int sign = Math.abs(hi[axis]) >= Math.abs(lo[axis]) ? 1 : -1;
        double length = sign > 0 ? hi[axis] : -lo[axis];
        detached.add(new Detach(limb, axis, sign, length, rng.nextDouble(0.68, 0.76), rng.nextDouble(0.3, 0.7), rng.nextDouble(0, Math.PI * 2)));
    }

    // --- faces --------------------------------------------------------------------------------------

    /**
     * A face of a part's main cube, as a frame: {@link #at} turns (u, v, out) on the face into the part's frame, with
     * out along the face's outward normal. (cu, cv) is the face's centre, w and h its size.
     */
    record Face(Mat4 base, double cu, double cv, double w, double h) {
        Mat4 at(double u, double v, double out) {
            return base.translate(u, out, v);
        }
    }

    /** The face of the part's main cube that points most up (model -Y) at rest. */
    static Face upFace(Anatomy a, int part) {
        return bestFace(a, part, new double[]{0, -1, 0});
    }

    static Face sideFace(Anatomy a, int part, boolean left) {
        return bestFace(a, part, new double[]{left ? 1 : -1, 0, 0});
    }

    private static Face bestFace(Anatomy a, int part, double[] want) {
        double[] b = a.mainBox(part);
        double[] rot = a.frames[part].rotation();
        Face best = null;
        double bestDot = -2;
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double[] n = new double[3];
                n[axis] = sign;
                double[] wn = {rot[0] * n[0] + rot[1] * n[1] + rot[2] * n[2], rot[3] * n[0] + rot[4] * n[1] + rot[5] * n[2],
                        rot[6] * n[0] + rot[7] * n[1] + rot[8] * n[2]};
                double dot = wn[0] * want[0] + wn[1] * want[1] + wn[2] * want[2];
                if (dot > bestDot) {
                    bestDot = dot;
                    best = face(b, axis, sign);
                }
            }
        }
        return best;
    }

    /** The face of box b on {@code axis} at {@code sign}, as a frame whose +Y is the outward normal. */
    static Face face(double[] b, int axis, int sign) {
        double[] c = {(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2};
        double[] size = {b[3] - b[0], b[4] - b[1], b[5] - b[2]};
        c[axis] = sign > 0 ? b[axis + 3] : b[axis];
        // Rotate +Y onto the normal; u and v run along the two other axes.
        double[] eul;
        int ua, va;
        switch (axis) {
            case 0 -> { eul = new double[]{0, 0, sign > 0 ? -90 : 90}; ua = 1; va = 2; }
            case 1 -> { eul = new double[]{sign > 0 ? 0 : 180, 0, 0}; ua = 0; va = 2; }
            default -> { eul = new double[]{sign > 0 ? 90 : -90, 0, 0}; ua = 0; va = 1; }
        }
        Mat4 base = Mat4.identity().translate(c[0], c[1], c[2]).rotate(eul[0], eul[1], eul[2]);
        return new Face(base, 0, 0, size[ua], size[va]);
    }

    private static double faceSpan(Anatomy a, int part) {
        Face f = upFace(a, part);
        return Math.min(f.w, f.h);
    }

    /** The top of the part, in the model's frame. */
    private static double[] topPoint(Anatomy a, int part) {
        double[] b = a.bounds[part];
        return new double[]{(b[0] + b[3]) / 2, b[1], (b[2] + b[5]) / 2};
    }

    /** A spine's lean: {@code ang} round the face, {@code out} degrees off its normal. */
    private static Mat4 tilt(double ang, double out) {
        return Mat4.identity().rotate(0, 0, ang * 0.9).rotate(out * (Math.abs(ang) < 20 ? 0.3 : 1), 0, 0);
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
    }
}
