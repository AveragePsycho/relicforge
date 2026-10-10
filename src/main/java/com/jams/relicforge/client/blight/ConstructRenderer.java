package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Tender;
import com.jams.relicforge.entity.BlightConstruct;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws a construct (rf211) from {@link Tender#construct}: Lancets' plates folded into one Warden-sized body. */
public class ConstructRenderer extends EntityRenderer<BlightConstruct> {
    public ConstructRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.7f;
    }

    @Override
    public ResourceLocation getTextureLocation(BlightConstruct e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(BlightConstruct e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = e.level().getGameTime() + partial;
        double beat = BlightClock.phase(partial) - 0.18; // its seams flash on the swell, with the blocks (rf212)
        double walk = e.walkAnimation.position(partial) * 0.9;
        double attack = Math.sin(Math.PI * e.getAttackAnim(partial));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        TenderRenderer.boxes(pose, buffers, Tender.construct(e.arms(), walk, beat, attack), e.colour(), light,
                LivingEntityRenderer.getOverlayCoords(e, 0));
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }
}
