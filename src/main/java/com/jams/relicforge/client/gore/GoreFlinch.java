package com.jams.relicforge.client.gore;

import com.jams.relicforge.client.blight.ModelAnatomy;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.gore.Limbs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Flinches where the blow lands (gore impact pass step 3; Jams V4/V5 A). Every hit moves the part it struck, scaled by
 * the blow against max health: a head snaps away from it, an arm jerks back and its swing stops, a leg's knee buckles
 * and the body dips that side, a trunk doubles over or twists away; the whole figure takes half a step back, by pose
 * only (nothing is shoved). Snapped in over a tick and let go over 3 to 6. A heavy blow (a quarter of max health or
 * more) holds the struck pose 2 to 4 ticks first, shaking, before it lets go: the hit-stop, drawn on the client only.
 * Read from what network.GoreHitPacket left on the creature's Limbs.
 */
final class GoreFlinch {
    private GoreFlinch() {}

    static final float HEAVY = 0.25f;
    /** Ticks after a blow that anything still moves (snap 1 + hold 4 + let go 6, and a spare). */
    static final int SPAN = 12;

    /** How far limb {@code i}'s flinch is in, 0..1, at {@code now} (game time with the partial tick). */
    static float env(Limbs l, int i, double now) {
        long t0 = l.lastHitTick[i];
        if (t0 == 0) return 0;
        double t = now - t0;
        if (t < 0 || t > SPAN) return 0;
        float share = l.lastHitShare[i];
        if (t < 1) return (float) t;
        float hold = hold(share);
        if (t < 1 + hold) return 1;
        double u = (t - 1 - hold) / (3 + 3 * Math.min(1, share * 4));
        if (u >= 1) return 0;
        return (float) (1 - u * u * (3 - 2 * u));
    }

    /** The hit-stop: how long a blow holds the struck pose before letting go (none for a light one). */
    static float hold(float share) {
        if (!com.jams.relicforge.client.ClientConfig.hitStop()) return 0;
        return share >= HEAVY ? Mth.clamp(2 + (share - HEAVY) * 8, 2, 4) : 0;
    }

    /** Whether limb {@code i} is in its hit-stop now (it shakes). */
    static boolean holding(Limbs l, int i, double now) {
        double t = now - l.lastHitTick[i];
        return l.lastHitTick[i] != 0 && t >= 1 && t < 1 + hold(l.lastHitShare[i]);
    }

    /** How big a flinch is: a punch still shows, a third of the creature's health is the most. */
    static float amp(Limbs l, int i) {
        return Mth.clamp(l.lastHitShare[i] * 4, 0.2f, 1);
    }

    static boolean active(LivingEntity e, Limbs l) {
        long now = e.level().getGameTime();
        for (int i = 0; i < LimbState.MAX; i++) if (l.lastHitTick[i] != 0 && now - l.lastHitTick[i] <= SPAN) return true;
        return false;
    }

    /** Model-space direction the blow pushed (Y down, the creature's right -X, front -Z): into the face it struck. */
    static float[] push(int bodyFace) {
        float[] nb = new float[3];
        nb[bodyFace / 2] = (bodyFace & 1) == 1 ? 1 : -1;
        return new float[]{nb[0], nb[1], -nb[2]};
    }

    private static double now(LivingEntity e, float partial) {
        return e.level().getGameTime() + partial;
    }

    // --- vanilla humanoids -----------------------------------------------------------------------------------

    /** After a humanoid's setupAnim (and the gore's pose layers): each struck part flinches. */
    static void humanoid(HumanoidModel<?> m, LivingEntity e, Limbs l, float partial, boolean armsOnly) {
        BodyPlan plan = l.plan();
        if (plan == null || !active(e, l)) return;
        double now = now(e, partial);
        float back = 0, dip = 0;
        for (int i = 0; i < plan.size(); i++) {
            float k = env(l, i, now);
            if (k <= 0) continue;
            float a = k * amp(l, i);
            float[] p = push(l.lastHitFace[i]);
            float shake = holding(l, i, now) ? 0.04f * Mth.sin((float) now * 9.1f) : 0;
            BodyPlan.Limb limb = plan.limb(i);
            boolean right = limb.side() > 0;
            switch (limb.role()) {
                case HEAD -> {
                    if (armsOnly) break;
                    // Snaps away from the blow: back from the front, round from the side.
                    m.head.xRot += -0.6f * a * p[2] + shake;
                    m.head.yRot += 0.5f * a * p[0];
                    m.head.zRot += -0.35f * a * p[0];
                    m.hat.copyFrom(m.head);
                    m.body.xRot += -0.08f * a * p[2];
                    back += 0.6f * a * p[2];
                }
                case ARM -> {
                    ModelPart arm = right ? m.rightArm : m.leftArm;
                    arm.xRot += 0.7f * a + shake;
                    arm.zRot += (right ? 0.25f : -0.25f) * a;
                    // The swing it was making stops.
                    m.attackTime *= 1 - k;
                }
                case LEG -> {
                    if (armsOnly) break;
                    ModelPart leg = right ? m.rightLeg : m.leftLeg;
                    leg.xRot += -0.5f * a + shake;
                    dip += 1.6f * a;
                }
                case TRUNK -> {
                    if (armsOnly) break;
                    // Doubled over from the front or back, twisted away from a side.
                    float fold = 0.35f * a * (p[2] >= 0 ? 1 : -0.6f) * Math.abs(p[2]) + shake;
                    m.body.xRot += fold;
                    m.body.yRot += 0.4f * a * p[0];
                    m.head.xRot += fold * 0.6f;
                    m.hat.copyFrom(m.head);
                    back += 0.8f * a * p[2];
                }
                default -> {
                }
            }
        }
        if (armsOnly) return;
        if (back != 0 || dip != 0) {
            float z = Mth.clamp(back, -1.5f, 1.5f), y = Math.min(dip, 2);
            for (ModelPart p : new ModelPart[]{m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) {
                p.z += z;
                p.y += y;
            }
        }
    }

    // --- any other model --------------------------------------------------------------------------------------

    /** Struck parts of any other model (the parts matched to the plan's limbs). */
    static void parts(EntityModel<?> model, LivingEntity e, Limbs l, float partial) {
        BodyPlan plan = l.plan();
        if (plan == null || !active(e, l)) return;
        ModelAnatomy ma = ModelAnatomy.of(model);
        int[] match = GoreBodies.match(ma, plan);
        if (match == null) return;
        double now = now(e, partial);
        for (int i = 0; i < plan.size(); i++) {
            if (match[i] < 0) continue;
            float k = env(l, i, now);
            if (k <= 0) continue;
            float a = k * amp(l, i);
            float[] p = push(l.lastHitFace[i]);
            float shake = holding(l, i, now) ? 0.04f * Mth.sin((float) now * 9.1f) : 0;
            ModelPart part = plan.limb(i).role() == BodyPlan.Role.HEAD ? GoreBodies.headPivot(ma, match[i]) : ma.parts.get(match[i]);
            switch (plan.limb(i).role()) {
                case HEAD -> {
                    part.xRot += -0.5f * a * p[2] + shake;
                    part.yRot += 0.4f * a * p[0];
                    part.zRot += -0.3f * a * p[0];
                }
                case LEG -> part.xRot += (plan.kind() == BodyPlan.Kind.MANY_LEGGED ? 0 : -0.45f * a) + shake;
                case ARM, WING, TAIL -> part.xRot += 0.5f * a + shake;
                default -> {
                }
            }
        }
    }

    /** The whole figure's share (on the renderer's pose): a trunk blow folds it, any blow steps it back, a leg dips it. */
    static void figure(PoseStack pose, LivingEntity e, Limbs l, float partial) {
        BodyPlan plan = l.plan();
        if (plan == null || !active(e, l)) return;
        double now = now(e, partial);
        float back = 0, fold = 0, dip = 0, roll = 0;
        for (int i = 0; i < plan.size(); i++) {
            float k = env(l, i, now);
            if (k <= 0) continue;
            float a = k * amp(l, i);
            float[] p = push(l.lastHitFace[i]);
            BodyPlan.Role role = plan.limb(i).role();
            back += (role == BodyPlan.Role.TRUNK ? 0.06f : 0.03f) * a * p[2];
            if (role == BodyPlan.Role.TRUNK) {
                fold += 0.12f * a * p[2];
                roll += 0.1f * a * p[0];
            }
            if (role == BodyPlan.Role.LEG) {
                dip += 0.06f * a;
                roll += 0.06f * a * (plan.limb(i).side() > 0 ? -1 : 1);
            }
        }
        if (back == 0 && fold == 0 && dip == 0 && roll == 0) return;
        pose.translate(0, Math.min(dip, 0.12f), Mth.clamp(back, -0.1f, 0.1f));
        pose.translate(0, 1.5f, 0);
        if (fold != 0) pose.mulPose(Axis.XP.rotation(Mth.clamp(fold, -0.2f, 0.2f)));
        if (roll != 0) pose.mulPose(Axis.ZP.rotation(Mth.clamp(roll, -0.15f, 0.15f)));
        pose.translate(0, -1.5f, 0);
    }
}
