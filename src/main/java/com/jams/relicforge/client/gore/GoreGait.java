package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GaitPick;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.gore.Limbs;
import net.minecraft.client.model.HumanoidModel;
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
}
