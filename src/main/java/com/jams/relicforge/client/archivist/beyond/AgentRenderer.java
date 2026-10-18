package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.beyond.BeyondContent;
import com.jams.relicforge.archivist.beyond.BlightSpike;
import com.jams.relicforge.archivist.beyond.WitnessEye;
import com.jams.relicforge.client.blight.BlightClock;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws the Archivist's agents out in the dark between from their shapes in {@link Reach}: its spikes ({@link BlightSpike},
 * a barbed chitin thorn with a lit seam, dragging the Blight's light down out of the sky behind it) and its loose eyes
 * ({@link WitnessEye}: a ball under chitin lids that open as it stares, its iris burning toward the Annex's blue as the
 * stare runs on, a crown of spines and trailing lit veins behind).
 */
public class AgentRenderer extends EntityRenderer<BlightSpike> {
    public AgentRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(BlightSpike e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public boolean shouldRender(BlightSpike e, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return e.shouldRenderAtSqrDistance(e.distanceToSqr(x, y, z)) && frustum.isVisible(e.getBoundingBoxForCulling());
    }

    /** A spike in flight, pointed the way it flies; up over the dome the sky draws it instead ({@code BeyondSky}). */
    @Override
    public void render(BlightSpike e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (e.inSky()) return;
        Vec3 d = e.dir();
        pose.pushPose();
        pose.translate(0, 0.6, 0);
        pose.mulPose(Axis.YP.rotationDegrees((float) -Math.toDegrees(Math.atan2(-d.x, d.z))));
        pose.mulPose(Axis.XP.rotationDegrees((float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))))));
        // it turns as it falls
        pose.mulPose(Axis.ZP.rotationDegrees((e.tickCount + partial) * 23));
        draw(pose, buffers, Reach.spike(BlightClock.beat(partial)), light);
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    /** The boxes of an agent: solid ones lit by the world (but never quite black), the lit ones glowing. */
    static void draw(PoseStack pose, MultiBufferSource buffers, List<Reach.Box> boxes, int light) {
        int overlay = OverlayTexture.NO_OVERLAY;
        // out here there's little light: the gold and the whites catch what there is
        int seen = Math.max(light & 0xFFFF, 0x90) | (light & 0xFFFF0000);
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (Reach.Box x : boxes) {
            if (glows(x.mat())) continue;
            float[] c = colour(x.mat());
            box(pose, solid, x, c[0], c[1], c[2], seen, overlay);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (Reach.Box x : boxes) {
            if (!glows(x.mat())) continue;
            float[] c = colour(x.mat());
            box(pose, lit, x, c[0], c[1], c[2], ThreadTenderRenderer.FULL, overlay);
        }
    }

    static boolean glows(Reach.Mat m) {
        return m == Reach.Mat.LIT || m == Reach.Mat.IRIS;
    }

    static float[] colour(Reach.Mat m) {
        int c = switch (m) {
            case CHITIN -> 0x23262F;
            case EDGE -> 0x41465A;
            case GOLD -> 0xC9A866;
            case LIT -> 0x2E9BFF;
            case SCLERA -> 0xE8DCC0;
            case IRIS -> 0xFFB040;
            case PUPIL -> 0x0C0705;
        };
        return new float[] {(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    static void box(PoseStack pose, VertexConsumer vc, Reach.Box x, float r, float g, float b, int light, int overlay) {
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
        ThreadTenderRenderer.cube(pose, vc, r, g, b, 1, light, overlay);
        pose.popPose();
    }

    /** An eye of the Witness. */
    public static class Eye extends EntityRenderer<WitnessEye> {
        static final float R = 0.62f;
        static final int LON = 18, LAT = 12;

        public Eye(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.3f;
        }

        @Override
        public ResourceLocation getTextureLocation(WitnessEye e) {
            return RelicRenderTypes.WHITE;
        }

        @Override
        public void render(WitnessEye e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            double stare = e.stare();
            float time = e.tickCount + partial;
            // it blinks now and then, never mid-stare; struck, it flinches shut
            double blink = stare > 0.05 ? 0 : Math.max(0, 1 - Math.abs(((e.getId() * 37 + e.tickCount) % 110) + partial - 3) / 3.0);
            if (e.hurtTime > 0) blink = Math.max(blink, e.hurtTime / 10.0);
            pose.pushPose();
            pose.translate(0, 0.6, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yHeadRotO, e.yHeadRot)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partial, e.xRotO, e.getXRot())));
            // a slow roll and a shiver as the stare runs on
            pose.mulPose(Axis.ZP.rotationDegrees((float) (Math.sin(time * 0.04) * 8 + stare * Math.sin(time * 1.7) * 3)));
            int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
            int seen = Math.max(light & 0xFFFF, 0xA0) | (light & 0xFFFF0000);
            VertexConsumer solid = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
            VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
            for (int i = 0; i < LON; i++) {
                for (int j = 0; j < LAT; j++) {
                    double a0 = i * 2 * Math.PI / LON, a1 = (i + 1) * 2 * Math.PI / LON;
                    double p0 = -Math.PI / 2 + j * Math.PI / LAT, p1 = -Math.PI / 2 + (j + 1) * Math.PI / LAT;
                    double[] n = sph((a0 + a1) / 2, (p0 + p1) / 2, 1);
                    Reach.Mat m = Reach.eyeAt(n, stare, blink);
                    float[] c = colour(m);
                    if (m == Reach.Mat.IRIS) c = mix(c, colour(Reach.Mat.LIT), (float) stare);
                    float k = m == Reach.Mat.CHITIN ? 1.07f : 1f;
                    // the iris is solid and lit from inside (an additive glow alone let what was behind the ball show through)
                    int l = m == Reach.Mat.IRIS ? ThreadTenderRenderer.FULL : seen;
                    quad(pose, solid, sph(a0, p0, R * k), sph(a1, p0, R * k), sph(a1, p1, R * k), sph(a0, p1, R * k), n, c, l, overlay);
                    if (m == Reach.Mat.IRIS && stare > 0) {
                        float g = (float) (0.35 * stare);
                        float[] h = {c[0] * g, c[1] * g, c[2] * g};
                        double o = R * 1.012;
                        quad(pose, lit, sph(a0, p0, o), sph(a1, p0, o), sph(a1, p1, o), sph(a0, p1, o), n, h, l, overlay);
                    }
                }
            }
            // its crown of spines behind, and veins trailing out of the dark it came from
            List<Reach.Box> back = new java.util.ArrayList<>();
            for (int s = 0; s < 6; s++) {
                double a = s * Math.PI / 3 + 0.3;
                // rooted on the ball's back, all of it outside the ball
                double[] from = {Math.cos(a) * 0.36, Math.sin(a) * 0.36, -0.52};
                back.add(Reach.seg(from, new double[] {Math.cos(a) * 0.75, Math.sin(a) * 0.75, -0.95}, 0.06, Reach.Mat.CHITIN));
            }
            for (int v = 0; v < 3; v++) {
                double a = v * 2.1 + 0.5;
                double[] p = {Math.cos(a) * 0.2, Math.sin(a) * 0.2, -0.64};
                for (int k = 0; k < 4; k++) {
                    double sway = Math.sin(time * 0.12 + v * 2 + k * 0.9) * 0.18 * (k + 1);
                    double[] q = {p[0] + Math.cos(a) * 0.08 + sway, p[1] + Math.sin(a) * 0.08 - 0.05, p[2] - 0.38};
                    back.add(Reach.seg(p, q, 0.035 * (1 - k * 0.2), k == 0 ? Reach.Mat.EDGE : Reach.Mat.LIT));
                    p = q;
                }
            }
            draw(pose, buffers, back, light);
            pose.popPose();
            super.render(e, yaw, partial, pose, buffers, light);
        }

        /** A point of a ball of radius {@code r}: +z forward, longitude round z. */
        static double[] sph(double lon, double lat, double r) {
            return new double[] {Math.cos(lat) * Math.cos(lon) * r, Math.cos(lat) * Math.sin(lon) * r, Math.sin(lat) * r};
        }

        static float[] mix(float[] a, float[] b, float t) {
            return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
        }

        static void quad(PoseStack pose, VertexConsumer vc, double[] p0, double[] p1, double[] p2, double[] p3, double[] n, float[] c,
                         int light, int overlay) {
            Matrix4f m = pose.last().pose();
            Matrix3f nm = pose.last().normal();
            double[][] ps = {p0, p1, p2, p3};
            float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (int i = 0; i < 4; i++) {
                vc.vertex(m, (float) ps[i][0], (float) ps[i][1], (float) ps[i][2]).color(c[0], c[1], c[2], 1f).uv(uv[i][0], uv[i][1])
                        .overlayCoords(overlay).uv2(light).normal(nm, (float) n[0], (float) n[1], (float) n[2]).endVertex();
            }
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(BeyondContent.SPIKE.get(), AgentRenderer::new);
            event.registerEntityRenderer(BeyondContent.EYE.get(), Eye::new);
        }
    }
}
