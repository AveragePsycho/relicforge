package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.beyond.BeyondContent;
import com.jams.relicforge.archivist.beyond.ThreadTender;
import com.jams.relicforge.client.blight.BlightClock;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.beyond.TenderBody;
import com.jams.relicforge.core.blight.Aspect;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws a thread-tender from its body ({@link TenderBody}): black chitin plates and legs, its seams and knees lit in the
 * Annex's blue on the Blight's beat, its spinnerets bright while it mends. A loose one (its anchor cut) tumbles.
 */
public class ThreadTenderRenderer extends EntityRenderer<ThreadTender> {
    static final int FULL = 0xF000F0;

    public ThreadTenderRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.5f;
    }

    @Override
    public ResourceLocation getTextureLocation(ThreadTender e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(ThreadTender e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        double walked = e.walked(partial);
        double moving = Math.min(1, Math.abs(walked - e.walked(partial - 1)) * 6);
        double beat = BlightClock.beat(partial);
        List<TenderBody.Box> boxes = TenderBody.body(walked, moving, beat, e.mending() ? 1 : 0);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        if (e.loose()) {
            float t = e.tickCount + partial;
            pose.translate(0, 0.5, 0);
            pose.mulPose(Axis.XP.rotationDegrees(t * 9));
            pose.mulPose(Axis.ZP.rotationDegrees(t * 5));
            pose.translate(0, -0.5, 0);
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        int c = Aspect.ANNEX.colour;
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        if (e.loose()) r = g = b = 0.15f;
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (TenderBody.Box x : boxes) {
            if (x.mat() == TenderBody.Mat.LIT) continue;
            float k = x.mat() == TenderBody.Mat.DARK ? 0.12f : 0.22f;
            box(pose, solid, x, k * 0.95f, k * 0.85f, k * 1.25f, 1, light, overlay);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (TenderBody.Box x : boxes) {
            if (x.mat() == TenderBody.Mat.LIT) box(pose, lit, x, r, g, b, 1, FULL, overlay);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void box(PoseStack pose, VertexConsumer vc, TenderBody.Box x, float r, float g, float b, float a, int light, int overlay) {
        pose.pushPose();
        double[] c = x.c(), ax = x.ax(), ay = x.ay(), az = x.az();
        Matrix4f m = new Matrix4f(
                (float) (ax[0] * 2 * x.hx()), (float) (ax[1] * 2 * x.hx()), (float) (ax[2] * 2 * x.hx()), 0,
                (float) (ay[0] * 2 * x.hy()), (float) (ay[1] * 2 * x.hy()), (float) (ay[2] * 2 * x.hy()), 0,
                (float) (az[0] * 2 * x.hz()), (float) (az[1] * 2 * x.hz()), (float) (az[2] * 2 * x.hz()), 0,
                (float) c[0], (float) c[1], (float) c[2], 1);
        pose.last().pose().mul(m);
        pose.last().normal().mul(new Matrix3f(
                (float) ax[0], (float) ax[1], (float) ax[2],
                (float) ay[0], (float) ay[1], (float) ay[2],
                (float) az[0], (float) az[1], (float) az[2]));
        cube(pose, vc, r, g, b, a, light, overlay);
        pose.popPose();
    }

    /** A unit cube centred on the origin, in the pose's frame. */
    static void cube(PoseStack pose, VertexConsumer vc, float r, float g, float b, float a, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float h = 0.5f;
        face(vc, m, n, r, g, b, a, light, overlay, 0, -1, 0, -h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h);
        face(vc, m, n, r, g, b, a, light, overlay, 0, 1, 0, -h, h, h, h, h, h, h, h, -h, -h, h, -h);
        face(vc, m, n, r, g, b, a, light, overlay, 0, 0, -1, -h, h, -h, h, h, -h, h, -h, -h, -h, -h, -h);
        face(vc, m, n, r, g, b, a, light, overlay, 0, 0, 1, -h, -h, h, h, -h, h, h, h, h, -h, h, h);
        face(vc, m, n, r, g, b, a, light, overlay, -1, 0, 0, -h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h);
        face(vc, m, n, r, g, b, a, light, overlay, 1, 0, 0, h, h, -h, h, h, h, h, -h, h, h, -h, -h);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, float r, float g, float b, float a, int light, int overlay,
                             float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, a).uv(uv[i][0], uv[i][1])
                    .overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(BeyondContent.TENDER.get(), ThreadTenderRenderer::new);
        }
    }
}
