package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.entity.BlightResin;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;

/**
 * A glob of Blight resin in flight: a tumbling black bead of crossed chitin facets, split by plates of hive light, and
 * a hex cage of light round it.
 */
public class BlightResinRenderer extends EntityRenderer<BlightResin> {
    public BlightResinRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(BlightResin e, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.tickCount + pt;
        int c = e.colour();
        float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
        pose.pushPose();
        pose.translate(0, e.getBbHeight() / 2, 0);
        pose.mulPose(new Quaternionf().rotationXYZ(t * 0.31f, t * 0.47f, t * 0.23f));
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(new Quaternionf().rotationXYZ(i * 0.8f, i * 1.1f, i * 0.5f));
            pose.scale(0.26f, 0.26f, 0.26f);
            BlightDraw.cube(pose, chitin, 0.08f, 0.07f, 0.1f, 1, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        float pulse = 0.8f + 0.2f * (float) Math.sin(t * 0.9f);
        // Seams: thin plates through the bead, poking just out of it.
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(new Quaternionf().rotationXYZ(i == 0 ? 0 : 0.9f * i, i * 0.6f, i == 2 ? 1.57f : 0.3f));
            pose.scale(0.34f, 0.035f, 0.34f);
            BlightDraw.cube(pose, lit, r * pulse, g * pulse, b * pulse, 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        // The cage: a hexagon of light bars, turning the other way.
        pose.mulPose(new Quaternionf().rotationXYZ(-t * 0.6f, 0, -t * 0.4f));
        double rad = 0.27;
        for (int i = 0; i < 6; i++) {
            double a0 = i * Math.PI / 3, a1 = (i + 1) * Math.PI / 3;
            BlightDraw.thread(pose, lit, new org.joml.Vector3f((float) (Math.cos(a0) * rad), 0, (float) (Math.sin(a0) * rad)),
                    new org.joml.Vector3f((float) (Math.cos(a1) * rad), 0, (float) (Math.sin(a1) * rad)), 0.025f, r, g, b, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(e, yaw, pt, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightResin e) {
        return RelicRenderTypes.WHITE;
    }
}
