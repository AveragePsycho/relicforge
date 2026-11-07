package com.jams.relicforge.client.conserve;

import com.jams.relicforge.rune.conserve.PreservedGhostBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * A protected block's ghost (Vault dungeons step 2): the block it was, drawn pale and see-through, breathing a little,
 * a hair smaller than a block so it never fights its neighbours' faces.
 */
public final class PreservedGhostRenderer implements BlockEntityRenderer<PreservedGhostBlockEntity> {
    public PreservedGhostRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(PreservedGhostBlockEntity g, float pt, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        BlockState was = g.original();
        if (was.getRenderShape() != RenderShape.MODEL || g.getLevel() == null) return;
        float t = (g.getLevel().getGameTime() + pt) * 0.15f;
        float alpha = 0.28f + 0.08f * (float) Math.sin(t + g.getBlockPos().asLong() % 7);
        stack.pushPose();
        stack.translate(0.5, 0.5, 0.5);
        stack.scale(0.985f, 0.985f, 0.985f);
        stack.translate(-0.5, -0.5, -0.5);
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(was);
        VertexConsumer under = buffers.getBuffer(RenderType.translucent());
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(stack.last(), new Faded(under, alpha), was, model,
                0.82f, 0.9f, 1.0f, light | 0xF0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.translucent());
        stack.popPose();
    }

    /** Passes vertices through with their alpha scaled down. */
    private record Faded(VertexConsumer to, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            to.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            to.color(r, g, b, Math.round(a * alpha));
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            to.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            to.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            to.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            to.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            to.endVertex();
        }

        @Override
        public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            to.vertex(x, y, z, r, g, b, a * alpha, u, v, overlay, light, nx, ny, nz);
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            to.defaultColor(r, g, b, Math.round(a * alpha));
        }

        @Override
        public void unsetDefaultColor() {
            to.unsetDefaultColor();
        }
    }
}
