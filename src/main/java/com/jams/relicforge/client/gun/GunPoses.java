package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Hands;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Assemblies step 4c, reworked after Jams's first playtest (2026-12-10): how a gun sits in the hands, from the parts
 * it's built of. A Compact frame with no stock is held out in one hand; a stocked gun is shouldered with the off hand on
 * its foregrip or handguard; a Heavy frame is carried low at the hip. In first person both arms are drawn on the gun (the
 * grip hand on the grip, the off hand on {@link GunModels.GunModel#fore}), it sits close and large as a held gun does,
 * aiming brings the sight's line to the middle of the screen, a shot throws it back and up, and a reload dips it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GunPoses {
    private GunPoses() {}

    // --- third person ----------------------------------------------------------------------------------

    /**
     * Shouldered (Jams's 2026-12-10 third-person shots): the grip arm turned in across the chest as a rifle is held, the gun
     * turned back to point along the look, and the off arm laid along the line to the foregrip (or as near it as an arm of
     * fixed length can come).
     */
    static final HumanoidModel.ArmPose SHOULDER = HumanoidModel.ArmPose.create("RELICFORGE_GUN_SHOULDER", true, (model, entity, arm) -> {
        float pitch = model.head.xRot, yaw = model.head.yRot;
        hold(model, entity, arm, -Mth.HALF_PI + pitch + 0.05f, yaw, 0.35f, pitch, yaw);
    });

    /** One arm straight out along the look. */
    static final HumanoidModel.ArmPose OUT = HumanoidModel.ArmPose.create("RELICFORGE_GUN_OUT", false, (model, entity, arm) -> {
        var main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        main.yRot = model.head.yRot;
        main.xRot = -Mth.HALF_PI + model.head.xRot - (model.crouching ? 0.4f : 0);
        HELD = null;
    });

    /** Both arms low and forward, the gun at the hip pointing ahead, following the look only a little. */
    static final HumanoidModel.ArmPose HIP = HumanoidModel.ArmPose.create("RELICFORGE_GUN_HIP", true, (model, entity, arm) -> {
        float pitch = model.head.xRot, yaw = model.head.yRot;
        hold(model, entity, arm, -0.75f + pitch * 0.35f, yaw * 0.5f, 0.15f, pitch * 0.35f, yaw * 0.6f);
    });

    /**
     * The turn (item space) the held gun needs to point along the aim rather than along the grip arm, for the entity the
     * arm pose was just worked out for; taken once by {@link GunModels.GunModel}'s third-person transform.
     */
    @org.jetbrains.annotations.Nullable
    private static Quaternionf HELD;

    @org.jetbrains.annotations.Nullable
    static Quaternionf takeHeld() {
        Quaternionf q = HELD;
        HELD = null;
        return q;
    }

    /** item space to arm space, as ItemInHandLayer turns a held item */
    private static final Quaternionf IN_HAND = new Quaternionf().rotationX(-Mth.HALF_PI).rotateY(Mth.PI);

    private static void hold(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm, float mainX, float mainY, float inward,
                             float aimPitch, float aimYaw) {
        boolean right = arm == HumanoidArm.RIGHT;
        var main = right ? model.rightArm : model.leftArm;
        var off = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        float crouch = model.crouching ? 0.4f : 0; // setupAnim adds this to both arms after the pose
        main.xRot = mainX - crouch;
        main.yRot = mainY - inward * side;
        main.zRot = 0;
        // where the gun should point (model space: y down, -z ahead)
        Vector3f aim = new Vector3f(-Mth.cos(aimPitch) * Mth.sin(aimYaw), Mth.sin(aimPitch), -Mth.cos(aimPitch) * Mth.cos(aimYaw));
        Quaternionf arm3 = new Quaternionf().rotationZYX(0, main.yRot, main.xRot + crouch);
        Vector3f along = arm3.transform(new Vector3f(0, 1, 0));
        Quaternionf turn = new Quaternionf().rotationTo(along, aim);
        Quaternionf rc = new Quaternionf(arm3).mul(IN_HAND);
        HELD = new Quaternionf(rc).conjugate().mul(turn).mul(rc);
        // the off hand: along the gun from the grip to the foregrip, as far as the arm reaches
        GunModels.GunModel g = GunModels.of(entity.getMainHandItem());
        if (g == null) return;
        double s = g.scaleWorn() * 16; // model pixels per gun pixel
        Vector3f grip = arm3.transform(new Vector3f(-side, 10, -2)).add(-5 * side, 2, 0);
        Vector3f up = new Quaternionf(turn).mul(rc).transform(new Vector3f(0, 1, 0));
        float u = (float) ((g.fore[1] - g.hold[1]) * s);
        float tMax = (float) Math.max(2, (g.fore[0] - g.hold[0]) * s);
        Vector3f shoulder = new Vector3f(5 * side, 2, 0);
        float reach = 10.5f, t = -1;
        for (float k = tMax; k >= 2; k -= 0.5f) {
            Vector3f f = new Vector3f(aim).mul(k).add(grip).add(new Vector3f(up).mul(u));
            if (f.distance(shoulder) <= reach) {
                t = k;
                break;
            }
        }
        if (t < 0) {
            Vector3f rel = new Vector3f(shoulder).sub(grip).sub(new Vector3f(up).mul(u));
            t = Mth.clamp(rel.dot(aim), 2, tMax);
        }
        Vector3f d = new Vector3f(aim).mul(t).add(grip).add(new Vector3f(up).mul(u)).sub(shoulder).normalize();
        off.xRot = (float) -Math.acos(Mth.clamp(d.y, -1, 1)) - crouch;
        off.yRot = (float) Math.atan2(-d.x, -d.z);
        off.zRot = 0;
    }

    public static IClientItemExtensions extensions() {
        return new IClientItemExtensions() {
            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                GunModels.GunModel g = GunModels.of(stack);
                if (g == null || hand != InteractionHand.MAIN_HAND) return null;
                return g.hands == Hands.HIP ? HIP : g.hands == Hands.ONE ? OUT : SHOULDER;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, float pt,
                                                   float equip, float swing) {
                GunModels.GunModel g = GunModels.of(stack);
                if (g == null) return false;
                place(ps, player, arm, stack, g, pt, equip);
                return true;
            }
        };
    }

    // --- first person ----------------------------------------------------------------------------------

    /** Where the held gun's grip goes in first person: close at the hip, or with its sight on the middle of the screen. */
    static void place(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, GunModels.GunModel g, float pt, float equip) {
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float a = GunClient.aim(pt);
        double s = g.scale();
        // at the hip: low on the hand's side and out ahead, so the gun reads without walling off the view
        double hx = side * (g.hands == Hands.ONE ? 0.30 : g.hands == Hands.HIP ? 0.28 : 0.26);
        double hy = g.hands == Hands.HIP ? -0.36 : g.hands == Hands.ONE ? -0.28 : -0.27;
        double hz = g.hands == Hands.HIP ? -0.55 : g.hands == Hands.ONE ? -0.62 : -0.55;
        // sighted: the eye a short way behind the rear sight (a scope closer, a reflex lens farther), the gun turned on
        // the eye so the front post's top sits on the eye line
        double relief = g.scoped() ? 0.22 : g.optic.equals("reflex") ? 0.38 : 0.30;
        float fix = g.post == null ? 0 : (float) -Math.atan2(g.post[1] - g.eye[1], g.post[0] - g.eye[0]);
        if (g.hands == Hands.HIP) a *= 0.35; // a heavy frame is never brought to the eye, only raised a little
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        // a shot: back and up, settling over a few ticks
        double since = GunClient.since(player.getId(), 0, now) + pt;
        float kick = (float) Math.exp(-since / 2.2) * (since < 12 ? 1 : 0);
        double weight = g.hands == Hands.HIP ? 1.4 : g.hands == Hands.ONE ? 0.8 : 1.0;
        double kickBack = 0.07 * kick * weight * (1 - 0.5 * a);
        // a rack: a quick twist
        double racked = GunClient.since(player.getId(), 1, now) + pt;
        float twist = racked < 10 ? (float) Math.sin(racked / 10 * Math.PI) : 0;
        // a reload: dipped and turned while the hands work
        GunState st = com.jams.relicforge.gun.GunService.state(stack);
        float dip = 0;
        if (st.reloadAt > 0 && mc.level != null) {
            double left = st.reloadAt - (now + pt);
            double started = GunClient.since(player.getId(), 2, now) + pt;
            dip = (float) Math.max(0, Math.min(1, Math.min(started / 5, left / 5)));
        }
        ps.translate(Mth.lerp(a, hx, 0), Mth.lerp(a, hy, 0) - equip * 0.6, Mth.lerp(a, hz, -relief) + kickBack);
        ps.mulPose(Axis.XP.rotation(fix * a));
        ps.translate(0, -(g.eye[1] - g.hold[1]) * s * a, (g.eye[0] - g.hold[0]) * s * a);
        // at the hip the muzzle toes in a little toward the crosshair
        ps.mulPose(Axis.YP.rotationDegrees(side * 4 * (1 - a)));
        ps.mulPose(Axis.XP.rotationDegrees(7 * kick * (float) weight - 28 * dip));
        ps.mulPose(Axis.ZP.rotationDegrees(side * (14 * dip + 12 * twist)));
        ps.mulPose(Axis.YP.rotationDegrees(side * 6 * twist));
    }

    /** Whether the view is down a scope now: a scoped, shoulderable gun brought nearly all the way up. */
    static boolean looksThrough(GunModels.GunModel g, float pt) {
        return g != null && g.scoped() && g.hands != Hands.HIP && GunClient.aim(pt) > 0.85f;
    }

    /** Where the muzzle was drawn last frame, in camera space (x right, y up, -z ahead), or null. */
    static Vector3f muzzleSeen;
    static long muzzleAt;

    /**
     * Both arms on the gun in first person. Vanilla draws no arm under a held item, so the grip hand and (two-handed) the
     * off hand are drawn here from the same pose the gun is, each arm laid along the line from below the screen's edge to
     * its hold. Also notes where the muzzle is, so shots leave the barrel that's on screen.
     */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        ItemStack stack = event.getItemStack();
        GunModels.GunModel g = GunModels.of(stack);
        if (g == null) return;
        // looking through a scope: its picture takes the view (SightOverlay), the gun and hands drop out of it
        if (looksThrough(g, event.getPartialTick())) {
            event.setCanceled(true);
            return;
        }
        HumanoidArm arm = player.getMainArm();
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        PoseStack local = new PoseStack();
        place(local, player, arm, stack, g, event.getPartialTick(), event.getEquipProgress());
        Matrix4f m = local.last().pose();
        Vector3f grip = g.firstPerson(m, g.hold);
        Vector3f fore = g.firstPerson(m, g.fore);
        Vector3f muzzle = g.firstPerson(m, g.muzzle);
        PoseStack ps = event.getPoseStack();
        Vector4f seen = new Vector4f(muzzle, 1);
        ps.last().pose().transform(seen);
        muzzleSeen = new Vector3f(seen.x, seen.y, seen.z);
        muzzleAt = mc.level == null ? 0 : mc.level.getGameTime();
        if (player.isInvisible()) return;
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        arm(ps, buffers, light, player, arm, grip, new Vector3f(side * 0.55f, -0.8f, 0.15f), 0);
        if (g.hands != Hands.ONE)
            arm(ps, buffers, light, player, arm.getOpposite(), fore, new Vector3f(-side * 0.05f, -1.0f, 0.1f), side * Mth.HALF_PI);
    }

    /** One arm, its hand at {@code hand}, its length along the line from {@code shoulder}, turned {@code roll} about it. */
    private static void arm(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player, HumanoidArm side,
                            Vector3f hand, Vector3f shoulder, float roll) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer r)) return;
        boolean right = side == HumanoidArm.RIGHT;
        // the arm as PlayerRenderer draws it: pivot at the shoulder, the hand 9 pixels down its length
        Vector3f end = new Vector3f(right ? -6 / 16f : 6 / 16f, 11 / 16f, 0);
        Vector3f d = new Vector3f(hand).sub(shoulder);
        if (d.lengthSquared() < 1e-6f) return;
        d.normalize();
        Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, d.x, d.y, d.z);
        if (roll != 0) q.premul(new Quaternionf().rotationAxis(roll, d.x, d.y, d.z));
        Vector3f at = q.transform(new Vector3f(end));
        ps.pushPose();
        ps.translate(hand.x - at.x, hand.y - at.y, hand.z - at.z);
        ps.mulPose(q);
        if (right) r.renderRightHand(ps, buffers, light, player);
        else r.renderLeftHand(ps, buffers, light, player);
        ps.popPose();
    }
}
