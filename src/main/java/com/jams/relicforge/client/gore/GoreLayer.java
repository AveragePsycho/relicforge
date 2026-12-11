package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundMarks;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.gore.Limbs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wounds and stumps on a vanilla humanoid (gore step 3): marks by family and stage on the face the blow came from
 * (core.gore.WoundMarks), drawn on the posed model part so they move with it; a gone arm or leg is the creature's own
 * limb shortened to a stub ({@link GoreBodies}) with a raw end and its bone showing, a gone head leaves a raw neck.
 * Wound marks within {@link #MARK_RANGE} blocks; stumps at any distance (they're how the fight reads).
 */
public class GoreLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    static final double MARK_RANGE = 40;
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    public GoreLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void add(LivingEntityRenderer r) {
        r.addLayer(new GoreLayer(r));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount,
                       float partial, float age, float netHeadYaw, float headPitch) {
        if (e instanceof Facsimile || e.isInvisible()) return;
        Limbs l = Limbs.get(e);
        if (l == null || l.plan() == null || (l.state() == 0 && !l.anyHits())) return;
        if (!GoreCarve.JOBS.isEmpty()) {
            // The carved parts (hidden from the model in GoreBodies): skin first on the creature's own texture, then the inside.
            int ov = LivingEntityRenderer.getOverlayCoords(e, 0);
            GoreCarve.draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))), getParentModel(), e, l, light, ov, false);
            GoreCarve.draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE)), getParentModel(), e, l, light, ov, true);
        }
        if (!(getParentModel() instanceof HumanoidModel<?> m) || !l.plan().id().startsWith("humanoid")) {
            anyModel(pose, buffers, light, e, l);
            return;
        }
        BodyPlan plan = l.plan();
        long state = l.state();
        boolean near = ClientGore.distance(e) <= MARK_RANGE;
        GoreFluid fluid = l.fluid();
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        List<WoundMarks.Mark> marks = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            int stage = LimbState.stage(state, i);
            if (stage == LimbState.WHOLE || (stage != LimbState.GONE && !near) || (l.cutAway & (1 << i)) != 0) continue;
            BodyPlan.Limb limb = plan.limb(i);
            ModelPart part = part(m, limb);
            double[][] box = bounds(part);
            if (part == null || box == null) continue;
            WoundFamily fam = LimbState.family(state, i);
            long seed = e.getId() * 341873128712L + i * 132897987541L;
            marks.clear();
            pose.pushPose();
            GoreBaby.apply(pose, getParentModel(), part);
            part.translateAndRotate(pose);
            boolean whole = false;
            if (stage == LimbState.GONE) {
                if (limb.role() == BodyPlan.Role.HEAD) {
                    // The head isn't drawn: a raw neck where it sat (the head's cube hangs up from its pivot).
                    WoundMarks.stump(box[0], box[1], 1, false, 1.5, fam, fluid, seed, marks);
                    whole = true;
                } else {
                    // The limb is drawn shortened (GoreBodies): undo that here and cap the stub's end.
                    float s = part.yScale == 0 ? 1 : part.yScale;
                    pose.scale(1, 1 / s, 1);
                    double[] a = box[0].clone(), b = box[1].clone();
                    a[1] *= s;
                    b[1] *= s;
                    WoundMarks.stump(a, b, 1, true, b[1] - a[1], fam, fluid, seed, marks);
                }
            } else {
                // (A limb carved blow by blow shows what's stuck in it from the blows: no second shaft from its stage.)
                if (l.hits[i] != null && !l.hits[i].isEmpty()) { pose.popPose(); continue; }
                WoundMarks.wound(box[0], box[1], face(LimbState.side(state, i)), stage, fam, limb.role() == BodyPlan.Role.TRUNK, seed, marks);
                marks.removeIf(mk -> !standsOut(mk));
            }
            for (WoundMarks.Mark mk : marks) GoreDraw.mark(pose, vc, mk, fluid, whole, light, overlay);
            pose.popPose();
        }
    }

    /** Wounds and stumps on any other model's parts (matched by GoreBodies.match), each posed down its part chain. */
    private void anyModel(PoseStack pose, MultiBufferSource buffers, int light, T e, Limbs l) {
        com.jams.relicforge.client.blight.ModelAnatomy ma = com.jams.relicforge.client.blight.ModelAnatomy.of(getParentModel());
        BodyPlan plan = l.plan();
        int[] match = GoreBodies.match(ma, plan);
        if (match == null) return;
        long state = l.state();
        boolean near = ClientGore.distance(e) <= MARK_RANGE;
        GoreFluid fluid = l.fluid();
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        List<WoundMarks.Mark> marks = new ArrayList<>();
        com.jams.relicforge.core.blight.Anatomy an = ma.anatomy;
        for (int i = 0; i < plan.size(); i++) {
            int stage = LimbState.stage(state, i), p = match[i];
            if (p < 0 || stage == LimbState.WHOLE || (stage != LimbState.GONE && !near) || (l.cutAway & (1 << i)) != 0) continue;
            double[] mb = an.mainBox(p);
            if (mb == null) continue;
            double[] lo = {mb[0], mb[1], mb[2]}, hi = {mb[3], mb[4], mb[5]};
            BodyPlan.Limb limb = plan.limb(i);
            WoundFamily fam = LimbState.family(state, i);
            long seed = e.getId() * 341873128712L + i * 132897987541L;
            marks.clear();
            pose.pushPose();
            // Down the chain of parts to this one, as the model posed them this frame.
            int[] chain = new int[64];
            int n = 0;
            for (int q = p; q >= 0 && n < chain.length; q = an.parts.get(q).parent()) chain[n++] = q;
            if (n > 0) GoreBaby.apply(pose, getParentModel(), ma.parts.get(chain[n - 1]));
            for (int k = n - 1; k >= 0; k--) ma.parts.get(chain[k]).translateAndRotate(pose);
            boolean whole = false;
            if (stage == LimbState.GONE) {
                int axis = GoreBodies.longAxis(mb);
                boolean atMin = Math.abs(lo[axis]) <= Math.abs(hi[axis]);
                if (limb.role() == BodyPlan.Role.HEAD) {
                    // The head isn't drawn: a raw stump at its joint end.
                    WoundMarks.stump(lo, hi, axis, atMin, 1.5, fam, fluid, seed, marks);
                    whole = true;
                } else {
                    ModelPart part = ma.parts.get(p);
                    float s = axis == 0 ? part.xScale : axis == 1 ? part.yScale : part.zScale;
                    if (s == 0) s = 1;
                    pose.scale(axis == 0 ? 1 / s : 1, axis == 1 ? 1 / s : 1, axis == 2 ? 1 / s : 1);
                    lo[axis] *= s;
                    hi[axis] *= s;
                    WoundMarks.stump(lo, hi, axis, atMin, hi[axis] - lo[axis], fam, fluid, seed, marks);
                }
            } else {
                // The face toward the blow, in this part's own turn at rest (the model's front is -Z, its right -X).
                int side = LimbState.side(state, i);
                double dx = side == LimbState.RIGHT ? -1 : side == LimbState.LEFT ? 1 : 0, dz = side == LimbState.BACK ? 1 : side == LimbState.FRONT ? -1 : 0;
                double[] r = an.frames[p].rotation();
                double[] local = {r[0] * dx + r[6] * dz, r[1] * dx + r[7] * dz, r[2] * dx + r[8] * dz};
                int axis = 0;
                for (int k = 1; k < 3; k++) if (Math.abs(local[k]) > Math.abs(local[axis])) axis = k;
                if (l.hits[i] != null && !l.hits[i].isEmpty()) { pose.popPose(); continue; }
                WoundMarks.wound(lo, hi, axis * 2 + (local[axis] > 0 ? 1 : 0), stage, fam, limb.role() == BodyPlan.Role.TRUNK, seed, marks);
                marks.removeIf(mk -> !standsOut(mk));
            }
            for (WoundMarks.Mark mk : marks) GoreDraw.mark(pose, vc, mk, fluid, whole, light, overlay);
            pose.popPose();
        }
    }

    /**
     * Whether a wound mark still draws over a carved part: only what stands out of it (an arrow's shaft, sprouts,
     * frost); the rest of the wound is cut into the part itself (GoreCarve).
     */
    static boolean standsOut(WoundMarks.Mark m) {
        return m.mat() == WoundMarks.Mat.SHAFT || m.mat() == WoundMarks.Mat.SPROUT || m.mat() == WoundMarks.Mat.ICE;
    }

    /** The model face a side's blow lands on: the front is -Z, the creature's right is the model's -X. */
    static int face(int side) {
        return switch (side) {
            case LimbState.BACK -> 5;
            case LimbState.RIGHT -> 0;
            case LimbState.LEFT -> 1;
            default -> 4;
        };
    }

    static ModelPart part(HumanoidModel<?> m, BodyPlan.Limb limb) {
        boolean right = limb.side() > 0;
        return switch (limb.role()) {
            case HEAD -> m.head;
            case TRUNK -> m.body;
            case ARM -> right ? m.rightArm : m.leftArm;
            case LEG -> right ? m.rightLeg : m.leftLeg;
            default -> null;
        };
    }

    private static final Map<ModelPart, double[][]> BOUNDS = new IdentityHashMap<>();
    private static Field cubesField;
    private static boolean looked;

    /** A part's own cubes' bounds, pixels in its space (found by type: the build carries no name mappings). */
    static double[][] bounds(ModelPart p) {
        if (p == null) return null;
        double[][] b = BOUNDS.get(p);
        if (b != null || BOUNDS.containsKey(p)) return b;
        try {
            if (!looked) {
                looked = true;
                for (Field f : ModelPart.class.getDeclaredFields()) {
                    if (List.class.isAssignableFrom(f.getType()) && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        cubesField = f;
                        break;
                    }
                }
            }
            if (cubesField != null) {
                double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                for (Object o : (List<?>) cubesField.get(p)) {
                    if (!(o instanceof ModelPart.Cube c)) continue;
                    lo[0] = Math.min(lo[0], c.minX);
                    lo[1] = Math.min(lo[1], c.minY);
                    lo[2] = Math.min(lo[2], c.minZ);
                    hi[0] = Math.max(hi[0], c.maxX);
                    hi[1] = Math.max(hi[1], c.maxY);
                    hi[2] = Math.max(hi[2], c.maxZ);
                }
                if (lo[0] <= hi[0]) b = new double[][]{lo, hi};
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // No marks on this part.
        }
        BOUNDS.put(p, b);
        return b;
    }
}
