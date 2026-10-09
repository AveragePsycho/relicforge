package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.Mat4;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Blight's own way with a Facsimile (project files blight/blight-ik-facsimile-survey.md, section 4). A Facsimile's
 * body is bones of known kinds, so nothing is guessed:
 * <ul>
 * <li>its faces are sealed over: every eye, mouth, tooth and borrowed face gets a chitin plate (half of them when
 * blighted, all when deep), so the thing that wears faces loses them;</li>
 * <li>deep, its growths (sacs, spines, extra eyes) are taken: hidden, with the Blight's spines where they were;</li>
 * <li>deep, its neck links come apart, each floating a little off the last, and a biped's free arms float off the
 * shoulder (its walking limbs stay on its own IK, stepping on the Hive's counts);</li>
 * <li>comb, crown, core and threads to the Hive, as on any creature ({@link Mangle}, read through an
 * {@link Anatomy} made from the bones).</li>
 * </ul>
 * Bone frames are body space (pixels, Y up). The Anatomy has a root (index 0, turning body space into a model's: half
 * a turn about Z) and bone {@code i} at index {@code i + 1}; pieces' frames are Anatomy indices.
 */
public final class FacsimileBlight {

    /** Materials that are a face's features: what the Blight seals over. */
    static final Set<String> FEATURES = Set.of("eye", "eye_shut", "eye_fish", "teeth", "fang", "mouth_teeth", "mouth_vertical",
            "face_human", "face_grin", "eyes_only", "face_half_r", "face_half_l", "mask", "palm", "player_head", "player_hat");

    /** A bone floating off its parent: {@code gap} pixels along the way it hangs, bobbing. */
    public record Split(int bone, double gap, double bob, double phase) {}

    public final Anatomy anatomy;
    /** Comb, crown, core, threads (its detached and lifted lists aren't used: a Facsimile comes apart its own way). */
    public final Mangle growths;
    /** Chitin plates over its features, and the spines that replace its growths. */
    public final List<Mangle.Piece> plates = new ArrayList<>();
    public final List<Split> splits = new ArrayList<>();
    /** Bones not drawn as they are (taken growths, and shattered bones, drawn as {@link Extra}s instead), by bone index. */
    public final boolean[] hidden;

    /**
     * One cube drawn where the body has none: a shard of a shattered bone, or a cube of a copy (a fan of arms, a crown of
     * heads). {@code frame} is body space, with the bone's stretch already in it; {@code stretch} is for the texture.
     */
    public record Extra(Mat4 frame, BodyPart.Cube cube, double stretch, long salt) {}

    /** A copy of a bone and all hung on it, placed by {@code at} in the bone's own frame. */
    /**
     * A copy of a bone's subtree at {@code at}, {@code scale} of its size. {@code rank} is how much it can be spared: 0 the
     * crown's heads, 1 a limb's first copy, 2 later fan copies, 3 copies of copies. Far away, the higher ranks go.
     */
    record Copy(int bone, Mat4 at, double scale, int rank, boolean spins) {}

    final int stage;
    /** Shattered bones: their cubes broken into twisting slabs (long ones) or nested cells (bulky ones). */
    final boolean[] shattered;
    final List<Copy> copies = new ArrayList<>();
    /** Each bone's subtree (itself first), for copies. */
    private int[][] subtree;
    /** How fast the head copies turn round the head (degrees a tick). */
    private double spin;

    private FacsimileBlight(Anatomy anatomy, Mangle growths, int bones, int stage) {
        this.anatomy = anatomy;
        this.growths = growths;
        this.hidden = new boolean[bones];
        this.shattered = new boolean[bones];
        this.stage = stage;
    }

    /** The bones as an Anatomy the generic planner reads (names from their kinds). */
    public static Anatomy anatomy(BodyAssembly.Assembled body) {
        List<Anatomy.Part> parts = new ArrayList<>();
        parts.add(new Anatomy.Part(-1, "root", 0, 24, 0, 0, 0, 180, List.of()));
        List<BodyAssembly.Placed> bones = body.bones();
        boolean firstTorso = true;
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            String name = switch (p.kind()) {
                case TORSO -> firstTorso ? "body" : "torso_" + i;
                case HEAD -> i == body.head() ? "head" : "skull_" + i;
                case NECK -> "neck_" + i;
                case JAW -> "jaw_" + i;
                case ARM -> "arm_" + i;
                case LEG -> "leg_" + i;
                case GROWTH -> "horn_" + i;
            };
            if (p.kind() == BodyAssembly.Kind.TORSO) firstTorso = false;
            List<double[]> boxes = new ArrayList<>();
            for (BodyPart.Cube c : p.cubes()) {
                double s = p.stretch();
                boxes.add(new double[]{Math.min(c.from()[0], c.to()[0]), Math.min(c.from()[1], c.to()[1]) * s, Math.min(c.from()[2], c.to()[2]),
                        Math.max(c.from()[0], c.to()[0]), Math.max(c.from()[1], c.to()[1]) * s, Math.max(c.from()[2], c.to()[2])});
            }
            parts.add(new Anatomy.Part(p.parent() + 1, name, p.pivot()[0], p.pivot()[1], p.pivot()[2], p.rot()[0], p.rot()[1], p.rot()[2], boxes));
        }
        return Anatomy.of(parts);
    }

    public static FacsimileBlight plan(BodyAssembly.Assembled body, long seed, int stage, List<Mutation> mutations) {
        Anatomy a = anatomy(body);
        Mangle growths = Mangle.plan(a, seed, stage, mutations);
        FacsimileBlight f = new FacsimileBlight(a, growths, body.bones().size(), stage);
        if (stage < Strain.BLIGHTED) return f;
        boolean deep = stage >= Strain.DEEP;
        SeededRandom rng = new SeededRandom(seed ^ 0x2F7A3C91D4E6B85BL);
        List<BodyAssembly.Placed> bones = body.bones();
        boolean biped = body.family().equals("biped");
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
            // Shattered (the Blight's geometry taking the flesh apart): limbs from blighted, necks and torsos when deep.
            boolean shatter = switch (p.kind()) {
                case ARM, LEG -> true;
                case NECK, TORSO -> deep;
                default -> false;
            };
            // Split (deep): necks and a biped's free arms come loose from what holds them, shattered or not.
            if (deep && p.kind() == BodyAssembly.Kind.NECK) {
                f.splits.add(new Split(i, rng.nextDouble(1.2, 2.0), rng.nextDouble(0.15, 0.35), rng.nextDouble(0, Math.PI * 2)));
            } else if (deep && p.kind() == BodyAssembly.Kind.ARM && biped && p.chain() == 0 && p.parent() >= 0
                    && bones.get(p.parent()).kind() == BodyAssembly.Kind.TORSO) {
                f.splits.add(new Split(i, rng.nextDouble(2.0, 3.2), rng.nextDouble(0.3, 0.6), rng.nextDouble(0, Math.PI * 2)));
            }
            if (shatter && !p.cubes().isEmpty()) {
                f.shattered[i] = true;
                f.hidden[i] = true;
                continue; // its features go dark in the shards (no plates to come loose from it)
            }
            // Sealed faces: a chitin plate over each face that shows a feature (the whole cube when the cube is one, an
            // eye stalk's ball), split by a thin slit of hive light, in the bone's (stretched) frame.
            int c = 0;
            for (BodyPart.Cube cube : p.cubes()) {
                c++;
                double roll = (Seeds.mix(seed + i * 977L + c * 131L) >>> 11) * 0x1.0p-53;
                if (!deep && roll > 0.5) continue;
                f.seal(i, cube, p.stretch());
            }
            if (!deep) continue;
            switch (p.kind()) {
                case GROWTH -> {
                    if (p.cubes().isEmpty()) break;
                    // Taken: its own cubes go, three chitin spines with lit tips grow where it was.
                    f.hidden[i] = true;
                    for (int k = 0; k < 3; k++) {
                        double len = rng.nextDouble(2.5, 4.5);
                        Mat4 base = Mat4.identity().rotate(rng.nextDouble(-35, 35), 0, -40 + 40 * k);
                        f.plates.add(new Mangle.Piece(i + 1, base.translate(0, len * 0.45, 0), 0.7, len * 0.9, 0.7, false));
                        f.plates.add(new Mangle.Piece(i + 1, base.translate(0, len * 0.95, 0), 0.5, len * 0.2, 0.5, true));
                    }
                }
                default -> {}
            }
        }
        if (deep) {
            f.copies(body, rng);
            f.copies.sort(java.util.Comparator.comparingInt(Copy::rank)); // the ones spared last first, for the budget
        }
        return f;
    }

    /**
     * Self-similar copies (deep): a biped's free arms fanned out in smaller and smaller copies either side of themselves;
     * a crown of small copies of its head turning round it (hollowed: more of them, and copies of the copies).
     */
    private void copies(BodyAssembly.Assembled body, SeededRandom rng) {
        List<BodyAssembly.Placed> bones = body.bones();
        int n = bones.size();
        List<List<Integer>> kids = new ArrayList<>();
        for (int i = 0; i < n; i++) kids.add(new ArrayList<>());
        for (int i = 0; i < n; i++) if (bones.get(i).parent() >= 0) kids.get(bones.get(i).parent()).add(i);
        subtree = new int[n][];
        for (int i = n - 1; i >= 0; i--) {
            List<Integer> t = new ArrayList<>();
            t.add(i);
            for (int k : kids.get(i)) for (int j : subtree[k]) t.add(j);
            subtree[i] = t.stream().mapToInt(Integer::intValue).toArray();
        }
        boolean hollowed = stage >= Strain.HOLLOWED;
        boolean biped = body.family().equals("biped");
        // Fans: each limb, copies swung out about its shoulder or hip, each smaller than the last (a biped's free arms
        // more of them; limbs it walks on fewer, the copies hanging off the real one as it steps).
        for (int i = 0; i < n; i++) {
            BodyAssembly.Placed p = bones.get(i);
            boolean limb = p.kind() == BodyAssembly.Kind.ARM || p.kind() == BodyAssembly.Kind.LEG;
            if (!limb || p.chain() != 0 || p.parent() < 0 || bones.get(p.parent()).kind() != BodyAssembly.Kind.TORSO) continue;
            boolean free = biped && p.kind() == BodyAssembly.Kind.ARM;
            int count = free ? (hollowed ? 3 : 2) : (hollowed ? 2 : 1);
            double step = rng.nextDouble(22, 32);
            for (int k = 1; k <= count; k++) {
                double scale = Math.pow(0.72, k);
                double ang = step * k * (p.side() < 0 ? -1 : 1);
                copies.add(new Copy(i, Mat4.identity().rotate(0, 0, ang).scale(scale, scale, scale), scale, k == 1 ? 1 : 2, false));
            }
        }
        // A crown of heads.
        int head = body.head();
        if (head >= 0 && head < n) {
            double[] hb = bounds(bones, subtree[head]);
            if (hb != null) {
                double[] c = {(hb[0] + hb[3]) / 2, (hb[1] + hb[4]) / 2, (hb[2] + hb[5]) / 2};
                double size = Math.max(hb[3] - hb[0], Math.max(hb[4] - hb[1], hb[5] - hb[2]));
                int count = hollowed ? 6 : 4;
                spin = rng.chance(0.5) ? 1.2 : -1.2;
                for (int k = 0; k < count; k++) {
                    Mat4 ring = Mat4.identity().translate(c[0], hb[4], c[2]).rotate(0, 360.0 * k / count, 0)
                            .translate(0, size * 0.15, size * 0.62).rotate(-38, 0, 0);
                    Mat4 at = ring.scale(0.42, 0.42, 0.42).translate(-c[0], -c[1], -c[2]);
                    copies.add(new Copy(head, at, 0.42, 0, true));
                    if (hollowed) {
                        // Copies of the copy: a smaller crown on each small head.
                        for (int q = 0; q < 3; q++) {
                            Mat4 sub = Mat4.identity().translate(c[0], hb[4], c[2]).rotate(0, 120.0 * q + 60, 0)
                                    .translate(0, size * 0.15, size * 0.62).rotate(-38, 0, 0).scale(0.42, 0.42, 0.42).translate(-c[0], -c[1], -c[2]);
                            copies.add(new Copy(head, at.mul(sub), 0.42 * 0.42, 3, true));
                        }
                    }
                }
            }
        }
    }

    /** The bounds (body pixels, in the first bone's frame at rest) of a subtree's own cubes: only the first bone's. */
    private static double[] bounds(List<BodyAssembly.Placed> bones, int[] tree) {
        BodyAssembly.Placed p = bones.get(tree[0]);
        double[] b = null;
        for (BodyPart.Cube c : p.cubes()) {
            double s = p.stretch();
            double[] lo = {Math.min(c.from()[0], c.to()[0]), Math.min(c.from()[1], c.to()[1]) * s, Math.min(c.from()[2], c.to()[2])};
            double[] hi = {Math.max(c.from()[0], c.to()[0]), Math.max(c.from()[1], c.to()[1]) * s, Math.max(c.from()[2], c.to()[2])};
            if (b == null) b = new double[]{lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]};
            else for (int k = 0; k < 3; k++) { b[k] = Math.min(b[k], lo[k]); b[k + 3] = Math.max(b[k + 3], hi[k]); }
        }
        return b;
    }

    /**
     * This frame's shards and copies (after {@link #apply} has moved the bones). Features on them go dark: the Blight
     * never shows an eye or a mouth.
     */
    public List<Extra> warp(BodyAssembly.Assembled body, Mat4[] frames, double time) {
        return warp(body, frames, time, DETAIL_NEAR);
    }

    /** Detail levels for {@link #warp}: up close everything, middle distance fewer copies and cells, far only shards. */
    public static final int DETAIL_FAR = 0, DETAIL_MID = 1, DETAIL_NEAR = 2;

    /** The most boxes a blighted Facsimile adds at each stage (Blighted, Deep, Hollowed): its draw cost's ceiling. */
    public static int budget(int stage) {
        return stage >= Strain.HOLLOWED ? 420 : stage >= Strain.DEEP ? 280 : 140;
    }

    /**
     * This frame's shards and copies at a level of {@code detail}: far off, no copies but the crown and no cells within
     * cells, and fewer slabs. The body's own shards are always all drawn (a missing one is a hole); copies stop at
     * {@link #budget} boxes, the ones that can best be spared first.
     */
    public List<Extra> warp(BodyAssembly.Assembled body, Mat4[] frames, double time, int detail) {
        List<Extra> out = new ArrayList<>();
        List<BodyAssembly.Placed> bones = body.bones();
        double gap = stage >= Strain.HOLLOWED ? 3.0 : stage >= Strain.DEEP ? 1.8 : 0.8;
        double twist = stage >= Strain.HOLLOWED ? 45 : stage >= Strain.DEEP ? 30 : 12;
        int depth = Math.min(detail, stage >= Strain.HOLLOWED ? 2 : stage >= Strain.DEEP ? 1 : 0);
        int budget = budget(stage);
        for (int i = 0; i < bones.size() && i < frames.length; i++) {
            if (!shattered[i]) continue;
            BodyAssembly.Placed p = bones.get(i);
            int c = 0;
            for (BodyPart.Cube cube : p.cubes()) {
                shatter(out, frames[i], dark(cube), p.stretch(), gap, twist, depth, detail == DETAIL_FAR ? 3 : 5, time, i * 977L + (c++) * 131L);
            }
        }
        for (int k = 0; k < copies.size(); k++) {
            Copy cp = copies.get(k);
            if (cp.rank() > detail + 1) break; // sorted by rank
            if (cp.bone() >= frames.length) continue;
            Mat4 root = frames[cp.bone()];
            Mat4 at = cp.at();
            if (cp.spins()) at = Mat4.identity().rotate(0, time * spin, 0).mul(at);
            // Copy = root * at * root^-1, applied to every bone hung on it.
            Mat4 t = root.mul(at).mul(Mangle.invertRigid(root));
            for (int j : subtree[cp.bone()]) {
                if (j >= frames.length || hidden[j] && !shattered[j]) continue;
                BodyAssembly.Placed p = bones.get(j);
                int c = 0;
                Mat4 frame = null;
                for (BodyPart.Cube cube : p.cubes()) {
                    c++;
                    if (tiny(cube, p.stretch(), cp.scale())) continue; // a talon at a fifth of its size is a speck
                    if (out.size() >= budget) return out;
                    if (frame == null) frame = t.mul(frames[j]).scale(1, p.stretch(), 1);
                    out.add(new Extra(frame, dark(cube), p.stretch(), j * 977L + (c - 1) * 131L + k * 7919L));
                }
            }
        }
        return out;
    }

    /**
     * A cube taken apart: a long one into slabs across its length, each turned the other way round the long axis (the
     * turn breathing slowly), drawn apart; a bulky one into eight cells, each a little shrunk and turned, and (deeper) each
     * cell into eight again. Small ones just come loose a little.
     */
    private static void shatter(List<Extra> out, Mat4 frame, BodyPart.Cube cube, double stretch, double gap, double twist, int depth,
                                int slabs, double time, long salt) {
        double[] lo = {Math.min(cube.from()[0], cube.to()[0]), Math.min(cube.from()[1], cube.to()[1]), Math.min(cube.from()[2], cube.to()[2])};
        double[] hi = {Math.max(cube.from()[0], cube.to()[0]), Math.max(cube.from()[1], cube.to()[1]), Math.max(cube.from()[2], cube.to()[2])};
        double[] size = {hi[0] - lo[0], (hi[1] - lo[1]) * stretch, hi[2] - lo[2]};
        int axis = size[0] >= size[1] && size[0] >= size[2] ? 0 : size[1] >= size[2] ? 1 : 2;
        double mid = Math.max(Math.min(size[0], size[1]), Math.min(Math.max(size[0], size[1]), size[2]));
        double vol = size[0] * size[1] * size[2];
        if (size[axis] >= 1.8 * mid && size[axis] >= 3) {
            int k = (int) Math.max(2, Math.min(slabs, Math.round(size[axis] / 3.5)));
            double len = (hi[axis] - lo[axis]) / k;
            for (int i = 0; i < k; i++) {
                double[] a = lo.clone(), b = hi.clone();
                a[axis] = lo[axis] + len * i;
                b[axis] = a[axis] + len;
                double sign = (i % 2 == 0 ? 1 : -1);
                double ang = sign * twist * (0.6 + 0.4 * Math.sin(time * 0.05 + i * 1.7 + (salt & 15)));
                // Drawn apart along the axis, by the gap, about the middle.
                double spread = (i - (k - 1) / 2.0) * gap;
                out.add(piece(frame, cube, a, b, stretch, axis, ang, spread, 1, salt + i));
            }
        } else if (depth > 0 && vol > 90) {
            cells(out, frame, cube, lo, hi, stretch, gap, twist, depth, time, salt);
        } else {
            out.add(piece(frame, cube, lo, hi, stretch, axis, twist * 0.3 * Math.sin(time * 0.04 + (salt & 7)), 0, 1, salt));
        }
    }

    private static void cells(List<Extra> out, Mat4 frame, BodyPart.Cube cube, double[] lo, double[] hi, double stretch, double gap,
                              double twist, int depth, double time, long salt) {
        double[] m = {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2};
        for (int q = 0; q < 8; q++) {
            double[] a = new double[3], b = new double[3];
            for (int k = 0; k < 3; k++) {
                boolean upper = ((q >> k) & 1) != 0;
                a[k] = upper ? m[k] : lo[k];
                b[k] = upper ? hi[k] : m[k];
            }
            double[] sz = {b[0] - a[0], (b[1] - a[1]) * stretch, b[2] - a[2]};
            if (depth > 1 && sz[0] * sz[1] * sz[2] > 40) {
                cells(out, frame, cube, a, b, stretch, gap * 0.6, twist * 0.7, depth - 1, time, salt * 31 + q);
                continue;
            }
            // Each cell pushed out from the middle by the gap, shrunk a little, turned a little about its own middle.
            double[] c = {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
            double[] dir = {Math.signum(c[0] - m[0]), Math.signum(c[1] - m[1]), Math.signum(c[2] - m[2])};
            double ang = ((q * 2654435761L) % 3 - 1) * twist * 0.5 * (0.7 + 0.3 * Math.sin(time * 0.05 + q));
            Mat4 push = Mat4.identity().translate(dir[0] * gap * 0.5, dir[1] * gap * 0.5, dir[2] * gap * 0.5);
            out.add(piece(frame.mul(push), cube, a, b, stretch, q % 3, ang, 0, 0.86, salt * 17 + q));
        }
    }

    /**
     * A part of a cube ({@code a} to {@code b}, the cube's own coordinates, unstretched) as its own cube: turned
     * {@code ang} degrees about {@code axis} round its middle, moved {@code spread} along that axis, shrunk to
     * {@code shrink}, with the bone's stretch applied last.
     */
    private static Extra piece(Mat4 frame, BodyPart.Cube cube, double[] a, double[] b, double stretch, int axis, double ang, double spread,
                               double shrink, long salt) {
        double cx = (a[0] + b[0]) / 2, cy = (a[1] + b[1]) / 2 * stretch, cz = (a[2] + b[2]) / 2;
        double[] mv = new double[3];
        mv[axis] = spread;
        double rx = axis == 0 ? ang : 0, ry = axis == 1 ? ang : 0, rz = axis == 2 ? ang : 0;
        Mat4 m = frame.translate(cx + mv[0], cy + mv[1], cz + mv[2]).rotate(rx, ry, rz).scale(shrink, shrink, shrink)
                .translate(-cx, -cy, -cz).scale(1, stretch, 1);
        return new Extra(m, new BodyPart.Cube(a, b, cube.mat(), cube.faces()), stretch, salt);
    }

    /** Whether a cube drawn at {@code scale} would be under a pixel across at its widest. */
    private static boolean tiny(BodyPart.Cube cube, double stretch, double scale) {
        double w = Math.abs(cube.to()[0] - cube.from()[0]), h = Math.abs(cube.to()[1] - cube.from()[1]) * stretch,
                d = Math.abs(cube.to()[2] - cube.from()[2]);
        return Math.max(w, Math.max(h, d)) * scale < 1.0;
    }

    /** Darkened cubes, made once (the body's cubes don't change). */
    private final Map<BodyPart.Cube, BodyPart.Cube> darkened = new java.util.IdentityHashMap<>();

    /** The cube with every feature it shows turned to dark chitin. */
    private BodyPart.Cube dark(BodyPart.Cube cube) {
        return darkened.computeIfAbsent(cube, FacsimileBlight::darken);
    }

    private static BodyPart.Cube darken(BodyPart.Cube cube) {
        String mat = FEATURES.contains(cube.mat()) ? "dark" : cube.mat();
        Map<String, String> faces = cube.faces();
        if (faces != null && !faces.isEmpty()) {
            Map<String, String> f = new java.util.HashMap<>(faces);
            f.replaceAll((k, v) -> FEATURES.contains(v) ? "dark" : v);
            faces = f;
        }
        return mat.equals(cube.mat()) && faces == cube.faces() ? cube : new BodyPart.Cube(cube.from(), cube.to(), mat, faces);
    }

    /** Plates over a cube's features (nothing if it shows none). */
    private void seal(int bone, BodyPart.Cube cube, double stretch) {
        double[] lo = cube.from(), hi = cube.to();
        double x0 = Math.min(lo[0], hi[0]), x1 = Math.max(lo[0], hi[0]), y0 = Math.min(lo[1], hi[1]) * stretch, y1 = Math.max(lo[1], hi[1]) * stretch,
                z0 = Math.min(lo[2], hi[2]), z1 = Math.max(lo[2], hi[2]);
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2, w = x1 - x0, h = y1 - y0, d = z1 - z0;
        if (FEATURES.contains(cube.mat())) {
            plates.add(new Mangle.Piece(bone + 1, Mat4.identity().translate(cx, cy, cz), w + 0.5, h + 0.5, d + 0.5, false));
            return;
        }
        Map<String, String> faces = cube.faces();
        if (faces == null) return;
        double t = 0.7;
        for (Map.Entry<String, String> e : faces.entrySet()) {
            if (!FEATURES.contains(e.getValue())) continue;
            // Face, its outward normal (body space: north is -Z) and its size across.
            double nx = 0, ny = 0, nz = 0, a, b;
            switch (e.getKey()) {
                case "north" -> { nz = -1; a = w; b = h; }
                case "south" -> { nz = 1; a = w; b = h; }
                case "west" -> { nx = -1; a = d; b = h; }
                case "east" -> { nx = 1; a = d; b = h; }
                case "up" -> { ny = 1; a = w; b = d; }
                case "down" -> { ny = -1; a = w; b = d; }
                default -> { continue; }
            }
            double px = cx + nx * (w / 2 + t / 2), py = cy + ny * (h / 2 + t / 2), pz = cz + nz * (d / 2 + t / 2);
            double sx = nx != 0 ? t : w + 0.4, sy = ny != 0 ? t : h + 0.4, sz = nz != 0 ? t : d + 0.4;
            plates.add(new Mangle.Piece(bone + 1, Mat4.identity().translate(px, py, pz), sx, sy, sz, false));
            // The slit: across the face, a little proud of the plate.
            double lx = px + nx * t * 0.5, ly = py + ny * t * 0.5, lz = pz + nz * t * 0.5;
            double slit = 0.45;
            double ax = nx != 0 ? 0.2 : ny != 0 ? a * 0.7 : a * 0.7, ay = ny != 0 ? 0.2 : slit, az = nz != 0 ? 0.2 : ny != 0 ? slit : a * 0.7;
            plates.add(new Mangle.Piece(bone + 1, Mat4.identity().translate(lx, ly - (ny == 0 ? b * 0.05 : 0), lz), ax, ay, az, true));
        }
    }

    /**
     * Moves the posed bone frames (body space) for one frame: every split bone and everything hung on it floats
     * {@code gap} (plus its bob) along the way it hangs from its parent. Adds a thread {from, to} (body space) across
     * each gap opened.
     */
    public void apply(BodyAssembly.Assembled body, Mat4[] frames, double time, List<double[]> threads) {
        if (splits.isEmpty()) return;
        List<BodyAssembly.Placed> bones = body.bones();
        double[][] own = new double[frames.length][];
        for (Split s : splits) {
            int parent = bones.get(s.bone()).parent();
            if (parent < 0 || s.bone() >= frames.length) continue;
            double[] from = frames[parent].origin(), to = frames[s.bone()].origin();
            double[] d = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
            double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            if (len < 1e-6) {
                double[] r = frames[s.bone()].rotation();
                d = new double[]{r[1], r[4], r[7]}; // its own up
                len = 1;
            }
            double g = s.gap() + s.bob() * Math.sin(time * 0.09 + s.phase());
            own[s.bone()] = new double[]{d[0] / len * g, d[1] / len * g, d[2] / len * g};
        }
        double[][] delta = new double[frames.length][];
        for (int i = 0; i < frames.length && i < bones.size(); i++) {
            int parent = bones.get(i).parent();
            double[] inherited = parent >= 0 && parent < i ? delta[parent] : null;
            double[] d = inherited;
            if (own[i] != null) {
                double[] base = frames[i].origin();
                if (inherited != null) base = new double[]{base[0] + inherited[0], base[1] + inherited[1], base[2] + inherited[2]};
                d = inherited == null ? own[i] : new double[]{inherited[0] + own[i][0], inherited[1] + own[i][1], inherited[2] + own[i][2]};
                threads.add(new double[]{base[0], base[1], base[2], base[0] + own[i][0], base[1] + own[i][1], base[2] + own[i][2]});
            }
            delta[i] = d;
            if (d != null) {
                double[] o = frames[i].origin();
                frames[i] = Mat4.of(frames[i].rotation(), new double[]{o[0] + d[0], o[1] + d[1], o[2] + d[2]});
            }
        }
    }
}
