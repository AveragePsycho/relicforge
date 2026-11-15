package com.jams.relicforge.client.guide;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.Canvas;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * rf765: the guide's blocks drawn with their real block models ({@link Canvas#blocks}), for the Example builds page
 * (core.guide.visual.StationViewer): the same turn and tilt as its stand-in drawing, each block tinted by how lit it is.
 */
final class GuideBlocks {
    private GuideBlocks() {}

    private static final Direction[] FACING = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static boolean draw(GuiGraphics g, List<Canvas.Placed> blocks, double ox, double oy, double scale, double yaw, double tilt) {
        Minecraft mc = Minecraft.getInstance();
        var dispatcher = mc.getBlockRenderer();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        g.flush();
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(ox, oy, 150);
        ps.scale((float) scale, (float) -scale, (float) scale);
        ps.mulPose(Axis.XP.rotation((float) tilt));
        ps.mulPose(Axis.YP.rotation((float) -yaw));
        Lighting.setupFor3DItems();
        for (Canvas.Placed p : blocks) {
            BlockState state = state(p);
            if (state == null) continue;
            ps.pushPose();
            ps.translate(p.x(), p.y(), p.z());
            MultiBufferSource tinted = p.tint() == 1f ? buffers : rt -> new Tinted(buffers.getBuffer(rt), p.tint());
            dispatcher.renderSingleBlock(state, ps, tinted, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            // Plan 01: a living block's moving parts are not in its block model; draw them at rest.
            com.jams.relicforge.client.living.LivingRenderer.drawAtRest(state, ps, tinted, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ps.popPose();
        }
        buffers.endBatch();
        ps.popPose();
        return true;
    }

    private static BlockState state(Canvas.Placed p) {
        ResourceLocation id = p.block().contains(":") ? ResourceLocation.tryParse(p.block()) : RelicForge.id(p.block());
        if (id == null) return null;
        Block b = ForgeRegistries.BLOCKS.getValue(id);
        if (b == null || b == Blocks.AIR) return null;
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, FACING[p.facing() & 3]);
        if (s.hasProperty(BlockStateProperties.LIT)) s = s.setValue(BlockStateProperties.LIT, true);
        return s;
    }

    /** A vertex sink that scales every colour it's given (dimmed or lit blocks). */
    private record Tinted(VertexConsumer to, float k) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            to.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            to.color(c(r), c(g), c(b), a);
            return this;
        }

        private int c(int v) {
            return Math.min(255, Math.round(v * k));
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
        public void defaultColor(int r, int g, int b, int a) {
            to.defaultColor(r, g, b, a);
        }

        @Override
        public void unsetDefaultColor() {
            to.unsetDefaultColor();
        }
    }
}
