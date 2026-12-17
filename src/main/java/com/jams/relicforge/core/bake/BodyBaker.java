package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.FaceUv;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomDress;
import com.jams.relicforge.core.infected.BloomLod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Bakes an assembled body into a {@link BakedBody} (horde rework W1). Pure and thread-safe: run it off the render
 * thread.
 *
 * <ul>
 * <li><b>Parts.</b> A bone that never moves in any sampled clip and is a growth, a "rooted" growth or a limb's end is
 * welded into its nearest animated ancestor: its cubes are carried into that ancestor's space at rest (its own stretch
 * and any steady turn included). The rest are parts.</li>
 * <li><b>Full mesh.</b> Every face FacsimileModel's body pass draws, less faces hidden inside another cube of the same
 * part (each corner, pushed 0.01 px out, inside that one cube: never a face anyone could see). Block-textured faces
 * go to {@link BakedBody#fixtures}, special materials to {@link BakedBody#specials}.</li>
 * <li><b>Mid mesh.</b> One hull box per trunk, head and limb bone in its main material (Bloomed clothes are many
 * one-pixel strips, so "the largest cubes" alone left bodies full of holes), then the largest head and growth cubes,
 * {@link #MID_BOXES} in all; hidden faces removed among those.</li>
 * <li><b>Far mesh.</b> BloomLod's flat boxes on the trunk, head, upper arms and upper legs.</li>
 * </ul>
 * Colours and texture rectangles are exactly FacsimileModel's (skin tint, BloomDress dyes, FaceUv.rect with its salt).
 */
public final class BodyBaker {
    private BodyBaker() {}

    public static final int MID_BOXES = 40;
    public static final int MAX_PARTS = 16;
    /** How far a face is pushed out before testing whether a cube covers it, pixels. */
    static final double PUSH = 0.01;
    private static final double EPS = 1e-4;

    /**
     * A white texel of the Facsimile atlas (facsimile.png): the far mesh's flat boxes sample it, so every tier draws in
     * one render type. BakeAtlasTest checks the texel stays white.
     */
    public static final int WHITE_X = 273, WHITE_Y = 68;
    public static final float WHITE_U = (WHITE_X + 0.5f) / FacsimileAtlas.SIZE, WHITE_V = (WHITE_Y + 0.5f) / FacsimileAtlas.SIZE;
    /** The far boxes' face shading (as the crowd figure drew them): north, south, west, east, up, down. */
    static final float[] FAR_SHADE = {0.9f, 0.9f, 0.8f, 0.8f, 1f, 0.6f};

    /** Bodies that had more animated bones than {@link #MAX_PARTS} and were capped (a log line each, through {@link #warn}). */
    public static final java.util.concurrent.atomic.AtomicInteger OVERFLOWS = new java.util.concurrent.atomic.AtomicInteger();
    /** Where warnings go (core has no logger): the client sets this to its log. */
    public static volatile Consumer<String> warn = s -> { };

    /**
     * Bakes a body. {@code full} false leaves the full meshes for later ({@link #withFull}): far and mid are what a crowd
     * draws.
     */
    public static BakedBody bake(BodyAssembly.Assembled body, BodyGenome g, String skinMaterial, boolean full) {
        Plan plan = plan(body);
        int[] dyes = BloomBodies.bloomed(g) ? BloomDress.of(g.seed()).dyes() : null;
        List<List<Entry>> cubes = entries(body, plan);
        BakedMesh[] fullMeshes = full ? meshes(cubes, null, plan, g, skinMaterial, dyes) : null;
        List<List<Entry>> midCubes = midCubes(body, plan, cubes);
        BakedMesh[] mid = meshes(midCubes, midPick(midCubes, plan.parts()), plan, g, skinMaterial, dyes);
        BakedMesh[] far = BloomBodies.bloomed(g) ? far(BloomLod.of(g.seed()), plan.role(), plan.parts()) : mid;
        List<BakedBody.Fixture> fixtures = new ArrayList<>();
        List<BakedBody.Special> specials = new ArrayList<>();
        extras(cubes, fixtures, specials);
        String key = ClipLibrary.rigKey(body, plan.bone(), plan.parent());
        ClipSet clips = ClipLibrary.of(body, plan.bone(), plan.role(), key);
        return new BakedBody(g.seed(), plan.parent(), plan.pivot(), plan.restRot(), plan.base(), plan.bone(), plan.partOf(),
                plan.role(), plan.headPart(), fullMeshes, mid, far, fixtures, specials, (float) body.scale(),
                (float) body.heightBlocks(), (float) body.widthBlocks(), key.hashCode(), clips, false, body, skinMaterial);
    }

    /** The same body with its full meshes baked (the hero tier's). */
    public static BakedBody withFull(BakedBody b, BodyGenome g) {
        if (b.hasFull() || b.source == null) return b;
        Plan plan = plan(b.source);
        int[] dyes = BloomBodies.bloomed(g) ? BloomDress.of(g.seed()).dyes() : null;
        return b.withFull(meshes(entries(b.source, plan), null, plan, g, b.skinMaterial, dyes));
    }

    /**
     * Per bone of an assembled body, 3x4 row-major: from the bone's own frame at rest to its part's frame, welded bones
     * folded in as the bake folds them (identity for a part's own bone). The hero layer (horde rework W6) moves carved
     * wound quads, which are in a bone's frame, into the part mesh with it.
     */
    public static double[][] welds(BodyAssembly.Assembled body) {
        return plan(body).weld();
    }

    /**
     * Bakes a body for {@link BonedBody} (horde rework W7): one mesh per bone, in the bone's own space with its stretch
     * applied, drawn on the live pose (FacsimileModel's bone frames: animation, IK, clearance, the Blight's mangling).
     * No bone is welded: any bone can be moved by something live. Faces are removed only when hidden inside another
     * cube of the same bone. Skin quads are white and flagged {@link BakedMesh#SKIN} (the drawer multiplies in the
     * body's skin colour, so a thrall's ash needs no second bake); dyes are baked in. Pure; run it off the render thread.
     */
    public static BonedBody bakeBones(BodyAssembly.Assembled body, BodyGenome g, String skinMaterial) {
        List<BodyAssembly.Placed> bones = body.bones();
        int n = bones.size();
        List<List<Entry>> per = new ArrayList<>(n);
        double[] id = M.identity();
        for (int i = 0; i < n; i++) {
            BodyAssembly.Placed b = bones.get(i);
            List<Entry> es = new ArrayList<>(b.cubes().size());
            for (int c = 0; c < b.cubes().size(); c++) es.add(new Entry(i, c, b.cubes().get(c), b.stretch(), id));
            per.add(es);
        }
        int[] dyes = BloomBodies.bloomed(g) ? BloomDress.of(g.seed()).dyes() : null;
        BakedMesh[] mesh = meshes(per, null, g.seed(), g.tint(), skinMaterial, dyes, BONED);
        BakedMesh[] bare = meshes(per, null, g.seed(), g.tint(), skinMaterial, dyes, BARE);
        List<BakedBody.Fixture> fixtures = new ArrayList<>();
        List<BakedBody.Special> specials = new ArrayList<>();
        extras(per, fixtures, specials);
        return new BonedBody(body, g.seed(), g.tint() & 0xFFFFFF, skinMaterial, dyes, mesh, bare, fixtures, specials);
    }

    /**
     * Bone {@code bone} of a boned body again with the cubes in {@code dropped} left out and faces hidden only by the
     * cubes that are left (a carved wound opens a cube that hid its neighbours' faces).
     */
    static BakedMesh boneWithout(BonedBody b, int bone, boolean[] dropped, int[] dyes) {
        BodyAssembly.Placed p = b.source.bones().get(bone);
        List<Entry> es = new ArrayList<>(p.cubes().size());
        boolean[][] keep = {new boolean[p.cubes().size()]};
        double[] id = M.identity();
        for (int c = 0; c < p.cubes().size(); c++) {
            es.add(new Entry(bone, c, p.cubes().get(c), p.stretch(), id));
            keep[0][c] = dropped == null || c >= dropped.length || !dropped[c];
        }
        return meshes(List.of(es), keep, b.seed, b.tint, b.skinMaterial, dyes, BONED)[0];
    }

    // ---------------------------------------------------------------------------------------------------------- parts

    /**
     * Which bones are parts and how welded bones hang off them.
     *
     * @param weld per bone, 3x4: from its part's frame to the bone's own frame at rest (identity for a part's bone)
     */
    record Plan(int[] bone, int[] parent, int[] partOf, byte[] role, int headPart, float[] pivot, float[] restRot,
                float[] base, double[][] weld) {
        int parts() {
            return bone.length;
        }
    }

    static Plan plan(BodyAssembly.Assembled body) {
        List<BodyAssembly.Placed> bones = body.bones();
        int n = bones.size();
        ClipLibrary.Motion motion = ClipLibrary.motion(body);
        boolean[] isPart = new boolean[n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            BodyAssembly.Placed b = bones.get(i);
            boolean weldable = b.kind() == BodyAssembly.Kind.GROWTH || b.role().equals("rooted")
                    || ((b.kind() == BodyAssembly.Kind.ARM || b.kind() == BodyAssembly.Kind.LEG) && b.role().equals("end"));
            isPart[i] = b.parent() < 0 || !(weldable && motion.still()[i]);
            if (isPart[i]) count++;
        }
        if (count > MAX_PARTS) {
            OVERFLOWS.incrementAndGet();
            warn.accept("Relicforge: a body has " + count + " animated bones (cap " + MAX_PARTS + "); welding its last leaves");
            // Weld leaves (parts with no part below them), last first, until the cap holds: their motion is lost.
            while (count > MAX_PARTS) {
                int leaf = -1;
                for (int i = n - 1; i > 0 && leaf < 0; i--) {
                    if (!isPart[i]) continue;
                    boolean hasChild = false;
                    for (int j = i + 1; j < n && !hasChild; j++) if (isPart[j] && partAncestor(bones, isPart, j) == i) hasChild = true;
                    if (!hasChild) leaf = i;
                }
                if (leaf < 0) break;
                isPart[leaf] = false;
                count--;
            }
        }
        int[] partIndex = new int[n];
        int[] bone = new int[count];
        int p = 0;
        for (int i = 0; i < n; i++) {
            partIndex[i] = isPart[i] ? p : -1;
            if (isPart[i]) bone[p++] = i;
        }
        int[] partOf = new int[n];
        double[][] weld = new double[n][];
        for (int i = 0; i < n; i++) {
            BodyAssembly.Placed b = bones.get(i);
            if (isPart[i]) {
                partOf[i] = partIndex[i];
                weld[i] = M.identity();
            } else {
                partOf[i] = partOf[b.parent()];
                weld[i] = M.mul(weld[b.parent()], local(b, motion.base()[i]));
            }
        }
        int[] parent = new int[count];
        float[] pivot = new float[count * 3], restRot = new float[count * 3], base = new float[count * 12];
        byte[] role = new byte[count];
        boolean[] taken = new boolean[BakedBody.OTHER + 1];
        int headPart = -1;
        for (int k = 0; k < count; k++) {
            int i = bone[k];
            BodyAssembly.Placed b = bones.get(i);
            parent[k] = b.parent() < 0 ? -1 : partOf[b.parent()];
            for (int a = 0; a < 3; a++) {
                pivot[k * 3 + a] = (float) b.pivot()[a];
                restRot[k * 3 + a] = (float) b.rot()[a];
            }
            double[] bm = b.parent() < 0 ? M.translation(b.pivot()) : M.mul(weld[b.parent()], M.translation(b.pivot()));
            for (int a = 0; a < 12; a++) base[k * 12 + a] = (float) bm[a];
            byte r = roleOf(body, i, b);
            if (r != BakedBody.OTHER && taken[r]) r = BakedBody.OTHER;
            if (r != BakedBody.OTHER) taken[r] = true;
            role[k] = r;
            if (i == body.head()) headPart = k;
        }
        return new Plan(bone, parent, partOf, role, headPart, pivot, restRot, base, weld);
    }

    private static int partAncestor(List<BodyAssembly.Placed> bones, boolean[] isPart, int i) {
        int q = bones.get(i).parent();
        while (q >= 0 && !isPart[q]) q = bones.get(q).parent();
        return q;
    }

    private static byte roleOf(BodyAssembly.Assembled body, int i, BodyAssembly.Placed b) {
        boolean upper = b.role().equals("upper"), lower = b.role().equals("lower");
        boolean left = b.side() < 0;
        return switch (b.kind()) {
            case TORSO -> b.parent() < 0 ? BakedBody.TORSO : BakedBody.CHEST;
            case HEAD -> i == body.head() ? BakedBody.HEAD : BakedBody.OTHER;
            case ARM -> upper ? (left ? BakedBody.ARM_UPPER_L : BakedBody.ARM_UPPER_R)
                    : lower ? (left ? BakedBody.ARM_LOWER_L : BakedBody.ARM_LOWER_R) : BakedBody.OTHER;
            case LEG -> upper ? (left ? BakedBody.LEG_UPPER_L : BakedBody.LEG_UPPER_R)
                    : lower ? (left ? BakedBody.LEG_LOWER_L : BakedBody.LEG_LOWER_R) : BakedBody.OTHER;
            default -> BakedBody.OTHER;
        };
    }

    /** A bone's frame in its parent's: translate(pivot) * rotate(rot + offsets), as BodyPose.fk. */
    static double[] local(BodyAssembly.Placed b, double[] off) {
        return M.mul(M.translation(b.pivot()), M.rotation(b.rot()[0] + off[0], b.rot()[1] + off[1], b.rot()[2] + off[2]));
    }

    // ---------------------------------------------------------------------------------------------------------- cubes

    /** One cube in its part's space (its inverse, normals and bounds worked out only for cubes that get drawn). */
    static final class Entry {
        final int bone, index;
        /** The cube index its texture patch is salted by (a hull takes its main cube's, so it wears the same patch). */
        int saltIndex;
        final BodyPart.Cube cube;
        final double stretch;
        /** Cube space (stretch included) to part space. */
        final double[] m;
        final boolean special, textured, solid;
        final double area;
        /** Part space back to cube space; part-space unit normal of each face; part-space bounds (lazy). */
        private double[] inv;
        private double[][] normal;
        private double[] lo, hi;
        /** A mid-level hull (see midCubes). */
        boolean hull;

        Entry(int bone, int index, BodyPart.Cube cube, double stretch, double[] weld) {
            this.bone = bone;
            this.index = index;
            this.saltIndex = index;
            this.cube = cube;
            this.stretch = stretch;
            this.m = M.mulScaleY(weld, stretch);
            double dx = cube.to()[0] - cube.from()[0], dy = (cube.to()[1] - cube.from()[1]) * stretch, dz = cube.to()[2] - cube.from()[2];
            this.special = FacsimileAtlas.special(cube.mat());
            this.textured = cube.textured();
            this.solid = !special && !textured && Math.abs(dx) > 1e-6 && Math.abs(dy) > 1e-6 && Math.abs(dz) > 1e-6;
            this.area = 2 * (Math.abs(dx * dy) + Math.abs(dy * dz) + Math.abs(dx * dz));
        }

        private void prepare() {
            if (normal != null) return;
            double[] i = M.invert(m);
            double[][] nr = new double[6][3];
            for (int f = 0; f < 6; f++) M.normal(m, i, NORMALS[f], nr[f]);
            double[] l = new double[3], h = new double[3];
            Arrays.fill(l, Double.MAX_VALUE);
            Arrays.fill(h, -Double.MAX_VALUE);
            double[] w = new double[3];
            for (int c = 0; c < 8; c++) {
                M.apply(m, (c & 1) == 0 ? cube.from()[0] : cube.to()[0], (c & 2) == 0 ? cube.from()[1] : cube.to()[1],
                        (c & 4) == 0 ? cube.from()[2] : cube.to()[2], w);
                for (int a = 0; a < 3; a++) {
                    l[a] = Math.min(l[a], w[a]);
                    h[a] = Math.max(h[a], w[a]);
                }
            }
            inv = i;
            lo = l;
            hi = h;
            normal = nr;
        }

        double[] normal(int f) {
            prepare();
            return normal[f];
        }

        double[] lo() {
            prepare();
            return lo;
        }

        double[] hi() {
            prepare();
            return hi;
        }

        /** Whether this cube holds part-space point p (its own space, from/to, a hair of slack). */
        boolean holds(double[] p, double[] scratch) {
            prepare();
            M.apply(inv, p[0], p[1], p[2], scratch);
            for (int a = 0; a < 3; a++) {
                double f = Math.min(cube.from()[a], cube.to()[a]), t = Math.max(cube.from()[a], cube.to()[a]);
                if (scratch[a] < f - EPS || scratch[a] > t + EPS) return false;
            }
            return true;
        }
    }

    static List<List<Entry>> entries(BodyAssembly.Assembled body, Plan plan) {
        List<List<Entry>> out = new ArrayList<>(plan.parts());
        for (int p = 0; p < plan.parts(); p++) out.add(new ArrayList<>());
        List<BodyAssembly.Placed> bones = body.bones();
        for (int i = 0; i < bones.size(); i++) {
            BodyAssembly.Placed b = bones.get(i);
            List<BodyPart.Cube> cs = b.cubes();
            for (int c = 0; c < cs.size(); c++) out.get(plan.partOf()[i]).add(new Entry(i, c, cs.get(c), b.stretch(), plan.weld()[i]));
        }
        return out;
    }

    static void extras(List<List<Entry>> parts, List<BakedBody.Fixture> fixtures, List<BakedBody.Special> specials) {
        for (int p = 0; p < parts.size(); p++) {
            for (Entry e : parts.get(p)) {
                if (!e.special && !e.textured) continue;
                float[] frame = M.toFloat(e.m);
                if (e.special) {
                    specials.add(new BakedBody.Special(p, e.bone, e.index, e.cube, e.stretch, frame));
                    continue;
                }
                if (!e.textured) continue;
                for (int f = 0; f < 6; f++) {
                    String face = FaceUv.FACES[f];
                    String tex = e.cube.texOf(face);
                    if (tex != null) fixtures.add(new BakedBody.Fixture(p, e.bone, e.index, e.cube, e.stretch, frame, f, tex,
                            e.cube.fit().contains(face), e.cube.glow().contains(face)));
                }
            }
        }
    }

    /** Cube index of a mid mesh hull (in a quad's src). */
    public static final int HULL = 0x1FFF;

    /**
     * The mid level's cubes: per structural bone (trunk, head, limbs) one hull box round its cubes, in its main material
     * (a sleeve of cloth strips reads as one sleeve at 12-24 blocks), shrunk 0.01 px so details flush with it win; then
     * the cubes that carry what the hull can't show: the head's (face, hair) and every growth's. Cloth strips inside a
     * hull are left out.
     */
    static List<List<Entry>> midCubes(BodyAssembly.Assembled body, Plan plan, List<List<Entry>> parts) {
        List<List<Entry>> out = new ArrayList<>(parts.size());
        List<BodyAssembly.Placed> bones = body.bones();
        for (int p = 0; p < parts.size(); p++) {
            List<Entry> keep = new ArrayList<>();
            Map<Integer, List<Entry>> byBone = new java.util.TreeMap<>();
            for (Entry e : parts.get(p)) byBone.computeIfAbsent(e.bone, k -> new ArrayList<>()).add(e);
            for (Map.Entry<Integer, List<Entry>> en : byBone.entrySet()) {
                int bi = en.getKey();
                BodyAssembly.Placed b = bones.get(bi);
                boolean structural = b.kind() != BodyAssembly.Kind.GROWTH && !b.role().equals("rooted");
                List<Entry> es = en.getValue();
                if (!structural) {
                    keep.addAll(es);
                    continue;
                }
                double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                Map<String, Double> areaOf = new java.util.TreeMap<>();
                Map<String, Integer> firstOf = new java.util.HashMap<>();
                for (Entry e : es) {
                    if (e.special || e.textured) {
                        keep.add(e);
                        continue;
                    }
                    for (int a = 0; a < 3; a++) {
                        lo[a] = Math.min(lo[a], Math.min(e.cube.from()[a], e.cube.to()[a]));
                        hi[a] = Math.max(hi[a], Math.max(e.cube.from()[a], e.cube.to()[a]));
                    }
                    areaOf.merge(e.cube.mat(), e.area, Double::sum);
                    firstOf.putIfAbsent(e.cube.mat(), e.index);
                    // The head's own cubes (a face, eyes, a mouth) show on its surface: kept as details.
                    if (b.kind() == BodyAssembly.Kind.HEAD) keep.add(e);
                }
                if (areaOf.isEmpty()) continue;
                String main = null;
                for (Map.Entry<String, Double> m : areaOf.entrySet()) if (main == null || m.getValue() > areaOf.get(main)) main = m.getKey();
                double in = 0.01;
                BodyPart.Cube hull = new BodyPart.Cube(new double[]{lo[0] + in, lo[1] + in, lo[2] + in},
                        new double[]{hi[0] - in, hi[1] - in, hi[2] - in}, main, Map.of());
                Entry h = new Entry(bi, HULL, hull, b.stretch(), plan.weld()[bi]);
                h.saltIndex = firstOf.get(main);
                h.hull = true;
                keep.add(0, h);
            }
            out.add(keep);
        }
        return out;
    }

    /**
     * The cubes the mid mesh keeps (per part, a flag per entry): every hull, then the largest of the rest, MID_BOXES in
     * all, each part keeping at least one.
     */
    static boolean[][] midPick(List<List<Entry>> parts, int count) {
        boolean[][] keep = new boolean[count][];
        List<int[]> all = new ArrayList<>();
        int kept = 0;
        for (int p = 0; p < count; p++) {
            List<Entry> es = parts.get(p);
            keep[p] = new boolean[es.size()];
            int best = -1;
            boolean hasHull = false;
            for (int i = 0; i < es.size(); i++) {
                if (es.get(i).hull) {
                    keep[p][i] = true;
                    kept++;
                    hasHull = true;
                }
            }
            for (int i = 0; i < es.size(); i++) {
                if (es.get(i).special || es.get(i).hull) continue;
                all.add(new int[]{p, i});
                if (best < 0 || es.get(i).area > es.get(best).area) best = i;
            }
            if (best >= 0 && !hasHull) {
                keep[p][best] = true;
                kept++;
            }
        }
        all.sort((x, y) -> {
            int c = Double.compare(parts.get(y[0]).get(y[1]).area, parts.get(x[0]).get(x[1]).area);
            if (c != 0) return c;
            return x[0] != y[0] ? Integer.compare(x[0], y[0]) : Integer.compare(x[1], y[1]);
        });
        for (int[] e : all) {
            if (kept >= MID_BOXES) break;
            if (keep[e[0]][e[1]]) continue;
            keep[e[0]][e[1]] = true;
            kept++;
        }
        return keep;
    }

    // ---------------------------------------------------------------------------------------------------------- faces

    /** A face's corners in FacsimileModel's top-left, top-right, bottom-right, bottom-left order, cube space. */
    static void corners(BodyPart.Cube c, int f, double[][] out) {
        double x0 = c.from()[0], y0 = c.from()[1], z0 = c.from()[2], x1 = c.to()[0], y1 = c.to()[1], z1 = c.to()[2];
        double[][] q = switch (f) {
            case 0 -> new double[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
            case 1 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
            case 2 -> new double[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
            case 3 -> new double[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case 4 -> new double[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};
        };
        for (int k = 0; k < 4; k++) System.arraycopy(q[k], 0, out[k], 0, 3);
    }

    static final double[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    static BakedMesh[] meshes(List<List<Entry>> parts, boolean[][] keep, Plan plan, BodyGenome g, String skinMaterial,
                                      int[] dyes) {
        return meshes(parts, keep, g.seed(), g.tint(), skinMaterial, dyes, CROWD);
    }

    /** {@link #meshes} modes: the crowd's (skin quads carry the tint), a boned body's (skin quads white, flagged SKIN),
     *  a boned body's bare borrowed heads (only player_head cubes, drawn as cube() draws them with no face worn). */
    static final int CROWD = 0, BONED = 1, BARE = 2;

    static BakedMesh[] meshes(List<List<Entry>> parts, boolean[][] keep, long seed, int tint, String skinMaterial, int[] dyes, int mode) {
        BakedMesh[] out = new BakedMesh[parts.size()];
        double[][] cs = new double[4][3];
        double[] pushed = new double[12], w = new double[3], scratch = new double[3];
        float[] corners = new float[12];
        tint &= 0xFFFFFF;
        for (int p = 0; p < parts.size(); p++) {
            List<Entry> es = parts.get(p);
            BakedMesh.Builder mb = new BakedMesh.Builder();
            // The cubes that can hide a face: solid ones this level keeps.
            int[] covers = new int[es.size()];
            int nc = 0;
            for (int j = 0; j < es.size(); j++) if (es.get(j).solid && (keep == null || keep[p][j])) covers[nc++] = j;
            covers = Arrays.copyOf(covers, nc);
            CoverGrid grid = new CoverGrid(es, covers);
            double[] pt = new double[3];
            for (int i = 0; i < es.size(); i++) {
                Entry e = es.get(i);
                if (mode == BARE ? !e.cube.mat().equals("player_head") : e.special) continue;
                if (keep != null && !keep[p][i]) continue;
                BodyPart.Cube c = e.cube;
                boolean glow = c.mat().equals("glow");
                for (int f = 0; f < 6; f++) {
                    String face = FaceUv.FACES[f];
                    if (e.textured && c.texOf(face) != null) continue;
                    corners(c, f, cs);
                    double[] n = e.normal(f);
                    for (int k = 0; k < 4; k++) {
                        M.apply(e.m, cs[k][0], cs[k][1], cs[k][2], w);
                        for (int a = 0; a < 3; a++) {
                            corners[k * 3 + a] = (float) w[a];
                            pushed[k * 3 + a] = w[a] + n[a] * PUSH;
                        }
                    }
                    if (hidden(es, grid.near(pushed), i, pushed, pt, scratch)) continue;
                    String mat = c.faces().getOrDefault(face, c.mat());
                    boolean skin = mat.equals("skin") || !FacsimileAtlas.has(mat);
                    float[] sz = mode == CROWD ? FaceUv.size(c, f, e.stretch) : liveSize(c, f, e.stretch);
                    float[] uv = FaceUv.rect(FaceUv.region(skinMaterial, mat), f, sz[0], sz[1], seed + e.bone * 977L + e.saltIndex * 131L);
                    int rgb = skin ? (mode == CROWD ? tint : 0xFFFFFF) : 0xFFFFFF;
                    if (!skin && dyes != null) {
                        int ds = BloomDress.slot(mat);
                        if (ds >= 0) rgb = dyes[ds] & 0xFFFFFF;
                    }
                    // Emitted as FacsimileModel.quad does: top-left, bottom-left, bottom-right, top-right.
                    float[] em = {corners[0], corners[1], corners[2], corners[9], corners[10], corners[11],
                            corners[6], corners[7], corners[8], corners[3], corners[4], corners[5]};
                    mb.add((float) n[0], (float) n[1], (float) n[2], em, uv[0], uv[1], uv[2], uv[3], rgb, f, glow,
                            e.bone << 16 | e.index << 3 | f);
                    if (mode != CROWD && skin) mb.flags[mb.n - 1] |= BakedMesh.SKIN;
                    // A face on an axis the cube runs backwards along (from > to) sits on the other side from where its
                    // normal points: never culled as facing away.
                    int ax = f < 2 ? 2 : f < 4 ? 0 : 1;
                    if (mode != CROWD && c.from()[ax] > c.to()[ax]) mb.flags[mb.n - 1] |= BakedMesh.NOCULL;
                }
            }
            out[p] = mb.build();
        }
        return out;
    }

    /**
     * A face's size as FacsimileModel.cube works it out (floats first, then the stretch), so a tiled patch's rounding
     * lands on the same texel offset as the per-cube path at every stretch.
     */
    static float[] liveSize(BodyPart.Cube c, int f, double stretch) {
        float x0 = (float) c.from()[0], y0 = (float) c.from()[1], z0 = (float) c.from()[2];
        float x1 = (float) c.to()[0], y1 = (float) c.to()[1], z1 = (float) c.to()[2];
        float dx = x1 - x0, dy = (float) ((y1 - y0) * stretch), dz = z1 - z0;
        return switch (f) {
            case 0, 1 -> new float[]{dx, dy};
            case 2, 3 -> new float[]{dz, dy};
            default -> new float[]{dx, dz};
        };
    }

    /**
     * Cover cubes by the cells of a 2 px grid they overlap (part space), so a face is only tested against cubes round
     * its first corner: a cube that holds the face holds that corner. (A big part has hundreds of cubes.)
     */
    static final class CoverGrid {
        private static final double CELL = 2;
        private static final int[] NONE = new int[0];
        private final int[] all;
        private final Map<Long, int[]> cells;

        CoverGrid(List<Entry> es, int[] covers) {
            all = covers;
            if (covers.length <= 24) {
                cells = null;
                return;
            }
            Map<Long, List<Integer>> build = new java.util.HashMap<>();
            for (int j : covers) {
                Entry e = es.get(j);
                double[] lo = e.lo(), hi = e.hi();
                int x0 = cell(lo[0] - EPS), y0 = cell(lo[1] - EPS), z0 = cell(lo[2] - EPS);
                int x1 = cell(hi[0] + EPS), y1 = cell(hi[1] + EPS), z1 = cell(hi[2] + EPS);
                for (int x = x0; x <= x1; x++)
                    for (int y = y0; y <= y1; y++)
                        for (int z = z0; z <= z1; z++) build.computeIfAbsent(key(x, y, z), k -> new ArrayList<>()).add(j);
            }
            cells = new java.util.HashMap<>();
            for (Map.Entry<Long, List<Integer>> en : build.entrySet())
                cells.put(en.getKey(), en.getValue().stream().mapToInt(Integer::intValue).toArray());
        }

        int[] near(double[] pushed) {
            if (cells == null) return all;
            int[] c = cells.get(key(cell(pushed[0]), cell(pushed[1]), cell(pushed[2])));
            return c == null ? NONE : c;
        }

        private static int cell(double v) {
            return (int) Math.floor(v / CELL);
        }

        private static long key(int x, int y, int z) {
            return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
        }
    }

    /** Whether the face (its four corners pushed out, part space) lies wholly inside one other of the part's cover cubes. */
    static boolean hidden(List<Entry> es, int[] covers, int self, double[] pushed, double[] pt, double[] scratch) {
        double lx = Double.MAX_VALUE, ly = Double.MAX_VALUE, lz = Double.MAX_VALUE, hx = -Double.MAX_VALUE, hy = -Double.MAX_VALUE, hz = -Double.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            lx = Math.min(lx, pushed[k * 3]);
            ly = Math.min(ly, pushed[k * 3 + 1]);
            lz = Math.min(lz, pushed[k * 3 + 2]);
            hx = Math.max(hx, pushed[k * 3]);
            hy = Math.max(hy, pushed[k * 3 + 1]);
            hz = Math.max(hz, pushed[k * 3 + 2]);
        }
        for (int j : covers) {
            if (j == self) continue;
            Entry o = es.get(j);
            double[] olo = o.lo(), ohi = o.hi();
            if (lx < olo[0] - EPS || ly < olo[1] - EPS || lz < olo[2] - EPS
                    || hx > ohi[0] + EPS || hy > ohi[1] + EPS || hz > ohi[2] + EPS) continue;
            boolean all = true;
            for (int k = 0; k < 4 && all; k++) {
                pt[0] = pushed[k * 3];
                pt[1] = pushed[k * 3 + 1];
                pt[2] = pushed[k * 3 + 2];
                all = o.holds(pt, scratch);
            }
            if (all) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------- far

    /** BloomLod's boxes on the parts: trunk, head, upper arms (the right mirrored), both upper legs (the right mirrored). */
    static BakedMesh[] far(BloomLod lod, byte[] role, int parts) {
        BakedMesh.Builder[] mb = new BakedMesh.Builder[parts];
        for (int p = 0; p < parts; p++) mb[p] = new BakedMesh.Builder();
        int torso = Math.max(0, find(role, BakedBody.TORSO));
        float[][] boxes = lod.boxes();
        for (int i = 0; i < boxes.length; i++) {
            float[] b = boxes[i];
            int host = (int) b[0];
            switch (host) {
                case BloomLod.TORSO -> box(mb[torso], b, false, i);
                case BloomLod.HEAD -> box(mb[orElse(find(role, BakedBody.HEAD), torso)], b, false, i);
                case BloomLod.ARM_L -> box(mb[orElse(find(role, BakedBody.ARM_UPPER_L), torso)], b, false, i);
                case BloomLod.ARM_R -> box(mb[orElse(find(role, BakedBody.ARM_UPPER_R), torso)], b, true, i);
                default -> {
                    box(mb[orElse(find(role, BakedBody.LEG_UPPER_L), torso)], b, false, i);
                    box(mb[orElse(find(role, BakedBody.LEG_UPPER_R), torso)], b, true, i);
                }
            }
        }
        BakedMesh[] out = new BakedMesh[parts];
        for (int p = 0; p < parts; p++) out[p] = mb[p].build();
        return out;
    }

    private static int find(byte[] role, byte r) {
        for (int p = 0; p < role.length; p++) if (role[p] == r) return p;
        return -1;
    }

    private static int orElse(int a, int b) {
        return a >= 0 ? a : b;
    }

    private static void box(BakedMesh.Builder mb, float[] b, boolean mirror, int index) {
        float x0 = mirror ? -b[4] : b[1], x1 = mirror ? -b[1] : b[4];
        BodyPart.Cube c = new BodyPart.Cube(new double[]{x0, b[2], b[3]}, new double[]{x1, b[5], b[6]}, "skin", Map.of());
        double[][] cs = new double[4][3];
        float[] em = new float[12];
        int rgb = (int) b[7];
        for (int f = 0; f < 6; f++) {
            corners(c, f, cs);
            int[] order = {0, 3, 2, 1};
            for (int k = 0; k < 4; k++) for (int a = 0; a < 3; a++) em[k * 3 + a] = (float) cs[order[k]][a];
            double[] n = NORMALS[f];
            mb.add((float) n[0], (float) n[1], (float) n[2], em, WHITE_U, WHITE_V, WHITE_U, WHITE_V, shade(rgb, FAR_SHADE[f]), f, false,
                    0xFFFF << 16 | index << 3 | f);
        }
    }

    static int shade(int rgb, float s) {
        int r = Math.round(((rgb >> 16) & 255) * s), g = Math.round(((rgb >> 8) & 255) * s), b = Math.round((rgb & 255) * s);
        return r << 16 | g << 8 | b;
    }

    // ---------------------------------------------------------------------------------------------------------- stand-in

    private static final Map<Long, Object[]> STAND_INS = new ConcurrentHashMap<>();

    /** The six-part stand-in figure for a seed (see {@link BakedBody#farOnly}). */
    static BakedBody standIn(long seed) {
        BloomLod lod = BloomLod.of(seed);
        double lean = lod.lean();
        Object[] rig = STAND_INS.computeIfAbsent(Double.doubleToLongBits(lean), k -> standInRig(lean));
        BodyAssembly.Assembled body = (BodyAssembly.Assembled) rig[0];
        Plan plan = (Plan) rig[1];
        ClipSet clips = (ClipSet) rig[2];
        String key = (String) rig[3];
        BakedMesh[] far = far(lod, plan.role(), plan.parts());
        return new BakedBody(seed, plan.parent(), plan.pivot(), plan.restRot(), plan.base(), plan.bone(), plan.partOf(), plan.role(),
                plan.headPart(), null, far, far, List.of(), List.of(), 1f, 2f, 0.6f, key.hashCode(), clips, true, null, "skin_waxy");
    }

    /** A plain figure as the crowd figure drew it: hips at 12, arms on the trunk at 10, head at 12, leaning by its plan. */
    private static Object[] standInRig(double lean) {
        List<BodyAssembly.Placed> bones = new ArrayList<>();
        double arm = 78 - 0.4 * lean;   // as the Bloomed plans hold their arms out (Dweller 76, Stack 65, Blind 62)
        bones.add(placed(-1, 0, 12, 0, -lean, BodyAssembly.Kind.TORSO, "torso", 0, 0));
        bones.add(placed(0, -2, 0, 0, lean, BodyAssembly.Kind.LEG, "upper", -1, 0));
        bones.add(placed(0, 2, 0, 0, lean, BodyAssembly.Kind.LEG, "upper", 1, 0));
        bones.add(placed(0, -6, 10, 0, arm, BodyAssembly.Kind.ARM, "upper", -1, 0));
        bones.add(placed(0, 6, 10, 0, arm, BodyAssembly.Kind.ARM, "upper", 1, 0));
        bones.add(placed(0, 0, 12, 0, lean, BodyAssembly.Kind.HEAD, "head", 0, 0));
        BodyAssembly.Assembled body = new BodyAssembly.Assembled(List.copyOf(bones), new double[]{-6, 0, -4}, new double[]{6, 32, 4},
                28, 5, 1, "biped", lean);
        Plan plan = plan(body);
        String key = ClipLibrary.rigKey(body, plan.bone(), plan.parent());
        ClipSet clips = ClipLibrary.of(body, plan.bone(), plan.role(), key);
        return new Object[]{body, plan, clips, key};
    }

    private static BodyAssembly.Placed placed(int parent, double x, double y, double z, double rotX, BodyAssembly.Kind kind,
                                              String role, int side, int chain) {
        return new BodyAssembly.Placed(parent, new double[]{x, y, z}, new double[]{rotX, 0, 0}, 1, kind, role, side, 0, chain, List.of());
    }

    // ---------------------------------------------------------------------------------------------------------- matrices

    /** 3x4 row-major affine matrices in doubles (bake time only). */
    static final class M {
        private M() {}

        static double[] identity() {
            return new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
        }

        static double[] translation(double[] t) {
            return new double[]{1, 0, 0, t[0], 0, 1, 0, t[1], 0, 0, 1, t[2]};
        }

        static double[] scaleY(double s) {
            return new double[]{1, 0, 0, 0, 0, s, 0, 0, 0, 0, 1, 0};
        }

        /** Rz(z) * Ry(y) * Rx(x), degrees (Mat4.rotate). */
        static double[] rotation(double xd, double yd, double zd) {
            double x = Math.toRadians(xd), y = Math.toRadians(yd), z = Math.toRadians(zd);
            double sx = Math.sin(x), cx = Math.cos(x), sy = Math.sin(y), cy = Math.cos(y), sz = Math.sin(z), cz = Math.cos(z);
            return new double[]{cz * cy, -sz * cx + cz * sy * sx, sz * sx + cz * sy * cx, 0,
                    sz * cy, cz * cx + sz * sy * sx, -cz * sx + sz * sy * cx, 0,
                    -sy, cy * sx, cy * cx, 0};
        }

        static double[] mul(double[] a, double[] b) {
            double[] r = new double[12];
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 4; j++) {
                    double s = a[i * 4] * b[j] + a[i * 4 + 1] * b[4 + j] + a[i * 4 + 2] * b[8 + j];
                    if (j == 3) s += a[i * 4 + 3];
                    r[i * 4 + j] = s;
                }
            }
            return r;
        }

        static void apply(double[] m, double x, double y, double z, double[] out) {
            out[0] = m[0] * x + m[1] * y + m[2] * z + m[3];
            out[1] = m[4] * x + m[5] * y + m[6] * z + m[7];
            out[2] = m[8] * x + m[9] * y + m[10] * z + m[11];
        }

        /** m * scaleY(s), without the intermediate. */
        static double[] mulScaleY(double[] m, double s) {
            return new double[]{m[0], m[1] * s, m[2], m[3], m[4], m[5] * s, m[6], m[7], m[8], m[9] * s, m[10], m[11]};
        }

        /** A face normal carried by m (inverse {@code inv}): through the inverse transpose (m may stretch along an axis), unit length. */
        static void normal(double[] m, double[] inv, double[] n, double[] out) {
            double x = inv[0] * n[0] + inv[4] * n[1] + inv[8] * n[2];
            double y = inv[1] * n[0] + inv[5] * n[1] + inv[9] * n[2];
            double z = inv[2] * n[0] + inv[6] * n[1] + inv[10] * n[2];
            double l = Math.sqrt(x * x + y * y + z * z);
            if (l < 1e-12 || Math.abs(det(m)) < 1e-12) {
                // A flat stretch (0): the rotation alone.
                x = m[0] * n[0] + m[1] * n[1] + m[2] * n[2];
                y = m[4] * n[0] + m[5] * n[1] + m[6] * n[2];
                z = m[8] * n[0] + m[9] * n[1] + m[10] * n[2];
                l = Math.max(1e-12, Math.sqrt(x * x + y * y + z * z));
            }
            out[0] = x / l;
            out[1] = y / l;
            out[2] = z / l;
        }

        static double det(double[] m) {
            return m[0] * (m[5] * m[10] - m[6] * m[9]) - m[1] * (m[4] * m[10] - m[6] * m[8]) + m[2] * (m[4] * m[9] - m[5] * m[8]);
        }

        static double[] invert(double[] m) {
            double a = m[0], b = m[1], c = m[2], d = m[4], e = m[5], f = m[6], g = m[8], h = m[9], i = m[10];
            double A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
            double det = a * A + b * B + c * C;
            if (Math.abs(det) < 1e-12) {
                // Singular (a zero stretch): a flat cube. Never a cover; its normals fall back to the rotation.
                return identity();
            }
            double inv = 1 / det;
            double[] r = new double[12];
            r[0] = A * inv;
            r[1] = -(b * i - c * h) * inv;
            r[2] = (b * f - c * e) * inv;
            r[4] = B * inv;
            r[5] = (a * i - c * g) * inv;
            r[6] = -(a * f - c * d) * inv;
            r[8] = C * inv;
            r[9] = -(a * h - b * g) * inv;
            r[10] = (a * e - b * d) * inv;
            r[3] = -(r[0] * m[3] + r[1] * m[7] + r[2] * m[11]);
            r[7] = -(r[4] * m[3] + r[5] * m[7] + r[6] * m[11]);
            r[11] = -(r[8] * m[3] + r[9] * m[7] + r[10] * m[11]);
            return r;
        }

        static float[] toFloat(double[] m) {
            float[] f = new float[12];
            for (int k = 0; k < 12; k++) f[k] = (float) m[k];
            return f;
        }
    }
}
