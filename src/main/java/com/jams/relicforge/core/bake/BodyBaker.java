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
 * <li><b>Mid and far meshes</b> (horde rework R3): made from the full body itself by {@link BodyGrid}: its cubes
 * sampled into a grid per part, coarsened to 2 px cells (mid) or 4 px cells (far, at most {@link #FAR_BOXES} boxes a
 * part), boxed, and each face coloured by the averaged texels of the full mesh under it. So growths, wear and mould
 * stay in the right place and colour at every distance, and a tier change only loses resolution.</li>
 * <li><b>Posture</b> ({@link Posture}): a per-seed stance added to the parts' rest rotations, and the clips' arm swing
 * scaled per seed: no cost per frame.</li>
 * </ul>
 * Colours and texture rectangles are exactly FacsimileModel's (skin tint, BloomDress dyes, FaceUv.rect with its salt).
 */
public final class BodyBaker {
    private BodyBaker() {}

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
     * Bakes a body. {@code full} false leaves the full meshes out of the result ({@link #withFull} brings them back):
     * far and mid are what a crowd draws. The full meshes are always worked out, as mid and far are made from them.
     */
    public static BakedBody bake(BodyAssembly.Assembled body, BodyGenome g, String skinMaterial, boolean full) {
        return bake(body, g, skinMaterial, full, BloomBodies.bloomed(g) ? Posture.of(g.seed()) : null);
    }

    /** {@link #bake} with a given posture ({@code null}: the assembly's own stance and the rig's own clips). */
    public static BakedBody bake(BodyAssembly.Assembled body, BodyGenome g, String skinMaterial, boolean full, Posture.Pick pick) {
        Plan plan = plan(body);
        boolean bloomed = BloomBodies.bloomed(g);
        int[] dyes = bloomed ? BloomDress.of(g.seed()).dyes() : null;
        Coat coat = coat(body, g);
        List<List<Entry>> cubes = entries(body, plan, coat);
        BakedMesh[] fullMeshes = fullMeshes(cubes, plan, g, skinMaterial, dyes, coat);
        BakedMesh[] far = far(body, plan, cubes, fullMeshes, g.tint() & 0xFFFFFF);
        BakedMesh[] mid = mid(body, plan, g, skinMaterial, dyes, coat, fullMeshes);
        List<BakedBody.Fixture> fixtures = new ArrayList<>();
        List<BakedBody.Special> specials = new ArrayList<>();
        extras(cubes, fixtures, specials);
        String key = ClipLibrary.rigKey(body, plan.bone(), plan.parent());
        ClipSet clips = ClipLibrary.of(body, plan.bone(), plan.role(), key);
        if (pick != null) clips = ClipLibrary.swung(clips, plan.role(), key, pick.swing());
        float[] turns = turns(plan.restRot(), clips.base, plan.role(), pick);
        return new BakedBody(g.seed(), plan.parent(), plan.pivot(), posed(plan.restRot(), turns), carry(turns, plan.role()),
                plan.base(),
                plan.bone(), plan.partOf(), plan.role(), plan.headPart(), full ? fullMeshes : null, mid, far, fixtures,
                specials, (float) body.scale(), (float) body.heightBlocks(), (float) body.widthBlocks(), key.hashCode(), clips,
                false, body, skinMaterial);
    }

    /** The same body with its full meshes baked (the hero tier's). */
    public static BakedBody withFull(BakedBody b, BodyGenome g) {
        if (b.hasFull() || b.source == null) return b;
        Plan plan = plan(b.source);
        int[] dyes = BloomBodies.bloomed(g) ? BloomDress.of(g.seed()).dyes() : null;
        Coat coat = coat(b.source, g);
        return b.withFull(fullMeshes(entries(b.source, plan, coat), plan, g, b.skinMaterial, dyes, coat));
    }

    /**
     * A posture's turns for a plan (null without a posture), aimed from the body's still stance: its rest turns plus
     * the clips' still offsets ({@code still}, parts*3, may be null).
     */
    static float[] turns(float[] rest, float[] still, byte[] role, Posture.Pick pick) {
        if (pick == null) return null;
        float[] stand = rest.clone();
        if (still != null) for (int i = 0; i < stand.length; i++) stand[i] += still[i];
        return Posture.offsets(pick, role, stand);
    }

    /** Rest rotations with a posture's turns added (a copy; the plan's own when there are none). */
    static float[] posed(float[] rest, float[] turns) {
        if (turns == null) return rest;
        float[] r = rest.clone();
        for (int i = 0; i < r.length; i++) r[i] += turns[i];
        return r;
    }

    /** The arm carriage of a posture's turns, which arm-using clips take back (null when there are none). */
    static float[] carry(float[] turns, byte[] role) {
        return turns == null ? null : Posture.carry(turns, role);
    }

    // ---------------------------------------------------------------------------------------------------------- mould

    /**
     * The mould pass's hook (horde rework R6, agreed with R3): a body's coat of mould, laid on at bake time. Pure (same
     * body, same coat), called off the render thread for every bake; null = no mould. R6's BloomMould.rects is wired
     * in here once Jams approves its look.
     */
    @FunctionalInterface
    public interface Mould {
        Coat coat(BodyAssembly.Assembled body, BodyGenome g);
    }

    /**
     * A patch of mould on one face of one cube: {@code s0..s1, t0..t1} the part of the face it covers, as
     * FaceUv.at measures a face (0..1 from its top-left as seen from outside); {@code u0..v1} the atlas rectangle of
     * its mould tile. Drawn as a quad lifted 0.15 px off the face, flagged {@link BakedMesh#MOULD}, with the cube's
     * src ({@code bone << 16 | cube << 3 | face}) so a carve can drop the patches of the faces it opens.
     */
    public record Rect(int bone, int cube, int face, float s0, float t0, float s1, float t1, float u0, float v0, float u1,
                       float v1) {}

    /** A small cube of thick mould (bone space, unbreakable), added to the body like any of its cubes. */
    public record Tuft(int bone, BodyPart.Cube cube) {}

    /**
     * @param decals face decals (a plain head's eyes and mouth): drawn as mould rects are but over them
     *               ({@link #DECAL_LIFT}), flagged {@link BakedMesh#DECAL} as well, never at mid
     */
    public record Coat(List<Rect> rects, List<Tuft> tufts, List<Rect> decals) {
        public static final Coat NONE = new Coat(List.of(), List.of());

        public Coat(List<Rect> rects, List<Tuft> tufts) {
            this(rects, tufts, List.of());
        }
    }

    /** Set by the mould pass (R6); null = no mould. */
    public static volatile Mould mould = null;

    /**
     * How far a mould patch and a face decal are lifted off their face in the mesh, pixels: what keeps them off the face
     * in the depth buffer at the full mesh's furthest range (48-64 blocks). Close by that lift reads as a shell standing
     * off the body (Jams 2026-12-19, a Blind's head at one block), so the drawers pull them back in by distance:
     * {@link #liftBack}.
     */
    public static final float MOULD_LIFT = 0.15f, DECAL_LIFT = 0.25f;

    /** The share of the mesh's lift a quad keeps at {@code blocks} from the camera: all of it from 48 blocks, 1/15 close. */
    public static float liftScale(double blocks) {
        return (float) Math.max(1 / 15.0, Math.min(1, blocks / 48));
    }

    /** How far (pixels, along its normal) to move a quad back toward its face at that lift scale; 0 for a body quad. */
    public static float liftBack(int flags, float scale) {
        if ((flags & BakedMesh.MOULD) == 0) return 0;
        return ((flags & BakedMesh.DECAL) != 0 ? DECAL_LIFT : MOULD_LIFT) * (1 - scale);
    }

    static Coat coat(BodyAssembly.Assembled body, BodyGenome g) {
        Mould m = mould;
        if (m == null) return Coat.NONE;
        Coat c = m.coat(body, g);
        return c == null ? Coat.NONE : c;
    }

    /** The body's cubes with the coat's tufts added (their cube index after the bone's own). */
    static List<List<Entry>> entries(BodyAssembly.Assembled body, Plan plan, Coat coat) {
        List<List<Entry>> out = entries(body, plan);
        if (coat.tufts().isEmpty()) return out;
        int[] next = new int[body.bones().size()];
        for (int i = 0; i < next.length; i++) next[i] = body.bones().get(i).cubes().size();
        for (Tuft t : coat.tufts()) {
            if (t.bone() < 0 || t.bone() >= next.length) continue;
            BodyAssembly.Placed b = body.bones().get(t.bone());
            out.get(plan.partOf()[t.bone()]).add(new Entry(t.bone(), next[t.bone()]++, t.cube(), b.stretch(), plan.weld()[t.bone()]));
        }
        return out;
    }

    /** A body's full meshes with the coat's patches laid over the faces they lie on (patches on hidden faces left out). */
    static BakedMesh[] fullMeshes(List<List<Entry>> cubes, Plan plan, BodyGenome g, String skinMaterial, int[] dyes, Coat coat) {
        BakedMesh[] m = meshes(cubes, null, plan, g, skinMaterial, dyes);
        return overlay(cubes, plan.partOf(), m, coat, null);
    }

    /**
     * Meshes {@code m} (one per entry list, bone -> list by {@code partOf}) with the coat's patches laid over the faces
     * they lie on; patches on hidden faces, and on cubes {@code dropped[bone][cube]} (a carve opened them), left out.
     */
    static BakedMesh[] overlay(List<List<Entry>> cubes, int[] partOf, BakedMesh[] m, Coat coat, boolean[][] dropped) {
        if (coat.rects().isEmpty() && coat.decals().isEmpty()) return m;
        Map<Integer, Entry> byCube = new java.util.HashMap<>();
        for (List<Entry> es : cubes) for (Entry e : es) byCube.put(e.bone << 16 | e.index, e);
        java.util.Set<Integer> shown = new java.util.HashSet<>();
        for (BakedMesh x : m) for (int i = 0; i < x.quads; i++) shown.add(x.src[i]);
        BakedMesh.Builder[] add = new BakedMesh.Builder[m.length];
        double[][] cs = new double[4][3];
        double[] w = new double[3];
        float[] xyzuv = new float[20];
        List<Rect> all = coat.decals().isEmpty() ? coat.rects() : new ArrayList<>(coat.rects());
        if (!coat.decals().isEmpty()) all.addAll(coat.decals());
        int decalsFrom = coat.rects().size();
        for (int ri = 0; ri < all.size(); ri++) {
            Rect r = all.get(ri);
            boolean decal = ri >= decalsFrom;
            Entry e = byCube.get(r.bone() << 16 | r.cube());
            int src = r.bone() << 16 | r.cube() << 3 | r.face();
            if (e == null || r.face() < 0 || r.face() > 5 || !shown.contains(src)) continue;
            if (dropped != null && r.bone() < dropped.length && dropped[r.bone()] != null && r.cube() < dropped[r.bone()].length
                    && dropped[r.bone()][r.cube()]) continue;
            int part = partOf[r.bone()];
            if (part < 0 || part >= m.length) continue;
            corners(e.cube, r.face(), cs);
            double[] n = e.normal(r.face());
            // Corners TL, BL, BR, TR (s along top-left -> top-right, t along top-left -> bottom-left).
            double[][] st = {{r.s0(), r.t0()}, {r.s0(), r.t1()}, {r.s1(), r.t1()}, {r.s1(), r.t0()}};
            float[][] uv = {{r.u0(), r.v0()}, {r.u0(), r.v1()}, {r.u1(), r.v1()}, {r.u1(), r.v0()}};
            for (int k = 0; k < 4; k++) {
                double s = st[k][0], t = st[k][1];
                double x = cs[0][0] + s * (cs[1][0] - cs[0][0]) + t * (cs[3][0] - cs[0][0]);
                double y = cs[0][1] + s * (cs[1][1] - cs[0][1]) + t * (cs[3][1] - cs[0][1]);
                double z = cs[0][2] + s * (cs[1][2] - cs[0][2]) + t * (cs[3][2] - cs[0][2]);
                M.apply(e.m, x, y, z, w);
                for (int a = 0; a < 3; a++) xyzuv[k * 5 + a] = (float) (w[a] + n[a] * (decal ? DECAL_LIFT : MOULD_LIFT));
                xyzuv[k * 5 + 3] = uv[k][0];
                xyzuv[k * 5 + 4] = uv[k][1];
            }
            if (add[part] == null) add[part] = new BakedMesh.Builder();
            add[part].addRaw((float) n[0], (float) n[1], (float) n[2], xyzuv, 0xFFFFFF,
                    r.face() | BakedMesh.MOULD | (decal ? BakedMesh.DECAL : 0), src);
        }
        for (int p = 0; p < m.length; p++) {
            if (add[p] == null) continue;
            BakedMesh.Builder b = new BakedMesh.Builder();
            for (int i = 0; i < m[p].quads; i++) b.copy(m[p], i);
            BakedMesh over = add[p].build();
            for (int i = 0; i < over.quads; i++) b.copy(over, i);
            m[p] = b.build();
        }
        return m;
    }

    /**
     * Every part's frame at rest in body space (pixels, 3x4 each): base * R(rest + extra), down the parts.
     * {@code extra}: per part turns added (posture, the still stance), or null.
     */
    static float[] restFrames(Plan plan, float[] rest, float[] extra) {
        int n = plan.parts();
        float[] r = rest != null ? rest : plan.restRot();
        double[][] w = new double[n][];
        float[] out = new float[n * 12];
        for (int p = 0; p < n; p++) {
            double[] b = new double[12];
            for (int a = 0; a < 12; a++) b[a] = plan.base()[p * 12 + a];
            double x = r[p * 3], y = r[p * 3 + 1], z = r[p * 3 + 2];
            if (extra != null) {
                x += extra[p * 3];
                y += extra[p * 3 + 1];
                z += extra[p * 3 + 2];
            }
            double[] l = M.mul(b, M.rotation(x, y, z));
            w[p] = plan.parent()[p] < 0 ? l : M.mul(w[plan.parent()[p]], l);
            for (int a = 0; a < 12; a++) out[p * 12 + a] = (float) w[p][a];
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------------------- mid, far

    /** Far cells, pixels. */
    public static final int FAR_CELL = 4;
    /** Boxes a part keeps at most in the far mesh, and a whole body. */
    public static final int FAR_BOXES = 3, FAR_BODY_BOXES = 16;
    /**
     * The mid mesh's vertex cap per body, and the most of its full count it may be (perf ruling 2026-12-19, plain
     * bodies): a body whose mid can't come in under both has no mid of its own and draws its full mesh there.
     */
    public static final int MID_VERTS = 400;
    public static final double MID_SHARE = 0.7;
    /** The mould rects mid keeps: at least this many texels on each side. */
    public static final double MID_RECT_PX = 8;
    /** A growth keeps a cell of its own when it fills at least this share of one. */
    private static final double GROWTH_SHARE = 0.125;

    /**
     * The far meshes from the full body (see {@link BodyGrid}), per part: a 4 px grid of it, colours (mould included)
     * averaged from the full mesh's texels.
     */
    static BakedMesh[] far(BodyAssembly.Assembled body, Plan plan, List<List<Entry>> cubes, BakedMesh[] full, int fallback) {
        int parts = plan.parts();
        List<BodyAssembly.Placed> bones = body.bones();
        BodyGrid.Level[] far = new BodyGrid.Level[parts];
        int[] growthOfPart = new int[parts];
        int[] partColour = new int[parts];
        BodyGrid.Samples[] samples = new BodyGrid.Samples[parts];
        for (int p = 0; p < parts; p++) {
            List<Entry> es = cubes.get(p);
            int[] growthOf = new int[es.size()];
            Map<Integer, Integer> ids = new java.util.HashMap<>();
            for (int i = 0; i < es.size(); i++) {
                BodyAssembly.Placed b = bones.get(es.get(i).bone);
                boolean growth = b.kind() == BodyAssembly.Kind.GROWTH || b.role().equals("rooted");
                growthOf[i] = growth ? ids.computeIfAbsent(es.get(i).bone, k -> ids.size()) : -1;
            }
            BodyGrid.Samples s = BodyGrid.sample(es, growthOf, ids.size());
            samples[p] = s;
            if (s.empty()) continue;
            far[p] = BodyGrid.level(s, FAR_CELL, GROWTH_SHARE);
            BodyGrid.gather(new BodyGrid.Level[]{far[p]}, full[p]);
            partColour[p] = BodyGrid.partColour(far[p], fallback);
            int big = -1;
            for (int id = 0; id < s.growthCount.length; id++) if (big < 0 || s.growthCount[id] > s.growthCount[big]) big = id;
            growthOfPart[p] = big;
        }
        // Far: every part's largest box first, then the box carrying each part's largest growth, then the rest by
        // volume, at most FAR_BOXES a part and FAR_BODY_BOXES a body.
        List<List<BodyGrid.Box>> farAll = new ArrayList<>();
        List<List<BodyGrid.Box>> farKeep = new ArrayList<>();
        int kept = 0;
        for (int p = 0; p < parts; p++) {
            List<BodyGrid.Box> all = far[p] == null ? new ArrayList<>() : BodyGrid.largestBoxes(far[p]);
            farAll.add(all);
            List<BodyGrid.Box> keep = new ArrayList<>();
            if (!all.isEmpty()) {
                keep.add(all.get(0));
                kept++;
            }
            farKeep.add(keep);
        }
        for (int p = 0; p < parts && kept < FAR_BODY_BOXES; p++) {
            int cell = far[p] == null || growthOfPart[p] < 0 ? -1 : growthCell(far[p], samples[p], growthOfPart[p]);
            if (cell < 0) continue;
            int gx = cell % far[p].nx, gy = (cell / far[p].nx) % far[p].ny, gz = cell / (far[p].nx * far[p].ny);
            for (BodyGrid.Box b : farAll.get(p)) {
                if (!b.holds(gx, gy, gz)) continue;
                if (!farKeep.get(p).contains(b)) {
                    farKeep.get(p).add(b);
                    kept++;
                }
                break;
            }
        }
        while (kept < FAR_BODY_BOXES) {
            int bp = -1;
            BodyGrid.Box best = null;
            for (int p = 0; p < parts; p++) {
                if (farKeep.get(p).size() >= FAR_BOXES) continue;
                for (BodyGrid.Box b : farAll.get(p)) {
                    if (farKeep.get(p).contains(b)) continue;
                    if (best == null || b.volume() > best.volume()) {
                        best = b;
                        bp = p;
                    }
                    break;   // largest first: the first not kept is this part's best
                }
            }
            if (best == null) break;
            farKeep.get(bp).add(best);
            kept++;
        }
        BakedMesh[] farMeshes = new BakedMesh[parts];
        for (int p = 0; p < parts; p++)
            farMeshes[p] = far[p] == null ? BakedMesh.EMPTY : BodyGrid.mesh(far[p], farKeep.get(p), partColour[p]);
        return farMeshes;
    }

    /**
     * The mid meshes (perf ruling 2026-12-19, plain bodies): the full mesh's own body boxes, textured as full is, with
     * the largest of the coat's rects (at least {@link #MID_RECT_PX} texels a side, in the coat's order, largest first)
     * and no tufts, as many as fit under {@link #MID_VERTS} and {@link #MID_SHARE} of full. A body whose bare boxes
     * don't fit gets {@code full} itself (it draws its full mesh at mid).
     */
    static BakedMesh[] mid(BodyAssembly.Assembled body, Plan plan, BodyGenome g, String skinMaterial, int[] dyes, Coat coat,
                           BakedMesh[] full) {
        int fullVerts = 0;
        for (BakedMesh m : full) fullVerts += m.vertices();
        int cap = Math.min(MID_VERTS, (int) (fullVerts * MID_SHARE));
        List<List<Entry>> cubes = entries(body, plan);
        BakedMesh[] bare = meshes(cubes, null, plan, g, skinMaterial, dyes);
        if (vertices(bare) > cap) return full;
        List<Rect> big = new ArrayList<>();
        for (Rect r : coat.rects())
            if (Math.abs(r.u1() - r.u0()) * 512 >= MID_RECT_PX - 1e-6 && Math.abs(r.v1() - r.v0()) * 512 >= MID_RECT_PX - 1e-6) big.add(r);
        if (big.isEmpty()) return bare;
        // overlay writes into the array it is given: each try gets its own copy of bare.
        BakedMesh[] all = overlay(cubes, plan.partOf(), bare.clone(), new Coat(big, List.of()), null);
        if (vertices(all) <= cap) return all;
        // The longest prefix that fits (patches only add, so the count grows with the prefix).
        int lo = 0, hi = big.size();
        BakedMesh[] best = bare;
        while (hi - lo > 1) {
            int n = (lo + hi) / 2;
            BakedMesh[] m = overlay(cubes, plan.partOf(), bare.clone(), new Coat(big.subList(0, n), List.of()), null);
            if (vertices(m) <= cap) {
                lo = n;
                best = m;
            } else {
                hi = n;
            }
        }
        return best;
    }

    static int vertices(BakedMesh[] ms) {
        int v = 0;
        for (BakedMesh m : ms) v += m.vertices();
        return v;
    }

    /** The far cell holding most of growth {@code id}. */
    private static int growthCell(BodyGrid.Level l, BodyGrid.Samples s, int id) {
        int[] per = new int[l.cnt.length];
        for (int z = 0; z < s.sz; z++)
            for (int y = 0; y < s.sy; y++)
                for (int x = 0; x < s.sx; x++) {
                    if (s.growth[s.idx(x, y, z)] != id) continue;
                    per[l.cell(Math.floorDiv(x - l.offX, l.k), Math.floorDiv(y - l.offY, l.k), Math.floorDiv(z - l.offZ, l.k))]++;
                }
        int best = -1;
        for (int c = 0; c < per.length; c++) if (per[c] > 0 && (best < 0 || per[c] > per[best])) best = c;
        return best;
    }

    /**
     * The far mesh of a body posed standing (its posture and still stance), all parts in one mesh in body space,
     * blocks (feet at 0, front -Z), on the white texel with flat colours and no face shading: what a far crowd figure
     * draws for the seed (see {@link BakedBody#farBoxes}). No clips, no full mesh kept.
     */
    static BakedMesh farFigure(BodyAssembly.Assembled body, BodyGenome g, String skinMaterial) {
        Plan plan = plan(body);
        boolean bloomed = BloomBodies.bloomed(g);
        int[] dyes = bloomed ? BloomDress.of(g.seed()).dyes() : null;
        Coat coat = coat(body, g);
        List<List<Entry>> cubes = entries(body, plan, coat);
        BakedMesh[] full = fullMeshes(cubes, plan, g, skinMaterial, dyes, coat);
        BakedMesh[] far = far(body, plan, cubes, full, g.tint() & 0xFFFFFF);
        double[][] still = ClipLibrary.motion(body).base();
        float[] stance = new float[plan.parts() * 3];
        for (int p = 0; p < plan.parts(); p++) for (int a = 0; a < 3; a++) stance[p * 3 + a] = (float) still[plan.bone()[p]][a];
        float[] rest = posed(plan.restRot(), turns(plan.restRot(), stance, plan.role(), bloomed ? Posture.of(g.seed()) : null));
        float[] world = restFrames(plan, rest, stance);
        float s = (float) body.scale() / 16f;
        BakedMesh.Builder mb = new BakedMesh.Builder();
        float[] xyzuv = new float[20];
        for (int p = 0; p < plan.parts(); p++) {
            BakedMesh m = far[p];
            int o = p * 12;
            for (int i = 0; i < m.quads; i++) {
                int q = i * BakedMesh.STRIDE;
                for (int k = 0; k < 4; k++) {
                    int c = q + 3 + k * 5;
                    float x = m.q[c], y = m.q[c + 1], z = m.q[c + 2];
                    xyzuv[k * 5] = (world[o] * x + world[o + 1] * y + world[o + 2] * z + world[o + 3]) * s;
                    xyzuv[k * 5 + 1] = (world[o + 4] * x + world[o + 5] * y + world[o + 6] * z + world[o + 7]) * s;
                    xyzuv[k * 5 + 2] = (world[o + 8] * x + world[o + 9] * y + world[o + 10] * z + world[o + 11]) * s;
                    xyzuv[k * 5 + 3] = m.q[c + 3];
                    xyzuv[k * 5 + 4] = m.q[c + 4];
                }
                float nx = m.q[q], ny = m.q[q + 1], nz = m.q[q + 2];
                mb.addRaw(world[o] * nx + world[o + 1] * ny + world[o + 2] * nz, world[o + 4] * nx + world[o + 5] * ny + world[o + 6] * nz,
                        world[o + 8] * nx + world[o + 9] * ny + world[o + 10] * nz, xyzuv, m.rgb(i), m.flags[i], p << 16 | (m.src[i] & 0xFFFF));
            }
        }
        return mb.build();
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
        Coat coat = coat(body, g);
        int[] self = bonedTufts(body, per, coat);
        BakedMesh[] mesh = overlay(per, self, meshes(per, null, g.seed(), g.tint(), skinMaterial, dyes, BONED), coat, null);
        BakedMesh[] bare = meshes(per, null, g.seed(), g.tint(), skinMaterial, dyes, BARE);
        List<BakedBody.Fixture> fixtures = new ArrayList<>();
        List<BakedBody.Special> specials = new ArrayList<>();
        extras(per, fixtures, specials);
        return new BonedBody(body, g.seed(), g.tint() & 0xFFFFFF, skinMaterial, dyes, mesh, bare, fixtures, specials);
    }

    /** A boned body's coat tufts added to their bones' entry lists (index after the bone's own); returns bone -> list. */
    static int[] bonedTufts(BodyAssembly.Assembled body, List<List<Entry>> per, Coat coat) {
        int n = per.size();
        int[] self = new int[n];
        for (int i = 0; i < n; i++) self[i] = i;
        double[] id = M.identity();
        int[] next = new int[n];
        for (int i = 0; i < n; i++) next[i] = body.bones().get(i).cubes().size();
        for (Tuft t : coat.tufts()) {
            if (t.bone() < 0 || t.bone() >= n) continue;
            per.get(t.bone()).add(new Entry(t.bone(), next[t.bone()]++, t.cube(), body.bones().get(t.bone()).stretch(), id));
        }
        return self;
    }

    /** The coat of a boned body (its seed's Bloomed coat, NONE for anything else). */
    static Coat bonedCoat(BonedBody b) {
        BodyGenome g = BloomBodies.genome(b.seed);
        return BloomBodies.bloomed(g) ? coat(b.source, g) : Coat.NONE;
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
        // The coat stays on the cubes left whole (tufts too); a dropped cube loses its patches.
        Coat coat = bonedCoat(b);
        int own = es.size();
        int next = own;
        java.util.List<Tuft> tufts = new ArrayList<>();
        for (Tuft t : coat.tufts()) if (t.bone() == bone) {
            es.add(new Entry(bone, next++, t.cube(), p.stretch(), id));
            tufts.add(t);
        }
        if (es.size() > own) {
            boolean[] k2 = java.util.Arrays.copyOf(keep[0], es.size());
            for (int c = own; c < es.size(); c++) k2[c] = true;
            keep[0] = k2;
        }
        int[] partOf = new int[b.source.bones().size()];
        java.util.Arrays.fill(partOf, -1);
        partOf[bone] = 0;
        boolean[][] gone = new boolean[partOf.length][];
        gone[bone] = dropped;
        java.util.List<Rect> mine = new ArrayList<>();
        for (Rect r : coat.rects()) if (r.bone() == bone) mine.add(r);
        java.util.List<Rect> myDecals = new ArrayList<>();
        for (Rect r : coat.decals()) if (r.bone() == bone) myDecals.add(r);
        BakedMesh[] one = meshes(List.of(es), keep, b.seed, b.tint, b.skinMaterial, dyes, BONED);
        return overlay(List.of(es), partOf, one, new Coat(mine, tufts, myDecals), gone)[0];
    }

    /**
     * The coat quads (mould patches, the plain head's eyes and mouth) that lay on a bone's dropped cubes, in bone space,
     * flagged MOULD: a carve puts back those its surface still runs under ({@link CoatCover}).
     */
    static BakedMesh coatOnDropped(BonedBody b, int bone, boolean[] dropped, int[] dyes) {
        Coat coat = bonedCoat(b);
        java.util.List<Rect> mine = new ArrayList<>();
        for (Rect r : coat.rects())
            if (r.bone() == bone && dropped != null && r.cube() < dropped.length && dropped[r.cube()]) mine.add(r);
        java.util.List<Rect> myDecals = new ArrayList<>();
        for (Rect r : coat.decals())
            if (r.bone() == bone && dropped != null && r.cube() < dropped.length && dropped[r.cube()]) myDecals.add(r);
        if (mine.isEmpty() && myDecals.isEmpty()) return BakedMesh.EMPTY;
        BodyAssembly.Placed p = b.source.bones().get(bone);
        List<Entry> es = new ArrayList<>(p.cubes().size());
        double[] id = M.identity();
        for (int c = 0; c < p.cubes().size(); c++) es.add(new Entry(bone, c, p.cubes().get(c), p.stretch(), id));
        int[] partOf = new int[b.source.bones().size()];
        java.util.Arrays.fill(partOf, -1);
        partOf[bone] = 0;
        BakedMesh[] one = meshes(List.of(es), null, b.seed, b.tint, b.skinMaterial, dyes, BONED);
        BakedMesh whole = overlay(List.of(es), partOf, one, new Coat(mine, List.of(), myDecals), null)[0];
        BakedMesh.Builder out = new BakedMesh.Builder();
        for (int i = 0; i < whole.quads; i++) if ((whole.flags[i] & BakedMesh.MOULD) != 0) out.copy(whole, i);
        return out.build();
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

    /** The baked part role a bone plays (BakedBody.TORSO..LEG_LOWER_R, or OTHER). */
    public static byte roleOf(BodyAssembly.Assembled body, int i, BodyAssembly.Placed b) {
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

        /** Part space back to cube space. */
        double[] inverse() {
            prepare();
            return inv;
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

    /** Cube index in a quad's src of a quad made by the bake rather than a cube (a boned body's carved wound quads). */
    public static final int HULL = 0x1FFF;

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
        // Its posture too (not the arm swing: the stand-in's clips are shared), so the real bake doesn't change its stance.
        float[] turns = turns(plan.restRot(), clips.base, plan.role(), Posture.of(seed));
        return new BakedBody(seed, plan.parent(), plan.pivot(), posed(plan.restRot(), turns), carry(turns, plan.role()),
                plan.base(), plan.bone(), plan.partOf(), plan.role(),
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
