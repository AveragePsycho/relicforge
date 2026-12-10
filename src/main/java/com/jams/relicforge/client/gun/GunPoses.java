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

    /** Both arms up along the look, the off hand reaching forward to the gun's foregrip. */
    static final HumanoidModel.ArmPose SHOULDER = HumanoidModel.ArmPose.create("RELICFORGE_GUN_SHOULDER", true, (model, entity, arm) -> {
        boolean right = arm == HumanoidArm.RIGHT;
        var main = right ? model.rightArm : model.leftArm;
        var off = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        main.yRot = -0.1f * side + model.head.yRot;
        main.xRot = -Mth.HALF_PI + model.head.xRot;
        // the off hand crosses to the gun's line: farther along the gun, the less it has to turn in
        float reach = reach(entity);
        off.yRot = (float) Math.atan2(0.62, 0.62 + reach) * side + model.head.yRot;
        off.xRot = -Mth.HALF_PI + model.head.xRot - 0.08f;
    });

    /** One arm straight out along the look. */
    static final HumanoidModel.ArmPose OUT = HumanoidModel.ArmPose.create("RELICFORGE_GUN_OUT", false, (model, entity, arm) -> {
        var main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        main.yRot = model.head.yRot;
        main.xRot = -Mth.HALF_PI + model.head.xRot;
    });

    /** Both arms low and forward, the gun at the hip, following the look only a little. */
    static final HumanoidModel.ArmPose HIP = HumanoidModel.ArmPose.create("RELICFORGE_GUN_HIP", true, (model, entity, arm) -> {
        boolean right = arm == HumanoidArm.RIGHT;
        var main = right ? model.rightArm : model.leftArm;
        var off = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        main.xRot = -0.75f + model.head.xRot * 0.35f;
        main.yRot = 0.1f * side + model.head.yRot * 0.5f;
        float reach = reach(entity);
        off.xRot = -1.0f - Math.min(0.4f, reach * 0.4f) + model.head.xRot * 0.35f;
        off.yRot = (float) Math.atan2(0.62, 0.4 + reach) * side + model.head.yRot * 0.5f;
    });

    /** How far ahead of the grip the off hand holds, in blocks, at the worn size. */
    private static float reach(LivingEntity entity) {
        GunModels.GunModel g = GunModels.of(entity.getMainHandItem());
        return g == null ? 0.3f : (float) Math.max(0, (g.fore[0] - g.hold[0]) * g.scaleWorn());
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
        // at the hip: close and low on the hand's side, as a held gun is
        double hx = side * (g.hands == Hands.ONE ? 0.30 : g.hands == Hands.HIP ? 0.24 : 0.22);
        double hy = g.hands == Hands.HIP ? -0.40 : g.hands == Hands.ONE ? -0.28 : -0.26;
        double hz = g.hands == Hands.HIP ? -0.40 : g.hands == Hands.ONE ? -0.52 : -0.40;
        // sighted: the eye line at the middle, the sight's rear a short way ahead of the eye
        double ay = -(g.eye[1] - g.hold[1]) * s;
        double az = Math.min(-0.12, -0.2 + (g.eye[0] - g.hold[0]) * s);
        if (g.hands == Hands.HIP) a *= 0.35; // a heavy frame is never brought to the eye, only raised a little
        double x = Mth.lerp(a, hx, 0), y = Mth.lerp(a, hy, ay) - equip * 0.6, z = Mth.lerp(a, hz, az);
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        // a shot: back and up, settling over a few ticks
        double since = GunClient.since(player.getId(), 0, now) + pt;
        float kick = (float) Math.exp(-since / 2.2) * (since < 12 ? 1 : 0);
        double weight = g.hands == Hands.HIP ? 1.4 : g.hands == Hands.ONE ? 0.8 : 1.0;
        z += 0.07 * kick * weight * (1 - 0.5 * a);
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
        ps.translate(x, y, z);
        // at the hip the muzzle toes in a little toward the crosshair
        ps.mulPose(Axis.YP.rotationDegrees(side * 4 * (1 - a)));
        ps.mulPose(Axis.XP.rotationDegrees(7 * kick * (float) weight - 28 * dip));
        ps.mulPose(Axis.ZP.rotationDegrees(side * (14 * dip + 12 * twist)));
        ps.mulPose(Axis.YP.rotationDegrees(side * 6 * twist));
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
            arm(ps, buffers, light, player, arm.getOpposite(), fore, new Vector3f(-side * 0.2f, -0.85f, 0.05f), side * Mth.HALF_PI);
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
