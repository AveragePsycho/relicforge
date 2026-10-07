package com.jams.relicforge.client.shape;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;

/** A player's grafts (rf120), drawn as a layer so they ride the model parts' pose this frame ({@link GraftDraw}). */
public class GraftLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public GraftLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                       float limbSwingAmount, float partial, float age, float netHeadYaw, float headPitch) {
        ClientShapes.Entry e = ClientShapes.entry(player);
        if (e == null || player.isInvisible()) return;
        GraftDraw.draw(pose, buffers, light, getParentModel(), e, age, partial, player.getMainArm() == HumanoidArm.LEFT);
    }
}
