package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.Carve;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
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
    record Job(ModelPart part, List<ModelPart> chain, int limb, Carve.Role role, int face, boolean skinOnly, double[] mainBox) {}

    /** Parts hidden and owed a carved draw, for the creature being drawn now. */
    static final List<Job> JOBS = new ArrayList<>();

    /** Whether limb {@code i} is drawn carved: wounded but on, near enough, gore not off. */
    static boolean wanted(LivingEntity e, Limbs l, int i) {
        int stage = LimbState.stage(l.state(), i);
        if (stage != LimbState.HURT && stage != LimbState.BROKEN) return false;
        if (!LimbState.family(l.state(), i).wounds() || e.isInvisible() || ClientGore.setting() == GoreSetting.OFF) return false;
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
        for (Job j : JOBS) {
            WoundFamily fam = LimbState.family(l.state(), j.limb);
            int stage = LimbState.stage(l.state(), j.limb);
            long seed = e.getId() * 341873128712L + j.limb * 132897987541L;
            pose.pushPose();
            if (!j.chain.isEmpty()) GoreBaby.apply(pose, model, j.chain.get(0));
            for (ModelPart p : j.chain) p.translateAndRotate(pose);
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            for (Object cube : cubes(j.part)) {
                CubeInfo ci = info(cube);
                if (ci == null) continue;
                boolean main = j.mainBox == null || ci.matches(j.mainBox);
                Built b = built(cube, ci, main ? stage : 0, fam, j.face, j.role, l.fluid(), seed, j.skinOnly);
                if (insidePass) b.inside(skin, m, n, light, overlay, l.fluid());
                else b.skin(skin, m, n, light, overlay);
            }
            pose.popPose();
        }
    }

    // --- the meshes --------------------------------------------------------------------------------------------

    private static final Map<Object, Map<Long, Built>> BUILT = new IdentityHashMap<>();
    private static int builtCount;
    static final int MAX_BUILT = 512;

    private static Built built(Object cube, CubeInfo ci, int stage, WoundFamily fam, int face, Carve.Role role, GoreFluid fluid, long seed, boolean skinOnly) {
        long key = stage == 0 ? 0 : ((seed * 31 + stage) * 31 + fam.ordinal()) * 31 + face * 2 + (skinOnly ? 1 : 0) + fluid.ordinal() * 977L;
        Map<Long, Built> per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        Built b = per.get(key);
        if (b != null) return b;
        if (builtCount > MAX_BUILT) {
            BUILT.clear();
            builtCount = 0;
            per = BUILT.computeIfAbsent(cube, k -> new LinkedHashMap<>());
        }
        List<Carve.Op> ops = stage == 0 ? List.of() : Carve.wound(ci.n, face, stage, fam, role, seed);
        b = new Built(ci, Carve.mesh(ci.min, ci.max, ci.n, ops, role, fam, fluid, skinOnly));
        per.put(key, b);
        builtCount++;
        return b;
    }

    /** A carved cube ready to draw: its quads with their texture coordinates. */
    static final class Built {
        final List<Carve.Quad> quads;
        final float[][] uv;

        Built(CubeInfo ci, List<Carve.Quad> quads) {
            this.quads = quads;
            uv = new float[quads.size()][];
            for (int i = 0; i < quads.size(); i++) {
                Carve.Quad q = quads.get(i);
                if (q.mat() == null) uv[i] = ci.uv(q.face(), q.pos());
            }
        }

        void skin(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay) {
            for (int i = 0; i < quads.size(); i++) {
                Carve.Quad q = quads.get(i);
                if (q.mat() != null || uv[i] == null) continue;
                quad(vc, m, n, q, 1, 1, 1, uv[i], light, overlay);
            }
        }

        void inside(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, int overlay, GoreFluid fluid) {
            for (Carve.Quad q : quads) {
                if (q.mat() == null) continue;
                int c = GoreDraw.rgb(q.mat(), fluid);
                float s = q.shade();
                quad(vc, m, n, q, ((c >> 16) & 255) / 255f * s, ((c >> 8) & 255) / 255f * s, (c & 255) / 255f * s, null, light, overlay);
            }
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
