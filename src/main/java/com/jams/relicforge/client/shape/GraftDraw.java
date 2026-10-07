package com.jams.relicforge.client.shape;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.facsimile.FacsimileModel;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.shape.Graft;
import com.jams.relicforge.core.shape.GraftPlace;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a player's grafts (rf122): Facsimile parts laid out on their own ({@link Graft}) and hung on the player's
 * model parts where {@link GraftPlace} puts them, in the biomass skin tinted by the relic's element. Grafted arms hang
 * from the shoulders in place of the vanilla arms (and follow every swing, as they ride the arm parts); a musclemass
 * swells them; a bone shield rides the off forearm; growths sprout from the head, back, chest and shoulders and writhe
 * a little. Everything knits out of its mount bone by bone ({@link Graft#knit}): thin sinew pours out first, writhing,
 * and thickens and sets into the part as it reaches the tip (rf129). {@code tools/preview_shapes.py} draws the same.
 */
public final class GraftDraw {
    private GraftDraw() {}

    private static final RenderType TYPE = RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE);
    private static final String SKIN = "skin_biomass";

    private static final Map<String, List<Graft.Bone>> CACHE = new HashMap<>();
    private static BodyPool cachedFrom;

    @Nullable
    private static List<Graft.Bone> bones(String slot, String part, boolean mirror) {
        BodyPool pool = RelicContent.bodies();
        if (pool != cachedFrom) {
            CACHE.clear();
            cachedFrom = pool;
        }
        String key = slot + ":" + part + ":" + mirror;
        if (CACHE.containsKey(key)) return CACHE.get(key);
        List<Graft.Bone> b = pool.get(BodyPart.Slot.byId(slot), part).map(p -> Graft.of(p, mirror)).orElse(null);
        CACHE.put(key, b);
        return b;
    }

    /** The arms drawn in place of the vanilla ones, if any: the grafted arms, or a musclemass's swollen ones. */
    @Nullable
    private static Shape armShape(ClientShapes.Entry e) {
        Shape arms = e.shown(Shape.Slot.ARMS);
        if (arms != null) return arms;
        return e.shown(Shape.Slot.HIDE) == Shape.MUSCLEMASS ? Shape.MUSCLEMASS : null;
    }

    private static Shape.Slot armSlot(ClientShapes.Entry e) {
        return e.shown(Shape.Slot.ARMS) != null ? Shape.Slot.ARMS : Shape.Slot.HIDE;
    }

    /** Whether the vanilla arms are hidden: once a grafted arm has grown far enough to stand in for them. */
    static boolean replacesArms(ClientShapes.Entry e) {
        Shape s = armShape(e);
        return s != null && e.grown(armSlot(e), 1) > 0.45f;
    }

    /** Every graft on a player (third person; {@code pose} is in the model's space, as layers draw). */
    static void draw(PoseStack pose, MultiBufferSource buffers, int light, PlayerModel<?> model, ClientShapes.Entry e, float age,
                     float partial, boolean leftHanded) {
        VertexConsumer vc = buffers.getBuffer(TYPE);
        Mat4[] lower = new Mat4[2];
        ModelPart[] lowerOn = new ModelPart[2];
        Shape arm = armShape(e);
        if (arm != null) {
            float k = e.grown(armSlot(e), partial);
            for (boolean left : new boolean[]{true, false}) {
                ModelPart part = left ? model.leftArm : model.rightArm;
                lower[left ? 0 : 1] = drawArmGraft(pose, vc, light, part, e, arm, k, age, left);
                lowerOn[left ? 0 : 1] = part;
            }
        }
        for (Shape.Slot slot : Shape.Slot.values()) {
            Shape s = e.shown(slot);
            if (s == null) continue;
            float k = e.grown(slot, partial);
            if (k <= 0.01f) continue;
            if (s == Shape.BONE_SHIELD) {
                boolean left = !leftHanded;
                int side = left ? 0 : 1;
                ModelPart part = left ? model.leftArm : model.rightArm;
                drawShield(pose, vc, light, part, lower[side], e, k, left);
            }
            for (String g : s.growths) {
                int at = g.indexOf('@');
                GraftPlace.Place place = GraftPlace.of(g.substring(at + 1));
                ModelPart part = switch (place.mount()) {
                    case HEAD -> model.head;
                    case BODY -> model.body;
                    case ARM_L -> model.leftArm;
                    case ARM_R -> model.rightArm;
                };
                List<Graft.Bone> bones = bones("growth", g.substring(0, at), place.mirror());
                if (bones == null) continue;
                pose.pushPose();
                part.translateAndRotate(pose);
                pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
                double[] grow = Graft.knit(bones, k);
                double[][] motion = writhe(bones, age, g.startsWith("tendrils") ? 11 : 4, g.hashCode());
                Mat4[] f = Graft.frames(bones, GraftPlace.root(place, 1, 1), curl(motion, bones, grow, age, g.hashCode()), null, grow);
                drawBones(pose, vc, light, bones, f, grow, e.tint, g.hashCode());
                pose.popPose();
            }
        }
    }

    /** One grafted arm, first person ({@code pose} already set up as the vanilla hand is drawn). */
    static void drawArm(PoseStack pose, MultiBufferSource buffers, int light, PlayerModel<?> model, ClientShapes.Entry e, float age, boolean left) {
        Shape arm = armShape(e);
        if (arm == null) return;
        VertexConsumer vc = buffers.getBuffer(TYPE);
        ModelPart part = left ? model.leftArm : model.rightArm;
        Mat4 lower = drawArmGraft(pose, vc, light, part, e, arm, e.grown(armSlot(e), 1), age, left);
        if (e.shown(Shape.Slot.HIDE) == Shape.BONE_SHIELD && left) drawShield(pose, vc, light, part, lower, e, e.grown(Shape.Slot.HIDE, 1), true);
    }

    /** Draws a grafted arm on {@code part}; returns its forearm's frame (for a bone shield), or null. */
    @Nullable
    private static Mat4 drawArmGraft(PoseStack pose, VertexConsumer vc, int light, ModelPart part, ClientShapes.Entry e, Shape arm, float k,
                                     float age, boolean left) {
        if (k <= 0.01f) return null;
        List<Graft.Bone> bones = bones("arm", arm.arm, !left);
        if (bones == null) return null;
        double swell = e.shown(Shape.Slot.HIDE) == Shape.MUSCLEMASS ? ShapeRules.MUSCLE_GRAFT : 1;
        // Sinew first, thin, then thickening into the arm as it sets.
        double w = arm.graftWidth * swell * (KNIT_THIN + (1 - KNIT_THIN) * k), l = arm.graftLength * swell;
        pose.pushPose();
        part.translateAndRotate(pose);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        double[] grow = Graft.knit(bones, k);
        Mat4[] f = Graft.frames(bones, GraftPlace.root(GraftPlace.shoulder(left), w, l), curl(armMotion(bones, age, left), bones, grow, age,
                left ? 11 : 13), null, grow);
        drawBones(pose, vc, light, bones, f, grow, e.tint, left ? 11 : 13);
        Mat4 lower = null;
        for (int i = 0; i < bones.size(); i++) if (bones.get(i).role().equals("lower")) lower = f[i];
        pose.popPose();
        return lower;
    }

    /** The bone shield's plate on the forearm: a grafted arm's, or a plain arm's elbow. */
    private static void drawShield(PoseStack pose, VertexConsumer vc, int light, ModelPart part, @Nullable Mat4 lower, ClientShapes.Entry e,
                                   float k, boolean left) {
        List<Graft.Bone> bones = bones("arm", Shape.BONE_SHIELD.arm, !left);
        if (bones == null) return;
        Graft.Bone shield = null;
        for (Graft.Bone b : bones) if (b.name().equals("shield")) shield = b;
        if (shield == null) return;
        Mat4 frame = lower != null ? lower
                : GraftPlace.root(GraftPlace.elbow(left), Shape.BONE_SHIELD.graftWidth, Shape.BONE_SHIELD.graftLength);
        frame = frame.translate(shield.pivot()[0], shield.pivot()[1], shield.pivot()[2]).scale(k, shield.stretch() * k, k);
        pose.pushPose();
        part.translateAndRotate(pose);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        Matrix4f cm = new Matrix4f(pose.last().pose()).mul(FacsimileModel.matrix(frame));
        Matrix3f n = new Matrix3f(pose.last().normal()).mul(FacsimileModel.rotation(frame));
        float tr = ((e.tint >> 16) & 255) / 255f, tg = ((e.tint >> 8) & 255) / 255f, tb = (e.tint & 255) / 255f;
        int c = 0;
        for (BodyPart.Cube cube : shield.cubes()) {
            FacsimileModel.cube(SKIN, vc, cm, n, cube, 1, light, OverlayTexture.NO_OVERLAY, tr, tg, tb, 1, 1, 1, 1, 900 + c++);
        }
        pose.popPose();
    }

    /** How thin a grafted arm is as it starts to knit, of its full width. */
    private static final double KNIT_THIN = 0.45;
    /** Degrees a bone still knitting writhes about, at its start (none once set). */
    private static final double CURL = 55;

    private static void drawBones(PoseStack pose, VertexConsumer vc, int light, List<Graft.Bone> bones, Mat4[] frames, @Nullable double[] grow,
                                  int tint, long salt) {
        Matrix4f base = pose.last().pose();
        Matrix3f baseNormal = pose.last().normal();
        float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
        for (int i = 0; i < bones.size(); i++) {
            Graft.Bone b = bones.get(i);
            if (b.cubes().isEmpty() || Graft.unborn(grow, i)) continue;
            Mat4 f = frames[i];
            Matrix3f n = new Matrix3f(baseNormal).mul(FacsimileModel.rotation(f));
            Matrix4f cm = new Matrix4f(base).mul(FacsimileModel.matrix(f)).scale(1, (float) b.stretch(), 1);
            int c = 0;
            for (BodyPart.Cube cube : b.cubes()) {
                FacsimileModel.cube(SKIN, vc, cm, n, cube, b.stretch(), light, OverlayTexture.NO_OVERLAY, tr, tg, tb, 1, 1, 1, 1,
                        salt + i * 977L + c * 131L);
                c++;
            }
        }
    }

    /** A grafted arm's own motion on top of the vanilla arm's: its claws flex, and a whip's links sway behind. */
    private static double[][] armMotion(List<Graft.Bone> bones, float age, boolean left) {
        double[][] extra = new double[bones.size()][];
        int link = 0;
        for (int i = 0; i < bones.size(); i++) {
            Graft.Bone b = bones.get(i);
            switch (b.role()) {
                case "link", "link_end" -> {
                    double a = Mth.sin(age * 0.18f - link * 0.8f + (left ? 0 : 1.6f)) * (6 + link * 2.5);
                    extra[i] = new double[]{a, 0, a * 0.4};
                    link++;
                }
                case "claw" -> extra[i] = new double[]{Mth.sin(age * 0.07f + i) * 6, 0, 0};
                case "lower" -> extra[i] = new double[]{-4 - Mth.sin(age * 0.05f) * 3, 0, 0};
                default -> {}
            }
        }
        return extra;
    }

    /** Bones still knitting writhe as the sinew in them twists into shape, the less grown the more; set ones keep {@code motion}. */
    private static double[][] curl(double[][] motion, List<Graft.Bone> bones, double[] grow, float age, int salt) {
        float phase = (salt & 1023) / 97f;
        for (int i = 0; i < bones.size(); i++) {
            double loose = 1 - grow[i];
            if (loose <= 0 || bones.get(i).parent() < 0) continue;
            double a = CURL * loose;
            double[] m = motion[i] == null ? new double[3] : motion[i].clone();
            m[0] += Mth.sin(age * 0.9f + i * 1.7f + phase) * a;
            m[2] += Mth.cos(age * 0.7f + i * 2.3f + phase) * a * 0.6;
            motion[i] = m;
        }
        return motion;
    }

    /** Growths writhe slowly, more at their tips. */
    private static double[][] writhe(List<Graft.Bone> bones, float age, double amplitude, int salt) {
        double[][] extra = new double[bones.size()][];
        float phase = (salt & 1023) / 160f;
        for (int i = 0; i < bones.size(); i++) {
            Graft.Bone b = bones.get(i);
            if (b.parent() < 0) continue;
            double depth = 1 + depth(bones, i) * 0.6;
            double a = amplitude * depth;
            extra[i] = new double[]{Mth.sin(age * 0.11f + i * 0.9f + phase) * a, 0, Mth.cos(age * 0.083f + i * 1.3f + phase) * a * 0.6};
        }
        return extra;
    }

    private static int depth(List<Graft.Bone> bones, int i) {
        int d = 0;
        for (int p = bones.get(i).parent(); p >= 0 && d < 8; p = bones.get(p).parent()) d++;
        return d;
    }
}
