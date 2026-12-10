package com.jams.relicforge.client.gun;

import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.core.assembly.Hands;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/**
 * Assemblies step 4c: how a gun sits in the hands, from the parts it's built of (design doc, "Held"). A Compact frame
 * with no stock is held out in one hand; a stocked gun is shouldered with the other hand forward on it; a Heavy frame is
 * carried low at the hip on its grips. In first person, aiming brings the sight's line to the middle of the screen; a
 * shot throws it back and up, a reload dips it.
 */
public final class GunPoses {
    private GunPoses() {}

    /** Both arms up along the look, the off hand forward on the gun. */
    static final HumanoidModel.ArmPose SHOULDER = HumanoidModel.ArmPose.create("RELICFORGE_GUN_SHOULDER", true, (model, entity, arm) -> {
        boolean right = arm == HumanoidArm.RIGHT;
        var main = right ? model.rightArm : model.leftArm;
        var off = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        main.yRot = -0.1f * side + model.head.yRot;
        main.xRot = -Mth.HALF_PI + model.head.xRot;
        off.yRot = 0.55f * side + model.head.yRot;
        off.xRot = -Mth.HALF_PI + model.head.xRot - 0.05f;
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
        off.xRot = -1.05f + model.head.xRot * 0.35f;
        off.yRot = 0.6f * side + model.head.yRot * 0.5f;
    });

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

    /** Where the held gun's grip goes in first person: at the hip, or with its sight on the middle of the screen. */
    static void place(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, GunModels.GunModel g, float pt, float equip) {
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float a = GunClient.aim(pt);
        // at the hip
        double hx = side * (g.hands == Hands.ONE ? 0.46 : g.hands == Hands.HIP ? 0.30 : 0.36);
        double hy = g.hands == Hands.HIP ? -0.56 : g.hands == Hands.ONE ? -0.42 : -0.38;
        double hz = g.hands == Hands.HIP ? -0.58 : -0.66;
        // sighted: the eye line at the middle, the grip a little ahead of the eye
        double ay = -(g.eye[1] - g.hold[1]) * g.scale();
        double az = -0.42 - Math.max(0, (g.hold[0] - g.eye[0])) * g.scale() * 0.5;
        if (g.hands == Hands.HIP) a *= 0.35; // a heavy frame is never brought to the eye, only raised a little
        double x = Mth.lerp(a, hx, 0), y = Mth.lerp(a, hy, ay) - equip * 0.6, z = Mth.lerp(a, hz, az);
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        // a shot: back and up, settling over a few ticks
        double since = GunClient.since(player.getId(), 0, now) + pt;
        float kick = (float) Math.exp(-since / 2.2) * (since < 12 ? 1 : 0);
        double weight = g.hands == Hands.HIP ? 1.4 : g.hands == Hands.ONE ? 0.8 : 1.0;
        z += 0.08 * kick * weight;
        // a rack: a quick twist
        double racked = GunClient.since(player.getId(), 1, now) + pt;
        float twist = racked < 10 ? (float) Math.sin(racked / 10 * Math.PI) : 0;
        // a reload: dipped and turned while the hands work
        GunState s = com.jams.relicforge.gun.GunService.state(stack);
        float dip = 0;
        if (s.reloadAt > 0 && mc.level != null) {
            double left = s.reloadAt - (now + pt);
            double started = GunClient.since(player.getId(), 2, now) + pt;
            dip = (float) Math.max(0, Math.min(1, Math.min(started / 5, left / 5)));
        }
        ps.translate(x, y, z);
        ps.mulPose(Axis.XP.rotationDegrees(6 * kick * (float) weight - 28 * dip));
        ps.mulPose(Axis.ZP.rotationDegrees(side * (14 * dip + 12 * twist)));
        ps.mulPose(Axis.YP.rotationDegrees(side * 6 * twist));
    }
}
