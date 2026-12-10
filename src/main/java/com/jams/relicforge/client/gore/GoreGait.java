package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GaitLean;
import com.jams.relicforge.core.gore.GaitPick;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.gore.Limbs;
import com.jams.relicforge.client.blight.ModelAnatomy;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Pose layers on a vanilla humanoid's own animation (design "Applying it to any mob"): after setupAnim, each wounded
 * limb's controller takes over from what the animation said, blended in over {@link #BLEND} ticks from the moment it
 * changed. Legs by the gait their inventory gives (core.gore.GaitPick): a hurt leg limps (half its swing), a broken one
 * drags stiff behind, one leg gone hops, none crawls: the whole figure tipped face down, arms pulling. A broken arm
 * hangs and sways; a broken head lolls. No keyframes per mob: the same rules on every humanoid model.
 */
public final class GoreGait {
    private GoreGait() {}

    static final float BLEND = 8;

    /** How far the wounded pose has taken over, 0..1 (smoothstep over {@link #BLEND} ticks). */
    static float weight(Limbs l, LivingEntity e, float age) {
        float t = Mth.clamp((age - l.changedAt) / BLEND, 0, 1);
        if (l.changedAt < -100) t = 1;
        return t * t * (3 - 2 * t);
    }

    private static Limbs limbs(LivingEntity e) {
        Limbs l = Limbs.get(e);
        if (l == null || l.state() == 0 || l.plan() == null || !l.plan().id().startsWith("humanoid")) return null;
        return l;
    }

    /** After the humanoid's own setupAnim. */
    public static void after(HumanoidModel<?> m, LivingEntity e, float swing, float amount, float age) {
        Limbs l = limbs(e);
        if (l == null) return;
        BodyPlan plan = l.plan();
        long state = l.state();
        float k = weight(l, e, age);
        GaitPick gait = GaitPick.of(plan, state);
        float phase = swing * 0.6662f;
        for (int i : plan.of(BodyPlan.Role.LEG)) {
            ModelPart leg = plan.limb(i).side() > 0 ? m.rightLeg : m.leftLeg;
            float out = plan.limb(i).side() > 0 ? 1 : -1;
            switch (LimbState.stage(state, i)) {
                case LimbState.HURT -> leg.xRot *= 1 - 0.5f * k;
                case LimbState.BROKEN -> {
                    if (gait == GaitPick.CRAWL) break;
                    // Dragged: held stiff behind, scraping.
                    leg.xRot = Mth.lerp(k, leg.xRot, 0.35f + 0.05f * Mth.sin(age * 0.2f));
                    leg.zRot = Mth.lerp(k, leg.zRot, 0.08f * out);
                }
                case LimbState.GONE -> leg.xRot = Mth.lerp(k, leg.xRot, -0.3f);
                default -> {
                }
            }
        }
        switch (gait) {
            case LIMP, DRAG -> {
                // A lurch onto the good leg each stride.
                float dip = k * (gait == GaitPick.DRAG ? 1.2f : 0.6f) * Math.max(0, Mth.sin(phase)) * Math.min(1, amount * 1.5f);
                lift(m, -dip);
            }
            case HOP -> {
                for (int i : plan.of(BodyPlan.Role.LEG)) {
                    if (LimbState.stage(state, i) >= LimbState.BROKEN) continue;
                    ModelPart leg = plan.limb(i).side() > 0 ? m.rightLeg : m.leftLeg;
                    leg.xRot = Mth.lerp(k, leg.xRot, 0.1f * Mth.sin(phase * 2));
                    leg.zRot = Mth.lerp(k, leg.zRot, 0);
                }
                lift(m, k * 2.5f * Math.abs(Mth.sin(phase)) * Math.min(1, amount * 1.5f));
            }
            case CRAWL, FALLEN -> crawl(m, k, phase, amount);
            default -> {
            }
        }
        for (int i : plan.of(BodyPlan.Role.HEAD)) {
            if (LimbState.stage(state, i) != LimbState.BROKEN) continue;
            // (Set, not added to: the animation never resets a head's roll, so adding spun it round.)
            m.head.zRot = k * 0.35f * Mth.sin(age * 0.05f);
            m.head.xRot += k * 0.3f;
            m.hat.copyFrom(m.head);
        }
        arms(m, e, age, l, k, gait, phase);
    }

    /** After a subclass has posed the arms its own way (zombies, skeletons, piglins, drowned). */
    public static void arms(HumanoidModel<?> m, LivingEntity e, float age) {
        Limbs l = limbs(e);
        if (l == null) return;
        GaitPick gait = GaitPick.of(l.plan(), l.state());
        arms(m, e, age, l, weight(l, e, age), gait, e.walkAnimation.position(age - e.tickCount) * 0.6662f);
    }

    private static void arms(HumanoidModel<?> m, LivingEntity e, float age, Limbs l, float k, GaitPick gait, float phase) {
        BodyPlan plan = l.plan();
        long state = l.state();
        boolean crawl = gait == GaitPick.CRAWL || gait == GaitPick.FALLEN;
        for (int i : plan.of(BodyPlan.Role.ARM)) {
            boolean right = plan.limb(i).side() > 0;
            ModelPart arm = right ? m.rightArm : m.leftArm;
            int stage = LimbState.stage(state, i);
            if (crawl && stage < LimbState.BROKEN) {
                // Hauling itself along: reach forward, pull back, one arm then the other.
                float pull = 0.45f * Mth.sin(phase + (right ? 0 : Mth.PI));
                arm.xRot = Mth.lerp(k, arm.xRot, -Mth.HALF_PI - 0.3f + pull);
                arm.yRot = Mth.lerp(k, arm.yRot, 0);
                arm.zRot = Mth.lerp(k, arm.zRot, (right ? 0.15f : -0.15f));
            } else if (stage == LimbState.BROKEN) {
                // Hanging dead from the shoulder, swinging with the body.
                arm.xRot = Mth.lerp(k, arm.xRot, (crawl ? -0.2f : 0) + 0.15f * Mth.sin(age * 0.12f + i));
                arm.yRot = Mth.lerp(k, arm.yRot, 0);
                arm.zRot = Mth.lerp(k, arm.zRot, right ? 0.12f : -0.12f);
            } else if (stage == LimbState.GONE) {
                arm.xRot = Mth.lerp(k, arm.xRot, 0.1f * Mth.sin(age * 0.12f + i));
            }
        }
    }

    /** Every top-level part up (negative: down) by {@code px} pixels. */
    private static void lift(HumanoidModel<?> m, float px) {
        for (ModelPart p : new ModelPart[]{m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) p.y -= px;
    }

    /** The whole figure tipped face down about its feet (model y 24), slid back over its box, lying on the ground. */
    private static void crawl(HumanoidModel<?> m, float k, float phase, float amount) {
        float phi = k * Mth.HALF_PI, c = Mth.cos(phi), s = Mth.sin(phi);
        for (ModelPart p : new ModelPart[]{m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) {
            float y = p.y - 24, z = p.z;
            p.y = 24 + y * c - z * s - 2 * k;
            p.z = y * s + z * c + 16 * k;
            p.xRot += phi;
        }
        // Face up off the ground; legs trailing, kicking a little.
        m.head.xRot -= k * 0.9f;
        m.hat.copyFrom(m.head);
        m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, phi + 0.1f * Mth.sin(phase) * amount);
        m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, phi - 0.1f * Mth.sin(phase) * amount);
    }

    // --- any other model (animals, spiders, golems...) -----------------------------------------------------------

    /**
     * After any non-humanoid model's setupAnim, before it's drawn: the parts matched to wounded legs and head
     * (core.gore.AnatomyMatch) take over, and the whole figure leans for its gait (core.gore.GaitLean) about its feet.
     * The parts' poses are put back after the creature (GoreBodies snapshots them in Pre); the lean is on the
     * renderer's own pushed pose, popped by the renderer.
     */
    public static void anyModel(EntityModel<?> model, LivingEntity e, float partial, PoseStack pose) {
        if (model == null || model instanceof HumanoidModel<?> && limbs(e) != null) return;
        if (!(e instanceof net.minecraft.world.entity.Mob) || e instanceof com.jams.relicforge.entity.Facsimile) return;
        Limbs l = Limbs.get(e);
        if (l == null || l.state() == 0 || l.plan() == null) return;
        BodyPlan plan = l.plan();
        long state = l.state();
        ModelAnatomy ma = ModelAnatomy.of(model);
        int[] match = GoreBodies.match(ma, plan);
        if (match == null) return;
        float age = e.tickCount + partial;
        float k = weight(l, e, age);
        GaitPick gait = GaitPick.of(plan, state);
        float swing = e.walkAnimation.position(partial), amount = Math.min(1, e.walkAnimation.speed(partial));
        float phase = swing * 0.6662f;
        boolean many = plan.kind() == BodyPlan.Kind.MANY_LEGGED;
        boolean down = gait == GaitPick.CRAWL || gait == GaitPick.FALLEN;
        int[] legs = plan.of(BodyPlan.Role.LEG);
        for (int n = 0; n < legs.length; n++) {
            int i = legs[n];
            if (match[i] < 0) continue;
            ModelPart leg = ma.parts.get(match[i]);
            PartPose rest = leg.getInitialPose();
            int stage = LimbState.stage(state, i);
            boolean front = n < legs.length / 2;
            if (many) {
                // A spider's legs reach out sideways: a broken one curls under and stops stepping; a lost one is a stub held still.
                if (stage == LimbState.BROKEN) {
                    leg.yRot = Mth.lerp(k, leg.yRot, rest.yRot);
                    leg.zRot = Mth.lerp(k, leg.zRot, rest.zRot * 1.6f + 0.05f * Mth.sin(age * 0.3f + n));
                } else if (stage == LimbState.GONE) {
                    leg.yRot = Mth.lerp(k, leg.yRot, rest.yRot);
                    leg.zRot = Mth.lerp(k, leg.zRot, rest.zRot);
                } else if (stage == LimbState.HURT) {
                    leg.yRot = Mth.lerp(0.5f * k, leg.yRot, rest.yRot);
                }
                continue;
            }
            switch (stage) {
                case LimbState.HURT -> leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + (leg.xRot - rest.xRot) * 0.5f);
                case LimbState.BROKEN -> {
                    // Folded under when it's down, else held stiff and trailing (a front leg dragged back, a hind one out behind).
                    float to = down ? rest.xRot + (front ? -1.2f : 1.2f) : rest.xRot + (front ? 0.45f : 0.7f) + 0.05f * Mth.sin(age * 0.2f + n);
                    leg.xRot = Mth.lerp(k, leg.xRot, to);
                }
                case LimbState.GONE -> leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + (front ? -0.35f : 0.35f) + 0.08f * Mth.sin(age * 0.15f + n));
                default -> {
                    if (gait == GaitPick.SCOOT) {
                        // The pair it has pushes together, harder.
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + 1.1f * Mth.sin(phase) * amount);
                    } else if (gait == GaitPick.ON_SIDE) {
                        // Lying on its side: the free legs paddle slowly in the air.
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + 0.6f * Mth.sin(age * 0.25f + n * 1.7f));
                    } else if (down) {
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + (front ? -1.2f : 1.2f));
                    }
                }
            }
        }
        for (int i : plan.of(BodyPlan.Role.HEAD)) {
            if (match[i] < 0 || LimbState.stage(state, i) != LimbState.BROKEN) continue;
            ModelPart head = ma.parts.get(match[i]);
            // Lolling: set, never added to (a model's animation may not reset its roll).
            head.zRot = k * 0.35f * Mth.sin(age * 0.05f);
            head.xRot += k * 0.35f;
        }
        lean(pose, plan, state, gait, k, phase, amount, age);
    }

    /** The whole figure turned about its feet (model y 24) by its gait's lean, sunk toward the ground, bobbing on three legs. */
    private static void lean(PoseStack pose, BodyPlan plan, long state, GaitPick gait, float k, float phase, float amount, float age) {
        double legLen = 0;
        for (int i : plan.of(BodyPlan.Role.LEG)) legLen = Math.max(legLen, plan.limb(i).max()[1]);
        if (gait == GaitPick.CRAWL || gait == GaitPick.FALLEN) {
            if (plan.kind() == BodyPlan.Kind.BIPED) {
                // A biped that isn't a humanoid model: tipped face down onto the ground, slid back over its box.
                float h = (float) plan.height() / 16f;
                // (Outer frame first: lifted off the ground by a little of its thickness and slid back half its height.)
                pose.translate(0, 1.5f - 0.15f * k, h * 0.5f * k);
                pose.mulPose(Axis.XP.rotation(k * Mth.HALF_PI));
                pose.translate(0, -1.5f, 0);
                return;
            }
        }
        GaitLean lean = GaitLean.of(plan, state, gait);
        float bob = 0;
        if (gait == GaitPick.TRIPOD) bob = -0.05f * Math.abs(Mth.sin(phase * 1.5f)) * amount;
        else if (gait == GaitPick.HOP) bob = -0.12f * Math.abs(Mth.sin(phase)) * amount;
        if (lean == GaitLean.NONE && bob == 0) return;
        float drop = (float) (lean.drop() * legLen / 16) + bob;
        pose.translate(0, 1.5f + drop * k, 0);
        // Model space: y down, the creature's right -X, front -Z. Pitch dips the front; roll > 0 dips the right side.
        if (lean.pitch() != 0) pose.mulPose(Axis.XP.rotation((float) lean.pitch() * k));
        if (lean.roll() != 0) pose.mulPose(Axis.ZP.rotation((float) -lean.roll() * k));
        pose.translate(0, -1.5f, 0);
    }
}
