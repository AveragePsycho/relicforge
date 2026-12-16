package com.jams.relicforge.client.shape;

import com.jams.relicforge.core.shape.GraftMotion;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/**
 * One player's grafted limbs in motion (rf147): a spring per limb chasing {@link GraftMotion}'s pose for how they move,
 * each arms shape's own strike started when they swing, a landing that flings the arms and squats the legs, and the
 * whole body leaning into a run, banking into turns and squashing as it lands. Ticked by {@link ClientShapes}, read by
 * {@link GraftDraw} and the body's lean in {@link ClientShapes#onRenderPlayerLean}.
 */
final class ShapeRig {
    final GraftMotion.Spring armL = new GraftMotion.Spring(), armR = new GraftMotion.Spring();
    final GraftMotion.Spring legL = new GraftMotion.Spring(), legR = new GraftMotion.Spring();
    /** The strike under way: its start (ticks), which arm, which shape; -1 for none. */
    private int strikeStart = -1;
    private boolean strikeLeft;
    @Nullable private Shape strikeShape;
    private boolean wasSwinging;
    private int lastSwingTime;
    private boolean wasGround = true;
    private double lastVy, lastYaw = Double.NaN;
    /** How hard the body is squashed by a landing (0..1), and its lean forward and bank (degrees), now and last tick. */
    float squash, squashO, lean, leanO, bank, bankO;
    private int age;
    /** Whether the arms or legs keep the vanilla pose this tick: holding something up, swimming, gliding, riding, asleep. */
    boolean vanillaArms, vanillaLegs;

    void tick(Player p, @Nullable Shape arms, @Nullable Shape legs, boolean blocking) {
        age = p.tickCount;
        boolean odd = p.isVisuallySwimming() || p.isFallFlying() || p.isSleeping() || p.isAutoSpinAttack();
        vanillaArms = odd || (p.isUsingItem() && !blocking);
        vanillaLegs = odd || p.isPassenger();
        double vy = p.getY() - p.yo;
        boolean ground = p.onGround();
        double yaw = p.yBodyRot;
        double yawRate = Double.isNaN(lastYaw) ? 0 : Mth.wrapDegrees(yaw - lastYaw);
        lastYaw = yaw;
        boolean airborne = !ground && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying && !p.onClimbable();
        GraftMotion.Input in = new GraftMotion.Input(p.walkAnimation.position(), Math.min(1, p.walkAnimation.speed()), p.isSprinting(),
                airborne, vy, p.isCrouching(), blocking, yawRate, p.tickCount);

        // A swing starts that shape's own strike, on the arm that swung.
        boolean swinging = p.swinging;
        if (swinging && (!wasSwinging || p.swingTime < lastSwingTime) && arms != null) {
            strikeStart = p.tickCount;
            strikeShape = arms;
            HumanoidArm side = p.swingingArm == InteractionHand.MAIN_HAND ? p.getMainArm() : p.getMainArm().getOpposite();
            strikeLeft = side == HumanoidArm.LEFT;
        }
        wasSwinging = swinging;
        lastSwingTime = p.swingTime;
        double t = strikeT(0);
        if (t > 1 || arms == null) strikeStart = -1;

        double[] w = GraftMotion.spring(arms);
        // Mid-strike the striking arm is driven harder, so a light arm snaps and a heavy one still arrives late.
        double[] ws = t >= 0 ? new double[]{w[0] * 1.35, w[1]} : w;
        armL.step(GraftMotion.arm(arms, true, strikeLeft, t, in), strikeLeft ? ws : w);
        armR.step(GraftMotion.arm(arms, false, !strikeLeft, t, in), strikeLeft ? w : ws);
        double[] lw = GraftMotion.spring(legs);
        legL.step(GraftMotion.leg(legs, true, in), lw);
        legR.step(GraftMotion.leg(legs, false, in), lw);

        // A landing: arms flung on down past where they were going, legs and body squat, harder from higher.
        if (ground && !wasGround && lastVy < -ShapeRules.LAND_MIN_SPEED) {
            float hard = (float) Math.min(1, -lastVy / ShapeRules.LAND_FULL_SPEED);
            GraftMotion.Limb fling = new GraftMotion.Limb(22 * hard, -10 * hard, 0, -16 * hard);
            armL.kick(fling);
            armR.kick(fling);
            GraftMotion.Limb squat = new GraftMotion.Limb(-14 * hard, 0, 0, 46 * hard);
            legL.kick(squat);
            legR.kick(squat);
            squash = Math.max(squash, hard);
            ShapeFx.landed(p, hard, legs);
        }
        wasGround = ground;
        lastVy = vy;

        squashO = squash;
        squash *= 0.72f;
        if (squash < 0.01f) squash = 0;
        leanO = lean;
        bankO = bank;
        float wantLean = 0;
        if (p.isSprinting() && ground) wantLean = (float) ShapeRules.SPRINT_LEAN;
        // Into the blow: a heavy strike pitches the whole body forward as it lands.
        if (t >= 0) wantLean += (float) (ShapeRules.STRIKE_LEAN * strikeWeight(strikeShape) * Math.max(0, Math.sin(Math.PI * Math.min(1, t * 1.6))));
        lean += (wantLean - lean) * 0.22f;
        float wantBank = in.amount() > 0.2 && ground ? (float) Mth.clamp(yawRate * 0.9, -ShapeRules.BANK_MAX, ShapeRules.BANK_MAX) : 0;
        bank += (wantBank - bank) * 0.2f;
    }

    /** A blow landed: the striking arm recoils, harder for heavier arms. */
    void recoil(float size) {
        GraftMotion.Limb back = new GraftMotion.Limb(16 * size, 0, -6 * size, 10 * size);
        (strikeLeft ? armL : armR).kick(back);
        squash = Math.max(squash, 0.25f * size);
    }

    /** How far through its strike the arm is at {@code partial}, 0..1; -1 for none. */
    double strikeT(float partial) {
        if (strikeStart < 0 || strikeShape == null) return -1;
        return (age - strikeStart + partial) / (double) GraftMotion.strikeTicks(strikeShape);
    }

    GraftMotion.Limb arm(boolean left, float partial) {
        return (left ? armL : armR).at(partial);
    }

    GraftMotion.Limb leg(boolean left, float partial) {
        return (left ? legL : legR).at(partial);
    }

    /** How fast an arm is swinging up and down, degrees a tick: what its whip's links and tendrils trail by. */
    double armSpeed(boolean left) {
        return (left ? armL : armR).speed(0);
    }

    private static double strikeWeight(@Nullable Shape s) {
        if (s == null) return 0.5;
        return switch (s) {
            case HAMMERFIST, CLUB_FISTS -> 1;
            case BLADE, MUSCLEMASS -> 0.6;
            case CLAWS -> 0.45;
            default -> 0.4;
        };
    }
}
