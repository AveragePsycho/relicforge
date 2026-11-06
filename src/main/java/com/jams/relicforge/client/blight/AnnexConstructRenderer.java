package com.jams.relicforge.client.blight;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.annex.ConstructPlan;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.blight.hegemon.HegemonPose.Posed;
import com.jams.relicforge.entity.AnnexConstruct;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws a Construct (part 5, step 4c) as {@link HegemonRenderer} draws a Hegemon: its grown body in the Works' chitin
 * with its light in a second pass, posed as it moves, and the vein to the part about to strike lighting up over its
 * tell.
 */
public class AnnexConstructRenderer extends EntityRenderer<AnnexConstruct> {
    public AnnexConstructRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.6f;
    }

    @Override
    public ResourceLocation getTextureLocation(AnnexConstruct e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(AnnexConstruct e, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        HegemonGenome g = e.genome();
        List<Posed> posed = e.pose(e.level().getGameTime() + pt);
        float time = (float) (e.level().getGameTime() % 72000L + pt);
        double dist = Math.sqrt(entityRenderDispatcher.distanceToSqr(e));
        int tier = dist < 20 ? HegemonRenderer.NEAR : dist < 48 ? HegemonRenderer.MID : HegemonRenderer.FAR;
        int c = g.aspect().colour;
        float[] colour = {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-e.bodyYaw(pt)));
        if (e.deathTime > 0) {
            float f = Math.min(1, (e.deathTime + pt) / 20f);
            pose.scale(1 - f * 0.9f, 1 - f * 0.9f, 1 - f * 0.9f);
        }
        HegemonRenderer.Draw chitin = new HegemonRenderer.Draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
        chitin.sym = g.symmetry();
        int stripped = e.stripped(posed.size());
        for (int i = 0; i < posed.size(); i++) if (i != stripped && !chitin.over(posed.get(i).part())) HegemonRenderer.chitin(chitin, posed.get(i));
        HegemonRenderer.Draw lit = new HegemonRenderer.Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), tier, light, overlay, time, colour);
        lit.boxes = chitin.boxes;
        lit.sym = g.symmetry();
        for (Posed p : posed) if (!lit.over(p.part())) HegemonRenderer.lit(lit, p);
        flare(lit, e, g, posed, (float) (e.level().getGameTime() + pt));
        pose.popPose();
        super.render(e, yaw, pt, pose, buffers, light);
    }

    /** A move's tell: the vein from its core out to the part brightens and thickens, and the part's end gathers light. */
    private static void flare(HegemonRenderer.Draw d, AnnexConstruct e, HegemonGenome g, List<Posed> posed, float time) {
        int focus = e.focus();
        if (focus < 0 || focus >= posed.size()) return;
        float t = time - e.focusTick();
        if (t < 0 || t > ConstructPlan.TELL + 2) return;
        float f = Math.min(1, t / ConstructPlan.TELL);
        float width = 0.06f + 0.16f * f, bright = 1.2f + 0.8f * f * (0.7f + 0.3f * Mth.sin(time * 1.3f));
        int at = focus;
        while (at >= 0) {
            int up = g.parts().get(at).parent();
            Posed p = posed.get(at);
            if (up >= 0) d.lit(HegemonRenderer.v(posed.get(up).at()), HegemonRenderer.v(p.at()), width, bright);
            if (g.parts().get(at).kind() == Kind.CORE && at != focus) break;
            at = up;
        }
        Posed p = posed.get(focus);
        d.lit(HegemonRenderer.v(p.at()), HegemonRenderer.v(p.end()), width, bright);
        Vector3f end = HegemonRenderer.v(p.end());
        d.pose.pushPose();
        d.pose.translate(end.x, end.y, end.z);
        float s = 0.15f + 0.5f * f;
        d.pose.scale(s, s, s);
        BlightDraw.cube(d.pose, d.vc, Mth.lerp(0.5f, d.c[0], 1), Mth.lerp(0.5f, d.c[1], 1), Mth.lerp(0.5f, d.c[2], 1), 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
        d.pose.popPose();
    }
}
