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
    /** Bones not drawn (taken growths), by bone index. */
    public final boolean[] hidden;

    private FacsimileBlight(Anatomy anatomy, Mangle growths, int bones) {
        this.anatomy = anatomy;
        this.growths = growths;
        this.hidden = new boolean[bones];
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
        FacsimileBlight f = new FacsimileBlight(a, growths, body.bones().size());
        if (stage < Strain.BLIGHTED) return f;
        boolean deep = stage >= Strain.DEEP;
        SeededRandom rng = new SeededRandom(seed ^ 0x2F7A3C91D4E6B85BL);
        List<BodyAssembly.Placed> bones = body.bones();
        boolean biped = body.family().equals("biped");
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed p = bones.get(i);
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
                case NECK -> f.splits.add(new Split(i, rng.nextDouble(1.2, 2.0), rng.nextDouble(0.15, 0.35), rng.nextDouble(0, Math.PI * 2)));
                case ARM -> {
                    if (biped && p.chain() == 0 && p.parent() >= 0 && bones.get(p.parent()).kind() == BodyAssembly.Kind.TORSO) {
                        f.splits.add(new Split(i, rng.nextDouble(2.0, 3.2), rng.nextDouble(0.3, 0.6), rng.nextDouble(0, Math.PI * 2)));
                    }
                }
                default -> {}
            }
        }
        return f;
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
