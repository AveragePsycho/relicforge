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
        if (l.changedAt < -100 || l.changedAt > age + 1) t = 1;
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
        if (l == null) {
            Limbs f = flinching(e);
            if (f != null) GoreFlinch.humanoid(m, e, f, age - e.tickCount, false);
            GoreCorpses.limp(m, e);
            return;
        }
        BodyPlan plan = l.plan();
        long state = l.state();
        float k = weight(l, e, age);
        GaitPick gait = GaitPick.of(plan, state);
        float phase = swing * 0.6662f;
        float partial = age - e.tickCount;
        float[] sw = GoreDangle.step(e, age, partial, phase, Math.min(1, amount));
        float gain = Mth.lerp(k, 1, stride(plan, state));
        for (int i : plan.of(BodyPlan.Role.LEG)) {
            ModelPart leg = plan.limb(i).side() > 0 ? m.rightLeg : m.leftLeg;
            float out = plan.limb(i).side() > 0 ? 1 : -1;
            switch (LimbState.stage(state, i)) {
                case LimbState.HURT -> leg.xRot *= gain * (1 - 0.5f * k);
                case LimbState.BROKEN -> {
                    if (gait == GaitPick.CRAWL) break;
                    // Dragged: hanging off the hip behind it, scraping, swinging with the body.
                    leg.xRot = Mth.lerp(k, leg.xRot, 0.35f + 0.5f * sw[i * 4]);
                    leg.zRot = Mth.lerp(k, leg.zRot, 0.08f * out + 0.4f * sw[i * 4 + 2]);
                }
                case LimbState.GONE -> leg.xRot = Mth.lerp(k, leg.xRot, -0.3f + 0.5f * sw[i * 4]);
                default -> leg.xRot = Mth.clamp(leg.xRot * gain, -1.3f, 1.3f);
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
            case CRAWL, FALLEN -> crawl(m, trip(l, age, k), phase, amount);
            default -> {
            }
        }
        for (int i : plan.of(BodyPlan.Role.HEAD)) {
            if (LimbState.stage(state, i) != LimbState.BROKEN) continue;
            // (Set, not added to: the animation never resets a head's roll, so adding spun it round.)
            m.head.zRot = k * (0.2f * Mth.sin(age * 0.05f) + 0.6f * sw[i * 4 + 2]);
            m.head.xRot += k * (0.3f + 0.4f * sw[i * 4]);
            m.hat.copyFrom(m.head);
        }
        arms(m, e, age, l, k, gait, phase, sw, gain);
        GoreFlinch.humanoid(m, e, l, partial, false);
        GoreCorpses.limp(m, e);
    }

    /** A humanoid not wounded but flinching from a blow (impact pass step 3), or null. */
    private static Limbs flinching(LivingEntity e) {
        Limbs l = Limbs.get(e);
        if (l == null || l.plan() == null || !l.plan().id().startsWith("humanoid") || e instanceof com.jams.relicforge.entity.Facsimile) return null;
        return GoreFlinch.active(e, l) ? l : null;
    }

    /** Ticks a creature takes to go down when a leg gives way (impact pass step 4). */
    static final float TRIP = 10;

    /**
     * How far down a creature is that just lost its footing: falling forward like a weight over {@link #TRIP} ticks
     * (slow then fast), a little bounce as it lands. Otherwise the ordinary blend {@code k}.
     */
    static float trip(Limbs l, float age, float k) {
        float t = age - l.tripAt;
        if (l.tripAt < -100 || t < 0 || t > TRIP + 8) return k;
        if (t < TRIP) {
            float u = t / TRIP;
            return u * u;
        }
        return 1 - 0.08f * Mth.sin((t - TRIP) / 8 * Mth.PI);
    }

    /**
     * How much bigger a wounded creature's strides are drawn: slowed by its legs (gore.GoreEvents' speed modifier),
     * vanilla shrinks its walk to a shuffle with the speed; a limping creature should take full steps, just slower.
     */
    static float stride(BodyPlan plan, long state) {
        double speed = com.jams.relicforge.core.gore.LimbEffects.of(plan, state).speed();
        return (float) Mth.clamp(1 / Math.max(speed, 0.3), 1, 2.2);
    }

    /** After a subclass has posed the arms its own way (zombies, skeletons, piglins, drowned). */
    public static void arms(HumanoidModel<?> m, LivingEntity e, float age) {
        Limbs l = limbs(e);
        if (l == null) {
            Limbs f = flinching(e);
            if (f != null) GoreFlinch.humanoid(m, e, f, age - e.tickCount, true);
            GoreCorpses.limp(m, e);
            return;
        }
        GaitPick gait = GaitPick.of(l.plan(), l.state());
        float k = weight(l, e, age), partial = age - e.tickCount;
        float phase = e.walkAnimation.position(partial) * 0.6662f;
        // (Steps nothing new this frame: after() already did; the same swing comes back.)
        float[] sw = GoreDangle.step(e, age, partial, phase, Math.min(1, e.walkAnimation.speed(partial)));
        // (No stride gain here: after() already scaled the arms' swing, and these arms were posed again from it.)
        arms(m, e, age, l, k, gait, phase, sw, 1);
        GoreFlinch.humanoid(m, e, l, partial, true);
        GoreCorpses.limp(m, e);
    }

    private static void arms(HumanoidModel<?> m, LivingEntity e, float age, Limbs l, float k, GaitPick gait, float phase, float[] sw, float gain) {
        BodyPlan plan = l.plan();
        long state = l.state();
        boolean crawl = gait == GaitPick.CRAWL || gait == GaitPick.FALLEN;
        for (int i : plan.of(BodyPlan.Role.ARM)) {
            boolean right = plan.limb(i).side() > 0;
            ModelPart arm = right ? m.rightArm : m.leftArm;
            int stage = LimbState.stage(state, i);
            if (crawl && stage < LimbState.BROKEN) {
                // Hauling itself along: reach forward, pull back, one arm then the other.
                // (Big reaches when it's moving: it's hauling itself along at half pace.)
                float reach = 0.3f + 0.6f * Mth.clamp(e.walkAnimation.speed(age - e.tickCount) * 3, 0, 1);
                float pull = reach * Mth.sin(phase * 1.4f + (right ? 0 : Mth.PI));
                arm.xRot = Mth.lerp(k, arm.xRot, -Mth.HALF_PI - 0.3f + pull);
                arm.yRot = Mth.lerp(k, arm.yRot, 0);
                arm.zRot = Mth.lerp(k, arm.zRot, (right ? 0.15f : -0.15f));
            } else if (stage == LimbState.BROKEN) {
                // Hanging dead from the shoulder, swinging with the body.
                arm.xRot = Mth.lerp(k, arm.xRot, (crawl ? -0.2f : 0) + sw[i * 4]);
                arm.yRot = Mth.lerp(k, arm.yRot, 0);
                arm.zRot = Mth.lerp(k, arm.zRot, (right ? 0.12f : -0.12f) - sw[i * 4 + 2]);
            } else if (stage == LimbState.GONE) {
                arm.xRot = Mth.lerp(k, arm.xRot, 0.6f * sw[i * 4]);
                arm.zRot = Mth.lerp(k, arm.zRot, -0.5f * sw[i * 4 + 2]);
            } else if (gain != 1 && !crawl && Math.abs(arm.xRot) < 1.2f) {
                // A working arm swings with the fuller stride (not one held out, a zombie's or a bow's).
                arm.xRot = Mth.clamp(arm.xRot * gain, -1.3f, 1.3f);
            }
        }
        // An arm just broken: the other hand grabs it a moment, then goes back to the fight (impact pass step 4).
        float c = age - l.clutchAt;
        if (!crawl && l.clutchAt > -100 && c >= 0 && c < CLUTCH && l.clutchLimb >= 0 && l.clutchLimb < plan.size()) {
            boolean brokenRight = plan.limb(l.clutchLimb).side() > 0;
            for (int i : plan.of(BodyPlan.Role.ARM)) {
                boolean right = plan.limb(i).side() > 0;
                if (right == brokenRight || LimbState.stage(state, i) >= LimbState.BROKEN) continue;
                float w = Mth.clamp(Math.min(c / 4, (CLUTCH - c) / 6), 0, 1);
                w = w * w * (3 - 2 * w);
                ModelPart arm = right ? m.rightArm : m.leftArm;
                arm.xRot = Mth.lerp(w, arm.xRot, -0.95f);
                arm.yRot = Mth.lerp(w, arm.yRot, right ? -0.75f : 0.75f);
                arm.zRot = Mth.lerp(w, arm.zRot, 0);
            }
        }
    }

    /** Ticks the other hand holds a just-broken arm. */
    static final float CLUTCH = 22;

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
            // (Slid back so it lies centred on where it stands, inside its lowered box.)
            p.z = y * s + z * c + 12 * k;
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
        if (l == null || l.plan() == null || (l.state() == 0 && !GoreFlinch.active(e, l) && !GoreCorpses.dying(e))) return;
        poseParts(model, e, l, partial);
        float age = e.tickCount + partial;
        if (l.state() != 0) {
            GaitPick gait = GaitPick.of(l.plan(), l.state());
            float k = weight(l, e, age);
            if (gait == GaitPick.CRAWL || gait == GaitPick.FALLEN) k = trip(l, age, k);
            lean(pose, l.plan(), l.state(), gait, k, e.walkAnimation.position(partial) * 0.6662f,
                    Math.min(1, e.walkAnimation.speed(partial)), age);
        }
        GoreFlinch.figure(pose, e, l, partial);
    }

    /** Models posed this frame (cleared by GoreBodies at each creature): each is posed once, whichever hook gets there first. */
    static final java.util.Set<EntityModel<?>> POSED_NOW = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * Wounded legs, arms and head of any (non-humanoid) model take over from its own animation: the body's model, and
     * any copy of it a layer draws (wool, horse armour, a saddle), so the copy never parts company with the body.
     */
    static void poseParts(EntityModel<?> model, LivingEntity e, Limbs l, float partial) {
        if (!POSED_NOW.add(model)) return;
        if (l.state() != 0) poseWounds(model, e, l, partial);
        GoreFlinch.parts(model, e, l, partial);
        GoreCorpses.limpAny(model, e, l);
    }

    private static void poseWounds(EntityModel<?> model, LivingEntity e, Limbs l, float partial) {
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
        float[] sw = GoreDangle.step(e, age, partial, phase, amount);
        float gain = Mth.lerp(k, 1, stride(plan, state));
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
            float dx = sw[i * 4], dz = sw[i * 4 + 2];
            if (many) {
                // A spider's legs reach out sideways: a broken one curls under and drags, swinging with the body; a lost one is a stub.
                if (stage == LimbState.BROKEN) {
                    leg.yRot = Mth.lerp(k, leg.yRot, rest.yRot + 0.6f * dx);
                    leg.zRot = Mth.lerp(k, leg.zRot, rest.zRot * 1.6f + 0.4f * dz);
                } else if (stage == LimbState.GONE) {
                    leg.yRot = Mth.lerp(k, leg.yRot, rest.yRot + 0.3f * dx);
                    leg.zRot = Mth.lerp(k, leg.zRot, rest.zRot);
                } else {
                    // Working legs step wider to make up for the lost ones.
                    leg.yRot = rest.yRot + (leg.yRot - rest.yRot) * gain * (stage == LimbState.HURT ? 0.5f : 1);
                    leg.zRot = rest.zRot + (leg.zRot - rest.zRot) * gain;
                }
                continue;
            }
            switch (stage) {
                case LimbState.HURT -> leg.xRot = rest.xRot + (leg.xRot - rest.xRot) * gain * (1 - 0.5f * k);
                case LimbState.BROKEN -> {
                    // Folded under when it's down, else dragging behind (a front leg dragged back, a hind one out behind), swinging loose.
                    float to = down ? rest.xRot + (front ? -1.2f : 1.2f) : rest.xRot + (front ? 0.45f : 0.7f) + 0.6f * dx;
                    leg.xRot = Mth.lerp(k, leg.xRot, to);
                    leg.zRot = Mth.lerp(k, leg.zRot, rest.zRot + 0.4f * dz);
                }
                case LimbState.GONE -> leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + (front ? -0.35f : 0.35f) + 0.5f * dx);
                default -> {
                    if (gait == GaitPick.SCOOT) {
                        // The pair it has pushes together, harder.
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + 1.1f * Mth.sin(phase) * amount);
                    } else if (gait == GaitPick.ON_SIDE) {
                        // Lying on its side: the free legs paddle slowly in the air.
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + 0.6f * Mth.sin(age * 0.25f + n * 1.7f));
                    } else if (down) {
                        leg.xRot = Mth.lerp(k, leg.xRot, rest.xRot + (front ? -1.2f : 1.2f));
                    } else {
                        // Full strides, just slower (the creature's own swing, scaled back up).
                        leg.xRot = Mth.clamp(rest.xRot + (leg.xRot - rest.xRot) * gain, rest.xRot - 1.3f, rest.xRot + 1.3f);
                    }
                }
            }
        }
        for (int i : plan.of(BodyPlan.Role.ARM)) {
            if (match[i] < 0) continue;
            ModelPart arm = ma.parts.get(match[i]);
            PartPose rest = arm.getInitialPose();
            int stage = LimbState.stage(state, i);
            if (stage == LimbState.BROKEN) {
                arm.xRot = Mth.lerp(k, arm.xRot, rest.xRot + sw[i * 4]);
                arm.zRot = Mth.lerp(k, arm.zRot, rest.zRot - sw[i * 4 + 2]);
            } else if (stage == LimbState.GONE) {
                arm.xRot = Mth.lerp(k, arm.xRot, rest.xRot + 0.6f * sw[i * 4]);
            }
        }
        for (int i : plan.of(BodyPlan.Role.HEAD)) {
            if (match[i] < 0 || LimbState.stage(state, i) != LimbState.BROKEN) continue;
            ModelPart head = GoreBodies.headPivot(ma, match[i]);
            // Lolling: set, never added to (a model's animation may not reset its roll); it swings with the body.
            head.zRot = k * (0.2f * Mth.sin(age * 0.05f) + 0.6f * sw[i * 4 + 2]);
            head.xRot += k * (0.35f + 0.4f * sw[i * 4]);
        }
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
