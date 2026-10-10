package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Defence;
import com.jams.relicforge.entity.BlightShard;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A mortar's shard (rf214) on its arc, and the tell: a ring of light on the ground where it will land the whole flight
 * long, brightening, with a second ring closing in on it as the shard comes down.
 */
public class ShardRenderer extends EntityRenderer<BlightShard> {
    public ShardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightShard e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public boolean shouldRender(BlightShard e, Frustum frustum, double x, double y, double z) {
        return true; // the ring is far from the shard
    }

    @Override
    public void render(BlightShard e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        double t = e.flight(partial);
        Vec3 origin = e.getPosition(partial), at = e.at(t), to = e.to();
        int c = e.colour();
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        pose.pushPose();
        pose.translate(at.x - origin.x, at.y - origin.y, at.z - origin.z);
        TenderRenderer.boxes(pose, buffers, Defence.shard((e.tickCount + partial) * 0.5), c, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        var lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        Vector3f mid = new Vector3f((float) (to.x - origin.x), (float) (to.y - origin.y) + 0.06f, (float) (to.z - origin.z));
        float k = (float) (0.35 + 0.65 * t);
        circle(pose, lit, mid, (float) Defence.MORTAR_RING, 0.07f, r * k, g * k, b * k);
        circle(pose, lit, mid, (float) (Defence.MORTAR_RING * (1 - t)) + 0.15f, 0.04f, r * k, g * k, b * k);
    }

    private static void circle(PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer vc, Vector3f mid, float radius, float w, float r, float g, float b) {
        int n = 24;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            BlightDraw.thread(pose, vc, new Vector3f(mid).add((float) Math.cos(a0) * radius, 0, (float) Math.sin(a0) * radius),
                    new Vector3f(mid).add((float) Math.cos(a1) * radius, 0, (float) Math.sin(a1) * radius), w, r, g, b, TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        }
    }
}
