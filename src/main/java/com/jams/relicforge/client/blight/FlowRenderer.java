package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.works.Flow;
import com.jams.relicforge.entity.BlightFlow;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A pulse along a conduit (rf216): its collar of light where it is along the pipe, turned to the way it is heading,
 * and the block it carries (if any) turning inside it, a little bigger than the pipe so it shows.
 */
public class FlowRenderer extends EntityRenderer<BlightFlow> {
    public FlowRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightFlow e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(BlightFlow e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        double s = e.along(partial);
        Vec3 origin = e.getPosition(partial), at = e.at(s);
        pose.pushPose();
        pose.translate(at.x - origin.x, at.y - origin.y, at.z - origin.z);
        double beat = (e.level().getGameTime() % 40 + partial) / 40.0;
        TenderRenderer.boxes(pose, buffers, Flow.body(e.heading(s), beat), e.colour(), TenderRenderer.FULL, OverlayTexture.NO_OVERLAY);
        BlockState cargo = e.cargo();
        if (!cargo.isAir()) {
            float k = 0.5f;
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((e.tickCount + partial) * 6));
            pose.scale(k, k, k);
            pose.translate(-0.5, -0.5, -0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(cargo, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
    }
}
