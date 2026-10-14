package com.jams.relicforge.client.shape;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.client.facsimile.FacsimileModel;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.shape.Graft;
import com.jams.relicforge.core.shape.GraftMotion;
import com.jams.relicforge.core.shape.GraftPlace;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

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
 * and thickens and sets into the part as it reaches the tip (rf137). {@code tools/preview_shapes.py} draws the same.
 */
public final class GraftDraw {
    private GraftDraw() {}

    private static final RenderType TYPE = RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE);
    private static final String SKIN = "skin_biomass";

    private static final Map<String, List<Graft.Bone>> CACHE = new HashMap<>();
    private static final Map<String, Double> LENGTHS = new HashMap<>();
    private static BodyPool cachedFrom;

    @Nullable
    private static List<Graft.Bone> bones(String slot, String part, boolean mirror) {
        BodyPool pool = RelicContent.bodies();
        if (pool != cachedFrom) {
            CACHE.clear();
            LENGTHS.clear();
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
    static Shape armShape(ClientShapes.Entry e) {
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

    /** The legs drawn in place of the vanilla ones, if any (rf147). */
    @Nullable
    static Shape legShape(ClientShapes.Entry e) {
        return e.shown(Shape.Slot.LEGS);
    }

    /** Whether the vanilla legs are hidden: once grafted legs have grown far enough to stand on. */
    static boolean replacesLegs(ClientShapes.Entry e) {
        return legShape(e) != null && e.grown(Shape.Slot.LEGS, 1) > 0.45f;
    }

    /**
     * Moves {@code pose} to a limb's pivot and turns it as the rig has it (rf147): its own spring-driven pose rather
     * than the vanilla arm's or leg's, which only says where the pivot is. {@code limb} null (holding something up,
     * swimming, riding) keeps the vanilla pose.
     */
    private static void poseLimb(PoseStack pose, ModelPart part, @Nullable GraftMotion.Limb limb, boolean left, float yaw) {
        if (limb == null) {
            part.translateAndRotate(pose);
            return;
        }
        pose.translate(part.x / 16f, part.y / 16f, part.z / 16f);
        // As ModelPart turns: Z, then Y, then X. Out from the body is -Z on the left, +Z on the right; across the
        // chest is +Y on the left, -Y on the right.
        pose.mulPose(new Quaternionf().rotationZYX((float) Math.toRadians(left ? -limb.abd() : limb.abd()),
                (float) Math.toRadians(left ? limb.twist() : -limb.twist()) + yaw, (float) Math.toRadians(limb.pitch())));
    }

    @Nullable
    private static GraftMotion.Limb armPose(ClientShapes.Entry e, boolean left, float partial) {
        return e.rig.vanillaArms || !e.rig.armL.started() ? null : e.rig.arm(left, partial);
    }

    /** Every graft on a player (third person; {@code pose} is in the model's space, as layers draw). */
    static void draw(PoseStack pose, MultiBufferSource buffers, int light, PlayerModel<?> model, ClientShapes.Entry e, float age,
                     float partial, boolean leftHanded) {
        VertexConsumer vc = buffers.getBuffer(TYPE);
        Mat4[] lower = new Mat4[2];
        Shape arm = armShape(e);
        if (arm != null) {
            float k = e.grown(armSlot(e), partial);
            for (boolean left : new boolean[]{true, false}) {
                ModelPart part = left ? model.leftArm : model.rightArm;
                lower[left ? 0 : 1] = drawArmGraft(pose, vc, light, part, armPose(e, left, partial), model.body.yRot, e, arm, k, age, left,
                        1, GraftMotion.hand(arm));
            }
        }
        Shape legs = legShape(e);
        if (legs != null) {
            float k = e.grown(Shape.Slot.LEGS, partial);
            for (boolean left : new boolean[]{true, false}) drawLegGraft(pose, vc, light, left ? model.leftLeg : model.rightLeg, e, legs, k, partial, age, left);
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
                drawShield(pose, vc, light, part, arm != null ? armPose(e, left, partial) : null, model.body.yRot, lower[side], e, k, left, 1);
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

    /**
     * One grafted arm, first person ({@code pose} already set up as the vanilla hand is drawn, so the view sways and
     * swings it): smaller, lower and posed to strike ({@link GraftMotion#viewPose}, rf339), talons flaring open
     * through a blow ({@code attack}, the swing 0..1).
     */
    static void drawArm(PoseStack pose, MultiBufferSource buffers, int light, PlayerModel<?> model, ClientShapes.Entry e, float age, boolean left,
                        float attack) {
        Shape arm = armShape(e);
        if (arm == null) return;
        VertexConsumer vc = buffers.getBuffer(TYPE);
        ModelPart part = left ? model.leftArm : model.rightArm;
        GraftMotion.Limb limb = GraftMotion.viewPose(arm);
        double[] hand = GraftMotion.viewHand(arm);
        hand[1] *= 1 - 0.8 * Mth.sin(attack * Mth.PI);
        double[] drop = GraftMotion.VIEW_DROP;
        float scale = (float) GraftMotion.VIEW_SCALE;
        pose.pushPose();
        pose.translate(drop[0] / 16, drop[1] / 16, drop[2] / 16);
        Mat4 lower = drawArmGraft(pose, vc, light, part, limb, 0, e, arm, e.grown(armSlot(e), 1), age, left, scale, hand);
        if (e.shown(Shape.Slot.HIDE) == Shape.BONE_SHIELD && left) {
            drawShield(pose, vc, light, part, limb, 0, lower, e, e.grown(Shape.Slot.HIDE, 1), true, scale);
        }
        pose.popPose();
    }

    /**
     * Draws a grafted arm on {@code part}, {@code scale} of its size, its hand held as {@code hand} has it
     * ({@link GraftMotion#hand}); returns its forearm's frame (for a bone shield), or null.
     */
    @Nullable
    private static Mat4 drawArmGraft(PoseStack pose, VertexConsumer vc, int light, ModelPart part, @Nullable GraftMotion.Limb limb, float yaw,
                                     ClientShapes.Entry e, Shape arm, float k, float age, boolean left, float scale, double[] hand) {
        if (k <= 0.01f) return null;
        List<Graft.Bone> bones = bones("arm", arm.arm, !left);
        if (bones == null) return null;
        double swell = e.shown(Shape.Slot.HIDE) == Shape.MUSCLEMASS ? ShapeRules.MUSCLE_GRAFT : 1;
        // Sinew first, thin, then thickening into the arm as it sets.
        double w = arm.graftWidth * swell * (KNIT_THIN + (1 - KNIT_THIN) * k), l = arm.graftLength * swell;
        pose.pushPose();
        poseLimb(pose, part, limb, left, yaw);
        pose.scale(scale / 16f, scale / 16f, scale / 16f);
        double[] grow = Graft.knit(bones, k);
        double bend = limb != null ? limb.bend() : e.rig.armL.started() ? e.rig.arm(left, Minecraft.getInstance().getFrameTime()).bend() : 8;
        Mat4[] f = Graft.frames(bones, GraftPlace.root(GraftPlace.shoulder(left), w, l), curl(armMotion(bones, age, left, bend,
                e.rig.armSpeed(left), hand), bones, grow, age, left ? 11 : 13), null, grow);
        drawBones(pose, vc, light, bones, f, grow, e.tint, left ? 11 : 13);
        Mat4 lower = null;
        for (int i = 0; i < bones.size(); i++) if (bones.get(i).role().equals("lower")) lower = f[i];
        pose.popPose();
        return lower;
    }

    /** The bone shield's plate on the forearm: a grafted arm's, or a plain arm's elbow. */
    private static void drawShield(PoseStack pose, VertexConsumer vc, int light, ModelPart part, @Nullable GraftMotion.Limb limb, float yaw,
                                   @Nullable Mat4 lower, ClientShapes.Entry e, float k, boolean left, float scale) {
        List<Graft.Bone> bones = bones("arm", Shape.BONE_SHIELD.arm, !left);
        if (bones == null) return;
        Graft.Bone shield = null;
        for (Graft.Bone b : bones) if (b.name().equals("shield")) shield = b;
        if (shield == null) return;
        Mat4 frame = lower != null ? lower
                : GraftPlace.root(GraftPlace.elbow(left), Shape.BONE_SHIELD.graftWidth, Shape.BONE_SHIELD.graftLength);
        frame = frame.translate(shield.pivot()[0], shield.pivot()[1], shield.pivot()[2]).scale(k, shield.stretch() * k, k);
        pose.pushPose();
        poseLimb(pose, part, limb, left, yaw);
        pose.scale(scale / 16f, scale / 16f, scale / 16f);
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

    /**
     * A grafted arm's own motion within it (rf147): the elbow folds as the rig has it, its claws flex, and a whip's
     * links trail behind the arm's swing ({@code speed}, degrees a tick) and sway when it's still; the hand cocks and the
     * talons on it curl as {@code hand} ({wrist, talons}) has them (rf339).
     */
    private static double[][] armMotion(List<Graft.Bone> bones, float age, boolean left, double bend, double speed, double[] hand) {
        double[][] extra = new double[bones.size()][];
        int link = 0;
        double trail = Mth.clamp(speed * 0.9, -38, 38);
        for (int i = 0; i < bones.size(); i++) {
            Graft.Bone b = bones.get(i);
            switch (b.role()) {
                case "link", "link_end" -> {
                    double a = Mth.sin(age * 0.18f - link * 0.8f + (left ? 0 : 1.6f)) * (4 + link * 1.5);
                    extra[i] = new double[]{a + trail * (1 + link * 0.35), 0, a * 0.4};
                    link++;
                }
                case "claw" -> {
                    int p = b.parent();
                    double curl = p >= 0 && bones.get(p).role().equals("end") ? hand[1] : 0;
                    extra[i] = new double[]{Mth.sin(age * 0.07f + i) * 6 + curl, 0, 0};
                }
                case "end" -> extra[i] = new double[]{hand[0], 0, 0};
                // (The forearm folds forward: +X in a graft's own space, whose front is -Z.)
                case "lower" -> extra[i] = new double[]{bend, 0, 0};
                default -> {}
            }
        }
        return extra;
    }

    /**
     * One grafted leg (rf147), hung from the vanilla leg's hip in its place and fitted so its foot reaches the ground
     * ({@link Shape#LEG_DROP} below the hip): the thigh swings as the rig has it, the knee folds back and the foot
     * tips against it to stay flat.
     */
    private static void drawLegGraft(PoseStack pose, VertexConsumer vc, int light, ModelPart part, ClientShapes.Entry e, Shape legs, float k,
                                     float partial, float age, boolean left) {
        if (k <= 0.01f) return;
        List<Graft.Bone> bones = bones("leg", legs.arm, !left);
        if (bones == null) return;
        double len = LENGTHS.computeIfAbsent(legs.arm + ":" + !left, key -> Graft.length(bones));
        double l = len > 0.5 ? Shape.LEG_DROP / len : 1;
        double w = legs.graftWidth * (KNIT_THIN + (1 - KNIT_THIN) * k);
        GraftMotion.Limb limb = e.rig.vanillaLegs || !e.rig.legL.started() ? null : e.rig.leg(left, partial);
        pose.pushPose();
        poseLimb(pose, part, limb, left, 0);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        double bend = limb == null ? 4 : limb.bend();
        double[][] motion = new double[bones.size()][];
        for (int i = 0; i < bones.size(); i++) {
            switch (bones.get(i).role()) {
                case "lower" -> motion[i] = new double[]{-bend, 0, 0};
                case "end" -> motion[i] = new double[]{bend * 0.7, 0, 0};
                default -> {}
            }
        }
        double[] grow = Graft.knit(bones, k);
        Mat4 root = Mat4.identity().mul(GraftPlace.TO_MODEL).scale(w, l, w);
        Mat4[] f = Graft.frames(bones, root, curl(motion, bones, grow, age, left ? 17 : 19), null, grow);
        drawBones(pose, vc, light, bones, f, grow, e.tint, left ? 17 : 19);
        pose.popPose();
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
