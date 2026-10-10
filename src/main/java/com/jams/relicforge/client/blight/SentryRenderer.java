package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Defence;
import com.jams.relicforge.entity.BlightSentry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A sentry (rf214; {@link Defence#sentry}): its core on the beat, its outer ring turning, the inner tilting to what it watches. */
public class SentryRenderer extends EntityRenderer<BlightSentry> {
    public SentryRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.15f;
    }

    @Override
    public ResourceLocation getTextureLocation(BlightSentry e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(BlightSentry e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = e.tickCount + partial;
        float look = Mth.lerp(partial, e.lookO, e.look);
        pose.pushPose();
        pose.translate(0, e.getBbHeight() / 2 + Math.sin(time * 0.15) * 0.04, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        TenderRenderer.boxes(pose, buffers, Defence.sentry(time * 0.12, look, BlightClock.phase(partial) - 0.18), e.colour(), light,
                LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
