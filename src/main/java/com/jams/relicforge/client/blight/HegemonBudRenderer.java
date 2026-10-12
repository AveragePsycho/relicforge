package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.entity.HegemonBud;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A Recursion's bud out on its own (rf263): its subtree of its Hegemon's body, turning as it flies. */
public class HegemonBudRenderer extends EntityRenderer<HegemonBud> {
    public HegemonBudRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.4f;
    }

    @Override
    public void render(HegemonBud e, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        BlightHegemon h = e.hegemon();
        HegemonGenome g = h == null ? null : h.genome();
        if (g != null && e.part() >= 0 && e.part() < g.parts().size()) {
            float time = (float) (e.level().getGameTime() + pt);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot()) + time * 2));
            HegemonRenderer.bud(g, e.part(), pose, buffers, light, time, 1.6f);
            pose.popPose();
        }
        super.render(e, yaw, pt, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HegemonBud e) {
        return RelicRenderTypes.WHITE;
    }
}
