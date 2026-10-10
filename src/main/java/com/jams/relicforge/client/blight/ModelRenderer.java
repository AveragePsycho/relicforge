package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.block.HegemonModelBlockEntity;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** The Model (rf230): its Hegemon drawn at desk size over the plinth, turning slowly, pulsing in its colour. */
public class ModelRenderer implements BlockEntityRenderer<HegemonModelBlockEntity> {
    public ModelRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(HegemonModelBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        HegemonGenome g = be.genome();
        if (g == null || be.getLevel() == null) return;
        float time = be.getLevel().getGameTime() + pt;
        pose.pushPose();
        pose.translate(0.5, 0.25, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.6f + (be.getBlockPos().asLong() % 360)));
        HegemonRenderer.model(g, pose, buffers, light, time, 0.85f);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(HegemonModelBlockEntity be) {
        return true;
    }
}
