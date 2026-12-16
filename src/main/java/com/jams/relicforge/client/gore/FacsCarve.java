package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.FaceUv;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.Carve;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundMarks;
import com.jams.relicforge.core.gore.WoundStyle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Facsimile's wounds carved into its body the way a vanilla mob's are (Jams 2026-12-16: a Bloomed's chunk gore was cut
 * box by box and clashed with every other mob's). Each blow that landed (Limbs.hits, with its weapon's style) is cut by
 * core.gore.Carve into the whole piece at once: the boxes of a limb, the trunk or the head that sit the same way round
 * at rest are laid on one voxel grid (Carve.meshPiece), so a wound is one chunk out of the body whatever boxes it
 * crosses. The quads go back onto the bone each belongs to (so an elbow still bends), the skin keeping the atlas spot its
 * box drew from, the inside in the body's own materials (a Bloomed's fungal pith and mould).
 *
 * <p>No game classes: offline previews (tools/bloom_preview) carve with it too. Only cubes on whole pixels are carved;
 * thin things laid over a body (rings, pads, block-textured fixtures) are drawn as they are.
 */
public final class FacsCarve {
    private FacsCarve() {}

    /** One blow on a piece: {@code face} and {@code fx..fz} as Limbs.Hit (the plan limb's box, body rest space). */
    public record Blow(int face, float fx, float fy, float fz, double share, WoundStyle style, WoundFamily family, WoundMarks.Mat elem,
                       boolean broken, int angle, boolean fresh, long seed) {}

    /**
     * A carved quad on one bone: {@code pos} its 4 corners in the bone's frame (pixels), {@code uv} theirs on the atlas,
     * {@code mat} the material it is drawn as (a skin face's own material, so a skin or dyed face is tinted as the cube's
     * was), {@code shade} for an inside wall, {@code face} its facing (Carve: axis * 2 + 1 if positive).
     */
    public record CQuad(float[] pos, float[] uv, String mat, float shade, int face) {}

    /** A bone's carving: which of its own cubes it no longer draws, and what it draws instead. */
    public record Carved(boolean[] replaced, List<CQuad> quads) {}

    /** Carve face to FacsimileModel's face order (north, south, west, east, up, down). */
    private static final int[] TO_MODEL_FACE = {2, 3, 5, 4, 0, 1};

    /**
     * Carves every piece that was struck.
     *
     * @param blows by limb slot (null or empty for none); a Hurt or Broken piece with none gets one blow on the side it
     *              was struck from (a body met already wounded)
     */
    public static Map<Integer, Carved> carve(List<BodyAssembly.Placed> bones, Mat4[] rest, int[] slots, BodyPlan plan, List<Blow>[] blows,
                                             long state, GoreFluid fluid, String bloom, String skinMaterial, long seed) {
        Map<Integer, Carved> out = new HashMap<>();
        if (plan == null) return out;
        for (int slot = 0; slot < Math.min(LimbState.MAX, plan.size()); slot++) {
            int stage = LimbState.stage(state, slot);
            if (stage == LimbState.GONE) continue;
            List<Blow> bs = blows != null && slot < blows.length && blows[slot] != null ? blows[slot] : List.of();
            if (bs.isEmpty()) {
                if (stage == LimbState.WHOLE) continue;
                bs = List.of(sideBlow(state, slot, stage, seed));
            }
            piece(bones, rest, slots, slot, plan.limb(slot), bs, stage, fluid, bloom, skinMaterial, seed, out);
        }
        return out;
    }

    /** The blow a wounded piece is shown with when its own blows weren't seen: the middle of the side it was struck on. */
    static Blow sideBlow(long state, int slot, int stage, long seed) {
        int side = LimbState.side(state, slot);
        int face = side == LimbState.RIGHT ? 1 : side == LimbState.LEFT ? 0 : side == LimbState.BACK ? 5 : 4;
        float[] f = {0.5f, 0.55f, 0.5f};
        f[face / 2] = (face & 1) == 1 ? 1 : 0;
        return new Blow(face, f[0], f[1], f[2], stage >= LimbState.BROKEN ? 0.35 : 0.15, WoundStyle.FAMILY,
                LimbState.family(state, slot), null, stage >= LimbState.BROKEN, 0, false, seed * 31 + slot);
    }

    private static void piece(List<BodyAssembly.Placed> bones, Mat4[] rest, int[] slots, int slot, BodyPlan.Limb limb, List<Blow> blows,
                              int stage, GoreFluid fluid, String bloom, String skinMaterial, long seed, Map<Integer, Carved> out) {
        // The piece's bones, grouped by how they sit at rest (each group is carved on its own grid).
        List<List<Integer>> groups = new ArrayList<>();
        for (int b = 0; b < bones.size(); b++) {
            BodyAssembly.Placed p = bones.get(b);
            if (slots[b] != slot || p.cubes().isEmpty() || p.role().equals("growth") || p.role().equals("sway")) continue;
            if (Math.abs(p.stretch() - 1) > 1e-3) continue;
            List<Integer> into = null;
            for (List<Integer> g : groups) if (sameTurn(rest[g.get(0)], rest[b])) { into = g; break; }
            if (into == null) groups.add(into = new ArrayList<>());
            into.add(b);
        }
        if (groups.isEmpty()) return;
        Carve.Role role = switch (bones.get(groups.get(0).get(0)).kind()) {
            case TORSO -> Carve.Role.TRUNK;
            case HEAD -> Carve.Role.HEAD;
            default -> Carve.Role.LIMB;
        };
        // Each group's boxes in its root bone's frame, and who owns each.
        List<List<float[]>> boxes = new ArrayList<>();
        List<List<int[]>> owners = new ArrayList<>();
        for (List<Integer> g : groups) {
            int root = g.get(0);
            List<float[]> bx = new ArrayList<>();
            List<int[]> ow = new ArrayList<>();
            for (int b : g) {
                List<BodyPart.Cube> cs = bones.get(b).cubes();
                for (int c = 0; c < cs.size(); c++) {
                    BodyPart.Cube cube = cs.get(c);
                    if (!whole(cube) || cube.textured() || FacsimileAtlas.special(cube.mat())) continue;
                    double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                    for (int k = 0; k < 8; k++) {
                        double[] w = rest[b].apply((k & 1) == 0 ? cube.from()[0] : cube.to()[0], (k & 2) == 0 ? cube.from()[1] : cube.to()[1],
                                (k & 4) == 0 ? cube.from()[2] : cube.to()[2]);
                        double[] l = local(rest[root], w);
                        for (int j = 0; j < 3; j++) { lo[j] = Math.min(lo[j], l[j]); hi[j] = Math.max(hi[j], l[j]); }
                    }
                    bx.add(new float[]{(float) lo[0], (float) lo[1], (float) lo[2], (float) hi[0], (float) hi[1], (float) hi[2]});
                    ow.add(new int[]{b, c});
                }
            }
            boxes.add(bx);
            owners.add(ow);
        }
        // Each blow on the group it landed nearest.
        List<List<Carve.Op>> ops = new ArrayList<>();
        WoundFamily[] main = new WoundFamily[groups.size()];
        for (int g = 0; g < groups.size(); g++) { ops.add(new ArrayList<>()); main[g] = WoundFamily.NONE; }
        for (Blow h : blows) {
            if (!h.family().wounds()) continue;
            double[] pb = {limb.min()[0] + h.fx() * (limb.max()[0] - limb.min()[0]), limb.min()[1] + h.fy() * (limb.max()[1] - limb.min()[1]),
                    limb.min()[2] + h.fz() * (limb.max()[2] - limb.min()[2])};
            double[] nb = new double[3];
            nb[h.face() / 2] = (h.face() & 1) == 1 ? 1 : -1;
            int best = -1;
            double bestD = Double.MAX_VALUE;
            double[] at = null;
            for (int g = 0; g < groups.size(); g++) {
                if (boxes.get(g).isEmpty()) continue;
                double[] l = local(rest[groups.get(g).get(0)], pb);
                double d = outside(boxes.get(g), l);
                if (d < bestD) { bestD = d; best = g; at = l; }
            }
            if (best < 0) continue;
            double[] nl = turn(rest[groups.get(best).get(0)], nb);
            int axis = 0;
            for (int k = 1; k < 3; k++) if (Math.abs(nl[k]) > Math.abs(nl[axis])) axis = k;
            int face = axis * 2 + (nl[axis] > 0 ? 1 : 0);
            Carve.hitPiece(boxes.get(best), at, face, Carve.scale(h.share()), h.style(), h.family(), h.elem(),
                    h.broken() || stage >= LimbState.BROKEN, h.angle(), h.fresh(), role, h.seed(), ops.get(best));
            main[best] = h.family();
        }
        for (int g = 0; g < groups.size(); g++) {
            if (ops.get(g).isEmpty()) continue;
            int root = groups.get(g).get(0);
            List<float[]> bx = boxes.get(g);
            List<int[]> ow = owners.get(g);
            for (int[] o : ow) {
                Carved c = out.computeIfAbsent(o[0], k -> new Carved(new boolean[bones.get(k).cubes().size()], new ArrayList<>()));
                c.replaced()[o[1]] = true;
            }
            for (Carve.PieceQuad pq : Carve.meshPiece(bx, ops.get(g), role, main[g], fluid)) {
                Carve.Quad q = pq.quad();
                float[] pos = q.pos();
                int bone;
                if (pq.box() >= 0) bone = ow.get(pq.box())[0];
                else bone = ow.get(nearest(bx, pos))[0];
                // Into the bone's own frame.
                float[] lp = new float[12];
                for (int k = 0; k < 4; k++) {
                    double[] w = rest[root].apply(pos[k * 3], pos[k * 3 + 1], pos[k * 3 + 2]);
                    double[] l = local(rest[bone], w);
                    lp[k * 3] = (float) l[0];
                    lp[k * 3 + 1] = (float) l[1];
                    lp[k * 3 + 2] = (float) l[2];
                }
                Carved c = out.computeIfAbsent(bone, k -> new Carved(new boolean[bones.get(k).cubes().size()], new ArrayList<>()));
                int mf = TO_MODEL_FACE[q.face()];
                if (pq.box() >= 0) {
                    int ci = ow.get(pq.box())[1];
                    BodyPart.Cube cube = bones.get(bone).cubes().get(ci);
                    String mat = cube.faces().getOrDefault(FaceUv.FACES[mf], cube.mat());
                    float[] sz = FaceUv.size(cube, mf, 1);
                    float[] rect = FaceUv.rect(FaceUv.region(skinMaterial, mat), mf, sz[0], sz[1], seed + bone * 977L + ci * 131L);
                    float[] uv = new float[8];
                    for (int k = 0; k < 4; k++) {
                        float[] t = FaceUv.at(cube, mf, rect, lp[k * 3], lp[k * 3 + 1], lp[k * 3 + 2]);
                        uv[k * 2] = t[0];
                        uv[k * 2 + 1] = t[1];
                    }
                    c.quads().add(new CQuad(lp, uv, mat, 1, q.face()));
                } else {
                    String mat = atlas(q.mat() == null ? WoundMarks.Mat.FLESH : q.mat(), bloom);
                    int a = q.face() / 2, ua = a == 0 ? 2 : 0, va = a == 1 ? 2 : 1;
                    float w = Math.abs(pos[3 + ua] - pos[ua]) + Math.abs(pos[6 + ua] - pos[3 + ua]);
                    float h = Math.abs(pos[3 + va] - pos[va]) + Math.abs(pos[6 + va] - pos[3 + va]);
                    float[] rect = FaceUv.rect(FaceUv.region(skinMaterial, mat), mf, Math.max(1, w), Math.max(1, h),
                            seed + bone * 53L + (long) (pos[0] * 7 + pos[1] * 13 + pos[2] * 17));
                    float[] uv = {rect[0], rect[1], rect[2], rect[1], rect[2], rect[3], rect[0], rect[3]};
                    c.quads().add(new CQuad(lp, uv, mat, q.shade(), q.face()));
                }
            }
        }
    }

    /** A wound's material on the atlas; on a Bloomed of the given city biome, fungal pith and mould where flesh would be. */
    public static String atlas(WoundMarks.Mat m, String bloom) {
        if (bloom != null) {
            switch (m) {
                case FLESH -> { return "inf_fibre2_" + bloom; }
                case DARK, ROT -> { return "inf_mould2_" + bloom; }
                case SPROUT -> { return "inf_spot_" + bloom; }
                case BONE -> { return "inf_fibre_" + bloom; }
                default -> { }
            }
        }
        return switch (m) {
            case SKIN -> "skin";
            case FLESH -> "muscle";
            case DARK -> "dark";
            case BONE -> "bone";
            case CHAR -> "skin_ashen";
            case ICE -> "skin_pallid";
            case ROT -> "skin_biomass";
            case SPROUT -> "membrane";
            case GLOW -> "glow";
            case SHAFT -> "cloth";
            case METAL -> "bone";
        };
    }

    private static boolean whole(BodyPart.Cube c) {
        for (int k = 0; k < 3; k++) {
            if (Math.abs(c.from()[k] - Math.round(c.from()[k])) > 1e-3 || Math.abs(c.to()[k] - Math.round(c.to()[k])) > 1e-3) return false;
            if (c.to()[k] - c.from()[k] < 0.999) return false;
        }
        return true;
    }

    private static boolean sameTurn(Mat4 a, Mat4 b) {
        double[] ra = a.rotation(), rb = b.rotation();
        for (int i = 0; i < 9; i++) if (Math.abs(ra[i] - rb[i]) > 1e-3) return false;
        return true;
    }

    /** A point (world rest frame) in frame {@code f}'s own axes. */
    private static double[] local(Mat4 f, double[] w) {
        double[] o = f.origin();
        return turn(f, new double[]{w[0] - o[0], w[1] - o[1], w[2] - o[2]});
    }

    /** A vector into frame {@code f}'s own axes (the transpose of its rotation). */
    private static double[] turn(Mat4 f, double[] v) {
        double[] r = f.rotation();
        return new double[]{r[0] * v[0] + r[3] * v[1] + r[6] * v[2], r[1] * v[0] + r[4] * v[1] + r[7] * v[2], r[2] * v[0] + r[5] * v[1] + r[8] * v[2]};
    }

    /** How far a point lies outside the nearest of the boxes (0 inside one). */
    private static double outside(List<float[]> boxes, double[] p) {
        double best = Double.MAX_VALUE;
        for (float[] b : boxes) {
            double d = 0;
            for (int k = 0; k < 3; k++) {
                double e = Math.max(Math.max(b[k] - p[k], p[k] - b[k + 3]), 0);
                d += e * e;
            }
            best = Math.min(best, d);
        }
        return best;
    }

    /** The box nearest a quad's middle. */
    private static int nearest(List<float[]> boxes, float[] pos) {
        double[] m = {(pos[0] + pos[3] + pos[6] + pos[9]) / 4, (pos[1] + pos[4] + pos[7] + pos[10]) / 4, (pos[2] + pos[5] + pos[8] + pos[11]) / 4};
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < boxes.size(); i++) {
            float[] b = boxes.get(i);
            double d = 0;
            for (int k = 0; k < 3; k++) {
                double e = Math.max(Math.max(b[k] - m[k], m[k] - b[k + 3]), 0);
                d += e * e;
            }
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }
}
