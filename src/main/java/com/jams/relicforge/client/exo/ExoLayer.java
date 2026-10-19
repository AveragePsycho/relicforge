package com.jams.relicforge.client.exo;

import com.jams.relicforge.core.exo.ExoMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** A player's Exosuit, drawn as a layer so every box rides its model part's pose this frame. */
public class ExoLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public ExoLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                       float limbSwingAmount, float partial, float age, float netHeadYaw, float headPitch) {
        ClientExo.Suit s = ClientExo.suit(player.getId());
        if (s == null || player.isInvisible()) return;
        PlayerModel<AbstractClientPlayer> m = getParentModel();
        for (ExoMesh.Part part : ExoMesh.Part.values()) {
            ModelPart mp = switch (part) {
                case BODY -> m.body;
                case ARM_R -> m.rightArm;
                case ARM_L -> m.leftArm;
                case LEG_R -> m.rightLeg;
                case LEG_L -> m.leftLeg;
            };
            if (!mp.visible) continue;
            pose.pushPose();
            mp.translateAndRotate(pose);
            ExoDraw.part(pose, buffers, light, s, part, age);
            pose.popPose();
        }
    }
}
