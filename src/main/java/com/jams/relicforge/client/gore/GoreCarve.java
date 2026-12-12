package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.Carve;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundMarks;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.gore.Limbs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws wounded parts carved (core.gore.Carve; Jams playtest 2026-12-10: the painted marks sat on the skin, never a
 * missing chunk). A part that's wounded, near enough and drawn at all is hidden from the model (its own cubes) in
 * GoreBodies' Pre, and drawn here in GoreLayer instead, cube by cube: the creature's own skin where the cube is left
 * (texture coordinates taken from the cube itself, so any model's skin lands right), the inside where it's cut. The
 * carved mesh is built once per cube and wound and kept (a few hundred at most).
 */
final class GoreCarve {
    private GoreCarve() {}

    /** One part to draw carved this frame. */
    record Job(ModelPart part, List<ModelPart> chain, int limb, Carve.Role role, int face, boolean skinOnly, double[] mainBox, double[] rot) {
        Job(ModelPart part, List<ModelPart> chain, int limb, Carve.Role role, int face, boolean skinOnly, double[] mainBox) {
            this(part, chain, limb, role, face, skinOnly, mainBox, null);
        }
    }

    /** How long a beam's bored walls glow (impact pass section 8). */
    static final int GLOW_TICKS = 200;

    /** Parts hidden and owed a carved draw, for the creature being drawn now. */
    static final List<Job> JOBS = new ArrayList<>();

    /** Whether limb {@code i} is drawn carved: wounded but on, near enough, gore not off. */
    static boolean wanted(LivingEntity e, Limbs l, int i) {
        int stage = LimbState.stage(l.state(), i);
        if (stage == LimbState.GONE) return false;
        boolean hits = l.hits[i] != null && !l.hits[i].isEmpty();
        // A limb the body was cut in two through is drawn cut, wounded or not.
        boolean cutThrough = l.cut != null && l.plan() != null && i < l.plan().size()
                && com.jams.relicforge.core.gore.Bisect.straddles(l.plan().limb(i), l.cut);
        // Every blow shows (impact pass V1): a limb still whole carves its blows too.
        if (!hits && !cutThrough && (stage == LimbState.WHOLE || !LimbState.family(l.state(), i).wounds())) return false;
        if (e.isInvisible() || ClientGore.setting() == GoreSetting.OFF) return false;
        return ClientGore.distance(e) <= GoreLayer.MARK_RANGE;
    }

    static Carve.Role role(BodyPlan.Role r) {
        return switch (r) {
            case HEAD -> Carve.Role.HEAD;
            case TRUNK -> Carve.Role.TRUNK;
            case ARM, LEG, TAIL, WING -> Carve.Role.LIMB;
            default -> Carve.Role.OTHER;
        };
    }

    // --- drawing -----------------------------------------------------------------------------------------------

    /** Draws every job: the skin pass on the creature's texture, then the inside on white. */
    static void draw(PoseStack pose, VertexConsumer skin, net.minecraft.client.model.EntityModel<?> model, LivingEntity e, Limbs l, int light, int overlay, boolean insidePass) {
        draw(JOBS, pose, skin, model, e, l, light, overlay, insidePass, 1, 1, 1);
    }

    /**
     * Jobs drawn on a layer's own copy of the body (horse armour, a sheep's wool, a saddle: Jams playtest 2026-12-12,
     * armour z-fought over a carved horse): the copy takes the same holes, in its own texture and tint.
     */
    static void drawCover(List<Job> jobs, PoseStack pose, VertexConsumer vc, net.minecraft.client.model.EntityModel<?> model, LivingEntity e, Limbs l,
                          int light, int overlay, float r, float g, float b) {
        draw(jobs, pose, vc, model, e, l, light, overlay, false, r, g, b);
    }

    private static void draw(List<Job> jobs, PoseStack pose, VertexConsumer skin, net.minecraft.client.model.EntityModel<?> model, LivingEntity e, Limbs l,
                             int light, int overlay, boolean insidePass, float tr, float tg, float tb) {
        for (Job j : jobs) {
            WoundFamily fam = LimbState.family(l.state(), j.limb);
            int stage = LimbState.stage(l.state(), j.limb);
            long seed = e.getId() * 341873128712L + j.limb * 132897987541L;
            pose.pushPose();
            if (!j.chain.isEmpty()) GoreBaby.apply(pose, model, j.chain.get(0));
            for (ModelPart p : j.chain) p.translateAndRotate(pose);
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            List<Limbs.Hit> hits = l.hits[j.limb];
            boolean anyHits = hits != null && !hits.isEmpty();
            long now = e.level().getGameTime();
            int glowing = 0;
            // The hottest bore: its element's colour, cooling to the element's own surface.
            int hot = GoreDraw.rgb(WoundMarks.Mat.GLOW, l.fluid()), cool = GoreDraw.rgb(WoundMarks.Mat.CHAR, l.fluid());
            float heat = 0;
            if (anyHits) for (Limbs.Hit h : hits) {
                if (h.style() != WoundStyle.BORE.ordinal() || now - h.tick() >= GLOW_TICKS) continue;
                glowing++;
                float k = 1 - (now - h.tick()) / (float) GLOW_TICKS;
                if (k <= heat) continue;
                heat = k;
                if (h.element() > 0 && h.element() < ElementStyle.INDEXED.size()) {
                    hot = ElementStyle.ofIndex(h.element()).color() & 0xFFFFFF;
                    WoundMarks.Mat em = WoundStyle.elementMat(ElementStyle.INDEXED.get(h.element()));
                    cool = GoreDraw.rgb(em != null ? em : WoundMarks.Mat.CHAR, l.fluid());
                }
            }
            boolean cutThrough = l.cut != null && l.plan() != null && j.limb < l.plan().size()
                    && com.jams.relicforge.core.gore.Bisect.straddles(l.plan().limb(j.limb), l.cut);
            for (Object cube : cubes(j.part)) {
                CubeInfo ci = info(cube);
                if (ci == null) continue;
                boolean main = j.mainBox == null || ci.matches(j.mainBox);
                // Cut in two: this cube keeps only its half.
                List<Carve.Op> extra = cutThrough ? cutOps(ci, j.rot, l.plan().limb(j.limb), l.cut, true, e.getId() * 7919L + j.limb) : List.of();
                long ek = cutThrough ? cutKey(l.cut, true) : 0;
                Built b;
                if (main && anyHits) {
                    long key = ((((seed * 31 + l.hitsVersion[j.limb]) * 31 + glowing) * 31 + (j.skinOnly ? 1 : 0)) * 31 + l.fluid().ordinal()) * 31 + stage + 0x5EEDL + ek;
                    b = builtHits(cube, ci, key, hits, j, stage, l.fluid(), now, extra);
                } else {
                    b = built(cube, ci, main ? stage : 0, fam, j.face, j.role, l.fluid(), seed, j.skinOnly, extra, ek);
                }
                if (insidePass) b.inside(skin, m, n, light, overlay, l.fluid(), hot, cool, heat);
                else b.skin(skin, m, n, light, overlay, tr, tg, tb);
            }
            pose.popPose();
        }
    }

    // --- the meshes --------------------------------------------------------------------------------------------

    private static final Map<Object, Map<Long, Built>> BUILT = new IdentityHashMap<>();
    private static int builtCount;
    static final int MAX_BUILT = 512;

    private static Built built(Object cube, CubeInfo ci, int stage, WoundFamily fam, int face, Carve.Role role, GoreFluid fluid, long seed, boolean skinOnly,
                               List<Carve.Op> extra, long extraKey) {
        long key = (stage == 0 ? 0 : ((seed * 31 + stage) * 31 + fam.ordinal()) * 31 + face * 2 + (skinOnly ? 1 : 0) + fluid.ordinal() * 977L)
                + (extra.isEmpty() ? 0 : extraKey * 1000003L + (skinOnly ? 7 : 0) + fluid.ordinal() * 131L);
        Map<Long, Built> per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        Built b = per.get(key);
        if (b != null) return b;
        if (builtCount > MAX_BUILT) {
            BUILT.clear();
            builtCount = 0;
            per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        }
        List<Carve.Op> ops = new ArrayList<>(stage == 0 ? List.of() : Carve.wound(ci.n, face, stage, fam, role, seed));
        ops.addAll(extra);
        b = new Built(ci, Carve.mesh(ci.min, ci.max, ci.n, ops, role, extra.isEmpty() ? fam : WoundFamily.CUT, fluid, skinOnly));
        per.put(key, b);
        builtCount++;
        return b;
    }

    /** A cube carved by each blow that landed on it (impact pass step 2), with what's lodged in it. */
    private static Built builtHits(Object cube, CubeInfo ci, long key, List<Limbs.Hit> hits, Job j, int stage, GoreFluid fluid, long now,
                                   List<Carve.Op> extra) {
        Map<Long, Built> per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        Built b = per.get(key);
        if (b != null) return b;
        if (builtCount > MAX_BUILT) {
            BUILT.clear();
            builtCount = 0;
            per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        }
        List<Carve.Op> ops = new ArrayList<>();
        List<float[][]> lodged = new ArrayList<>();
        List<Integer> lodgedRgb = new ArrayList<>();
        WoundFamily main = WoundFamily.NONE;
        for (Limbs.Hit h : hits) {
            WoundFamily fam = WoundFamily.of(h.family());
            if (!fam.wounds()) continue;
            main = fam;
            double[] at = local(h, j.rot);
            int face = (int) at[3];
            int a = face / 2, ua = a == 0 ? 2 : 0, va = a == 1 ? 2 : 1;
            WoundStyle style = WoundStyle.of(h.style());
            String el = h.element() > 0 && h.element() < ElementStyle.INDEXED.size() ? ElementStyle.INDEXED.get(h.element()) : "";
            WoundMarks.Mat elem = WoundStyle.elementMat(el);
            Carve.hit(ci.n, face, at[ua], at[va], Carve.scale(h.share()), style, fam, elem, h.broken() || stage >= LimbState.BROKEN,
                    h.angle(), now - h.tick() < GLOW_TICKS, j.role, h.seed(), ops);
            if (!j.skinOnly) {
                float[][] box = Carve.lodged(ci.min, ci.max, ci.n, face, at[ua], at[va], style);
                if (box != null) {
                    lodged.add(box);
                    lodgedRgb.add(style == WoundStyle.RIVET ? GoreDraw.rgb(WoundMarks.Mat.METAL, fluid)
                            : style == WoundStyle.LODGED ? ElementStyle.ofIndex(h.element()).color() & 0xFFFFFF : GoreDraw.rgb(WoundMarks.Mat.SHAFT, fluid));
                }
            }
        }
        ops.addAll(extra);
        b = new Built(ci, Carve.mesh(ci.min, ci.max, ci.n, ops, j.role, main, fluid, j.skinOnly), lodged, lodgedRgb);
        per.put(key, b);
        builtCount++;
        return b;
    }

    /**
     * Where a blow landed, on this cube: its point as fractions of the cube's own grid (x, y, z) and the face it struck
     * ([3]). The blow is in body space (Y up, the creature's right +X); the model is Y down with its right at -X, and a
     * part turned at rest ({@code rot}, row-major, model space) turns the blow with it.
     */
    static double[] local(Limbs.Hit h, double[] rot) {
        int bf = h.face();
        double[] nb = new double[3];
        nb[bf / 2] = (bf & 1) == 1 ? 1 : -1;
        double[] nm = {-nb[0], -nb[1], nb[2]};
        double[] pm = {-(h.fx() * 2 - 1), -(h.fy() * 2 - 1), h.fz() * 2 - 1};
        double[] nl = turn(rot, nm), pl = turn(rot, pm);
        int axis = 0;
        for (int k = 1; k < 3; k++) if (Math.abs(nl[k]) > Math.abs(nl[axis])) axis = k;
        double[] out = new double[4];
        for (int k = 0; k < 3; k++) out[k] = Math.max(0, Math.min(0.999, (pl[k] + 1) / 2));
        out[3] = axis * 2 + (nl[axis] > 0 ? 1 : 0);
        return out;
    }

    /**
     * The carving that leaves one half of a cube the body was cut through (core.gore.Bisect): {@code keep} the half
     * that stays on the body, else the half that came away. The cut is across a body axis; the cube may be turned.
     */
    static List<Carve.Op> cutOps(CubeInfo ci, double[] rot, BodyPlan.Limb limb, com.jams.relicforge.core.gore.Bisect.Cut cut, boolean keep, long seed) {
        double[] nb = new double[3];
        nb[cut.axis()] = 1;
        double[] nl = turn(rot, new double[]{-nb[0], -nb[1], nb[2]});
        int la = 0;
        for (int k = 1; k < 3; k++) if (Math.abs(nl[k]) > Math.abs(nl[la])) la = k;
        boolean along = nl[la] > 0;
        double f = com.jams.relicforge.core.gore.Bisect.fraction(limb, cut);
        boolean keepHigh = along == cut.keepPositive();
        if (!keep) keepHigh = !keepHigh;
        return com.jams.relicforge.core.gore.Bisect.ops(ci.n, la, along ? f : 1 - f, keepHigh, seed);
    }

    static long cutKey(com.jams.relicforge.core.gore.Bisect.Cut cut, boolean keep) {
        return ((cut.axis() * 31L + Math.round(cut.at() * 64)) * 31 + (cut.keepPositive() ? 1 : 0)) * 2 + (keep ? 1 : 0) + 0xC07L;
    }

    /**
     * Draws a part's own cubes (the pose already at the part) as the half of it that came away with a cut-off half,
     * the skin on {@code skin} and the inside on {@code raw}. For the flying half (GoreGibs.half).
     */
    static void drawHalf(PoseStack pose, VertexConsumer skin, VertexConsumer raw, ModelPart part, double[] rot, BodyPlan.Limb limb,
                         com.jams.relicforge.core.gore.Bisect.Cut cut, Carve.Role role, GoreFluid fluid, boolean skinOnly, long seed, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        long ek = cutKey(cut, false);
        for (Object cube : cubes(part)) {
            CubeInfo ci = info(cube);
            if (ci == null) continue;
            List<Carve.Op> ops = cutOps(ci, rot, limb, cut, false, seed);
            Built b = built(cube, ci, 0, WoundFamily.CUT, 0, role, fluid, seed, skinOnly, ops, ek + seed * 17);
            if (skin != null) b.skin(skin, m, n, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 1, 1, 1);
            if (raw != null) b.inside(raw, m, n, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, fluid);
        }
    }

    /** A model-space vector into a part's own turn at rest (the transpose of its rotation). */
    private static double[] turn(double[] r, double[] v) {
        if (r == null) return v;
        return new double[]{r[0] * v[0] + r[3] * v[1] + r[6] * v[2], r[1] * v[0] + r[4] * v[1] + r[7] * v[2], r[2] * v[0] + r[5] * v[1] + r[8] * v[2]};
    }

    /** A carved cube ready to draw: its quads with their texture coordinates. */
    static final class Built {
        final List<Carve.Quad> quads;
        final float[][] uv;

        /** Things sticking out (shafts, rivets, conjured blades): their quads and colours. */
        final List<Carve.Quad> stuck = new ArrayList<>();
        final List<Integer> stuckRgb = new ArrayList<>();

        Built(CubeInfo ci, List<Carve.Quad> quads) {
            this(ci, quads, List.of(), List.of());
        }

        Built(CubeInfo ci, List<Carve.Quad> quads, List<float[][]> lodged, List<Integer> lodgedRgb) {
            this.quads = quads;
            uv = new float[quads.size()][];
            for (int i = 0; i < quads.size(); i++) {
                Carve.Quad q = quads.get(i);
                if (q.mat() == null) uv[i] = ci.uv(q.face(), q.pos());
                    // cut_and_paste: a patch of this face wears the skin of the face opposite.
                else if (q.mat() == WoundMarks.Mat.SKIN) uv[i] = ci.uv(q.face() ^ 1, q.pos());
            }
            for (int i = 0; i < lodged.size(); i++) {
                float[][] b = lodged.get(i);
                for (int f = 0; f < 6; f++) {
                    stuck.add(boxFace(b[0], b[1], f));
                    stuckRgb.add(lodgedRgb.get(i));
                }
            }
        }

        private static Carve.Quad boxFace(float[] lo, float[] hi, int face) {
            int a = face / 2, ua = a == 0 ? 2 : 0, va = a == 1 ? 2 : 1;
            float plane = (face & 1) == 1 ? hi[a] : lo[a];
            float[][] corners = {{lo[ua], lo[va]}, {hi[ua], lo[va]}, {hi[ua], hi[va]}, {lo[ua], hi[va]}};
            float[] pos = new float[12];
            for (int q = 0; q < 4; q++) {
                pos[q * 3 + a] = plane;
                pos[q * 3 + ua] = corners[q][0];
                pos[q * 3 + va] = corners[q][1];
            }
            return new Carve.Quad(face, pos, WoundMarks.Mat.SHAFT, a == 1 ? 1f : a == 0 ? 0.8f : 0.9f);
        }

        void skin(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay, float r, float g, float b) {
            for (int i = 0; i < quads.size(); i++) {
                Carve.Quad q = quads.get(i);
                if ((q.mat() != null && q.mat() != WoundMarks.Mat.SKIN) || uv[i] == null) continue;
                quad(vc, m, n, q, r, g, b, uv[i], light, overlay);
            }
        }

        void inside(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay, GoreFluid fluid) {
            inside(vc, m, n, light, overlay, fluid, GoreDraw.rgb(WoundMarks.Mat.GLOW, fluid), GoreDraw.rgb(WoundMarks.Mat.CHAR, fluid), 1);
        }

        /**
         * As above, a bored wall glowing in its element's own colour ({@code hot}), cooling toward {@code cool} as
         * {@code heat} falls from 1 to 0 (Jams playtest 2026-12-11: every element's bore glowed white).
         */
        void inside(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay, GoreFluid fluid, int hot, int cool, float heat) {
            for (int i = 0; i < quads.size(); i++) {
                Carve.Quad q = quads.get(i);
                if (q.mat() == null || (q.mat() == WoundMarks.Mat.SKIN && uv[i] != null)) continue;
                boolean glow = q.mat() == WoundMarks.Mat.GLOW;
                int c = glow ? mix(cool, hot, (float) Math.sqrt(Math.max(0, Math.min(1, heat)))) : GoreDraw.rgb(q.mat(), fluid);
                float s = glow ? 1 : q.shade();
                // A glowing wall stays bright in the dark while it's hot.
                int lt = glow && heat > 0.15f ? 0xF000F0 : light;
                quad(vc, m, n, q, ((c >> 16) & 255) / 255f * s, ((c >> 8) & 255) / 255f * s, (c & 255) / 255f * s, null, lt, overlay);
            }
            for (int i = 0; i < stuck.size(); i++) {
                Carve.Quad q = stuck.get(i);
                int c = stuckRgb.get(i);
                float s = q.shade();
                quad(vc, m, n, q, ((c >> 16) & 255) / 255f * s, ((c >> 8) & 255) / 255f * s, (c & 255) / 255f * s, null, light, overlay);
            }
        }

        private static int mix(int a, int b, float k) {
            int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
            int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
            int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
            return (r << 16) | (g << 8) | bl;
        }

        private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, Carve.Quad q, float r, float g, float b, float[] uv, int light, int overlay) {
            int a = q.face() / 2;
            float sign = (q.face() & 1) == 1 ? 1 : -1;
            float nx = a == 0 ? sign : 0, ny = a == 1 ? sign : 0, nz = a == 2 ? sign : 0;
            float[] p = q.pos();
            for (int c = 0; c < 4; c++) {
                vc.vertex(m, p[c * 3] / 16f, p[c * 3 + 1] / 16f, p[c * 3 + 2] / 16f).color(r, g, b, 1f)
                        .uv(uv == null ? 0.5f : uv[c * 2], uv == null ? 0.5f : uv[c * 2 + 1]).overlayCoords(overlay).uv2(light)
                        .normal(n, nx, ny, nz).endVertex();
            }
        }
    }

    // --- reading a cube (its fields are private, its polygon classes package-private: reflection, found by type) --

    /** A cube's drawn bounds (inflation included), voxels across (its texture's pixels) and each face's corners and UVs. */
    static final class CubeInfo {
        final float[] min = new float[3], max = new float[3];
        final float[] bare = new float[6];
        final int[] n = new int[3];
        /** Per face: 4 corner positions (12) and 4 UVs (8), or null. */
        final float[][] facePos = new float[6][], faceUv = new float[6][];

        boolean matches(double[] box) {
            for (int k = 0; k < 6; k++) if (Math.abs(bare[k] - box[k]) > 1e-3) return false;
            return true;
        }

        /** Texture coordinates of a quad's corners on face {@code face}, from the cube's own face (affine over it). */
        float[] uv(int face, float[] pos) {
            float[] fp = facePos[face], fu = faceUv[face];
            if (fp == null) return null;
            float[] e1 = {fp[3] - fp[0], fp[4] - fp[1], fp[5] - fp[2]}, e3 = {fp[9] - fp[0], fp[10] - fp[1], fp[11] - fp[2]};
            float l1 = e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2], l3 = e3[0] * e3[0] + e3[1] * e3[1] + e3[2] * e3[2];
            if (l1 < 1e-8 || l3 < 1e-8) return null;
            float[] out = new float[8];
            for (int c = 0; c < 4; c++) {
                float dx = pos[c * 3] - fp[0], dy = pos[c * 3 + 1] - fp[1], dz = pos[c * 3 + 2] - fp[2];
                float s = (dx * e1[0] + dy * e1[1] + dz * e1[2]) / l1, t = (dx * e3[0] + dy * e3[1] + dz * e3[2]) / l3;
                out[c * 2] = fu[0] + s * (fu[2] - fu[0]) + t * (fu[6] - fu[0]);
                out[c * 2 + 1] = fu[1] + s * (fu[3] - fu[1]) + t * (fu[7] - fu[1]);
            }
            return out;
        }
    }

    private static final Map<Object, CubeInfo> INFO = new IdentityHashMap<>();
    private static Field cubesField, polygonsField, verticesField, posField, uField, vField;
    private static boolean failed;

    static List<?> cubes(ModelPart p) {
        try {
            if (cubesField == null) {
                for (Field f : ModelPart.class.getDeclaredFields()) {
                    if (List.class.isAssignableFrom(f.getType()) && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        cubesField = f;
                        break;
                    }
                }
            }
            return cubesField == null ? List.of() : (List<?>) cubesField.get(p);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return List.of();
        }
    }

    static CubeInfo info(Object cube) {
        if (failed) return null;
        CubeInfo ci = INFO.get(cube);
        if (ci != null || INFO.containsKey(cube)) return ci;
        try {
            ci = read((ModelPart.Cube) cube);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            ci = null;
        }
        INFO.put(cube, ci);
        return ci;
    }

    private static CubeInfo read(ModelPart.Cube cube) throws ReflectiveOperationException {
        if (polygonsField == null) {
            for (Field f : ModelPart.Cube.class.getDeclaredFields()) {
                if (f.getType().isArray() && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    polygonsField = f;
                }
            }
            if (polygonsField == null) {
                failed = true;
                return null;
            }
        }
        Object[] polys = (Object[]) polygonsField.get(cube);
        CubeInfo ci = new CubeInfo();
        ci.bare[0] = cube.minX;
        ci.bare[1] = cube.minY;
        ci.bare[2] = cube.minZ;
        ci.bare[3] = cube.maxX;
        ci.bare[4] = cube.maxY;
        ci.bare[5] = cube.maxZ;
        for (int k = 0; k < 3; k++) {
            ci.n[k] = Carve.voxels(ci.bare[k + 3] - ci.bare[k]);
            ci.min[k] = Float.MAX_VALUE;
            ci.max[k] = -Float.MAX_VALUE;
        }
        List<float[][]> faces = new ArrayList<>();
        for (Object poly : polys) {
            if (poly == null) continue;
            if (verticesField == null) {
                for (Field f : poly.getClass().getDeclaredFields()) {
                    if (f.getType().isArray() && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        verticesField = f;
                    }
                }
            }
            Object[] verts = (Object[]) verticesField.get(poly);
            if (verts == null || verts.length != 4) continue;
            if (posField == null) {
                for (Field f : verts[0].getClass().getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    if (f.getType() == Vector3f.class) posField = f;
                    else if (f.getType() == float.class) {
                        // u is declared before v.
                        if (uField == null) uField = f;
                        else if (vField == null) vField = f;
                    }
                }
                if (posField == null || uField == null || vField == null) {
                    failed = true;
                    return null;
                }
            }
            float[] pos = new float[12], uv = new float[8];
            for (int c = 0; c < 4; c++) {
                Vector3f p = (Vector3f) posField.get(verts[c]);
                pos[c * 3] = p.x();
                pos[c * 3 + 1] = p.y();
                pos[c * 3 + 2] = p.z();
                uv[c * 2] = uField.getFloat(verts[c]);
                uv[c * 2 + 1] = vField.getFloat(verts[c]);
                for (int k = 0; k < 3; k++) {
                    ci.min[k] = Math.min(ci.min[k], pos[c * 3 + k]);
                    ci.max[k] = Math.max(ci.max[k], pos[c * 3 + k]);
                }
            }
            faces.add(new float[][]{pos, uv});
        }
        // Which face each polygon is: the axis its corners share, at the cube's min or max.
        for (float[][] f : faces) {
            float[] pos = f[0];
            for (int a = 0; a < 3; a++) {
                if (Math.abs(pos[a] - pos[3 + a]) > 1e-4 || Math.abs(pos[a] - pos[6 + a]) > 1e-4 || Math.abs(pos[a] - pos[9 + a]) > 1e-4) continue;
                boolean positive = Math.abs(pos[a] - ci.max[a]) < Math.abs(pos[a] - ci.min[a]);
                int face = a * 2 + (positive ? 1 : 0);
                if (ci.facePos[face] == null) {
                    ci.facePos[face] = pos;
                    ci.faceUv[face] = f[1];
                }
                break;
            }
        }
        if (faces.isEmpty()) return null;
        return ci;
    }
}
