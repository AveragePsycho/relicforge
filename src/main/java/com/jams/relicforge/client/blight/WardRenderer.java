package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightWardBlockEntity;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

/**
 * The Ward made visible (rf214): from each pylon's core a beam to the next while both stand, a bright thread in a
 * sheath of the Hive's light swelling on the beat. The shield membrane stands under it (BlightShieldBlock).
 */
public class WardRenderer implements BlockEntityRenderer<BlightWardBlockEntity> {
    public WardRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlightWardBlockEntity ward, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos next = ward.next();
        if (next == null) return;
        int c = BlightBlocks.colour(ward.getBlockState());
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        float beat = (float) BlightClock.beat(partial);
        BlockPos d = next.subtract(ward.getBlockPos());
        Vector3f from = new Vector3f(0.5f, 0.5f, 0.5f), to = new Vector3f(d.getX() + 0.5f, d.getY() + 0.5f, d.getZ() + 0.5f);
        BlightDraw.thread(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), from, to, 0.07f + 0.03f * beat,
                Math.min(1, r * 0.4f + 0.6f), Math.min(1, g * 0.4f + 0.6f), Math.min(1, b * 0.4f + 0.6f), TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        // The sheath: see-through, wider on the swell.
        pose.pushPose();
        var vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(RelicRenderTypes.WHITE));
        Vector3f dir = new Vector3f(to).sub(from);
        float len = dir.length();
        pose.translate(from.x, from.y, from.z);
        pose.mulPose(new org.joml.Quaternionf().rotationTo(new Vector3f(0, 1, 0), dir.div(len)));
        pose.translate(0, len / 2, 0);
        float w = 0.24f + 0.12f * beat;
        pose.scale(w, len, w);
        BlightDraw.cube(pose, vc, r, g, b, 0.25f + 0.25f * beat, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(BlightWardBlockEntity ward) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
