package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.clay.ClayContent;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.clay.ClayDesign;
import com.jams.relicforge.entity.ClayFigure;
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

/**
 * Draws a clay figure (Clay Art) out of plain blocks in its clay's colour: the sparrow's wings beat, the spider's and
 * centipede's legs scuttle, the snake winds, the owl's wings sweep, the self-portrait walks; a figure about to burst
 * swells and flashes pale.
 */
public class ClayFigureRenderer extends EntityRenderer<ClayFigure> {

    public ClayFigureRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.3f;
    }

    @Override
    public ResourceLocation getTextureLocation(ClayFigure e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(ClayFigure e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        ClayDesign d = e.design();
        float t = e.tickCount + partial;
        int c = e.tint();
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
        int swell = e.swell();
        if (swell > 0 && (swell / 4) % 2 == 0) {
            r = Math.min(1, r + 0.35f);
            g = Math.min(1, g + 0.35f);
            b = Math.min(1, b + 0.35f);
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        float grow = 1 + swell * 0.006f;
        pose.scale(grow, grow, grow);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        Body body = new Body(pose, vc, r, g, b, light, LivingEntityRenderer.getOverlayCoords(e, 0));
        // How fast it's going, from where it was last tick: the client hears positions, not velocities.
        float pace = (float) Math.min(1, Math.hypot(e.getX() - e.xo, e.getZ() - e.zo) * 8);
        switch (d) {
            case SPARROW -> sparrow(body, t);
            case SPIDER -> spider(body, t, pace);
            case SNAKE -> snake(body, t);
            case CENTIPEDE -> centipede(body, t, pace);
            case OWL -> owl(body, t);
            case PORTRAIT -> portrait(body, t, pace);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void sparrow(Body x, float t) {
        float flap = Mth.sin(t * 1.6f) * 40;
        x.box(0, 0.2, 0, 0.18, 0.16, 0.3, 1);
        x.box(0, 0.32, 0.18, 0.12, 0.12, 0.12, 1.05);
        x.box(0, 0.3, 0.3, 0.04, 0.04, 0.06, 0.8);
        x.box(0, 0.22, -0.22, 0.12, 0.03, 0.14, 0.9);
        x.wing(0.09, 0.26, 0, flap, 0.28, 0.03, 0.18, 0.9);
        x.wing(-0.09, 0.26, 0, -flap, 0.28, 0.03, 0.18, 0.9);
    }

    private static void spider(Body x, float t, float pace) {
        x.box(0, 0.2, -0.12, 0.26, 0.18, 0.26, 1);
        x.box(0, 0.18, 0.16, 0.16, 0.12, 0.14, 1.05);
        // Fanned from front to back, stepping in alternate fours: a leg swings forward lifted and pushes back planted.
        for (int i = 0; i < 4; i++) {
            float z = 0.14f - i * 0.1f;
            float fan = 40 - i * 27;
            for (int side = -1; side <= 1; side += 2) {
                float phase = t * 0.9f + i * Mth.PI + (side > 0 ? 0 : Mth.PI);
                float swing = Mth.sin(phase) * 22 * pace;
                float lift = Math.max(0, Mth.cos(phase)) * 25 * pace;
                x.leg(side * 0.1, 0.18, z, fan + swing, lift, 0.3, 0.85);
            }
        }
    }

    private static void snake(Body x, float t) {
        for (int i = 0; i < 6; i++) {
            float wind = Mth.sin(t * 0.6f - i * 0.9f) * 0.09f;
            x.box(wind, 0.07, 0.25 - i * 0.12, 0.1, 0.1, 0.12, i == 0 ? 1.05 : 1 - i * 0.03);
        }
        x.box(Mth.sin(t * 0.6f) * 0.09f, 0.09, 0.34, 0.12, 0.08, 0.08, 1.1);
    }

    private static void centipede(Body x, float t, float pace) {
        for (int i = 0; i < 6; i++) {
            float z = 0.32f - i * 0.13f;
            float wind = Mth.sin(t * 0.5f - i * 0.7f) * 0.04f;
            x.box(wind, 0.12, z, 0.16, 0.12, 0.12, i == 0 ? 1.05 : 1);
            for (int side = -1; side <= 1; side += 2) {
                float phase = t * 1.1f + i * 1.3f + (side > 0 ? 0 : Mth.PI);
                float swing = Mth.sin(phase) * 25 * pace;
                float lift = Math.max(0, Mth.cos(phase)) * 20 * pace;
                x.leg(side * 0.07 + wind, 0.1, z, swing, lift, 0.18, 0.85);
            }
        }
    }

    private static void owl(Body x, float t) {
        float sweep = Mth.sin(t * 0.35f) * 30;
        x.box(0, 0.5, 0, 0.7, 0.5, 0.8, 1);
        x.box(0, 0.85, 0.3, 0.55, 0.45, 0.45, 1.05);
        x.box(0.15, 0.95, 0.53, 0.12, 0.12, 0.04, 0.75);
        x.box(-0.15, 0.95, 0.53, 0.12, 0.12, 0.04, 0.75);
        x.box(0, 0.82, 0.55, 0.06, 0.1, 0.06, 0.8);
        x.box(0.2, 1.12, 0.3, 0.08, 0.12, 0.08, 0.9);
        x.box(-0.2, 1.12, 0.3, 0.08, 0.12, 0.08, 0.9);
        x.box(0, 0.45, -0.5, 0.4, 0.08, 0.3, 0.9);
        x.wing(0.33, 0.6, 0, sweep, 1.1, 0.08, 0.6, 0.9);
        x.wing(-0.33, 0.6, 0, -sweep, 1.1, 0.08, 0.6, 0.9);
    }

    private static void portrait(Body x, float t, float pace) {
        float stride = Mth.sin(t * 0.5f) * 30 * pace;
        x.box(0, 1.55, 0, 0.5, 0.5, 0.5, 1.05);
        x.box(0, 1.0, 0, 0.5, 0.7, 0.28, 1);
        x.limb(0.36, 1.32, 0, stride, 0.22, 0.65, 0.95);
        x.limb(-0.36, 1.32, 0, -stride, 0.22, 0.65, 0.95);
        x.limb(0.12, 0.66, 0, -stride, 0.24, 0.66, 0.9);
        x.limb(-0.12, 0.66, 0, stride, 0.24, 0.66, 0.9);
    }

    /** Boxes in the figure's frame (+z its front), shaded by {@code k} against its clay colour. */
    private record Body(PoseStack pose, VertexConsumer vc, float r, float g, float b, int light, int overlay) {
        void box(double x, double y, double z, double w, double h, double d, double k) {
            pose.pushPose();
            pose.translate(x, y, z);
            pose.scale((float) w, (float) h, (float) d);
            cube(this, k);
            pose.popPose();
        }

        /** A wing hinged at its root, beating about the body's length. */
        void wing(double x, double y, double z, float deg, double span, double h, double d, double k) {
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(Axis.ZP.rotationDegrees(deg));
            pose.translate(Math.signum(x) * span * 0.5, 0, 0);
            pose.scale((float) span, (float) h, (float) d);
            cube(this, k);
            pose.popPose();
        }

        /**
         * A leg out sideways and down from its hip, the side {@code x} is on: turned {@code forward} degrees toward the
         * front (negative toward the back) and raised {@code lift} degrees off its planted slope.
         */
        void leg(double x, double y, double z, float forward, float lift, double len, double k) {
            float side = Math.signum((float) x);
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(Axis.YP.rotationDegrees(-side * forward));
            pose.mulPose(Axis.ZP.rotationDegrees(-side * (35 - lift)));
            pose.translate(side * len * 0.5, 0, 0);
            pose.scale((float) len, 0.04f, 0.04f);
            cube(this, k);
            pose.popPose();
        }

        /** An arm or leg hanging from its shoulder or hip, swung forward and back. */
        void limb(double x, double y, double z, float deg, double w, double len, double k) {
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(Axis.XP.rotationDegrees(deg));
            pose.translate(0, -len * 0.5, 0);
            pose.scale((float) w, (float) len, (float) w);
            cube(this, k);
            pose.popPose();
        }
    }

    private static void cube(Body x, double k) {
        Matrix4f m = x.pose.last().pose();
        Matrix3f n = x.pose.last().normal();
        float r = (float) Math.min(1, x.r * k), g = (float) Math.min(1, x.g * k), b = (float) Math.min(1, x.b * k);
        float h = 0.5f;
        face(x, m, n, r * 0.8f, g * 0.8f, b * 0.8f, 0, -1, 0, -h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h);
        face(x, m, n, r, g, b, 0, 1, 0, -h, h, h, h, h, h, h, h, -h, -h, h, -h);
        face(x, m, n, r * 0.9f, g * 0.9f, b * 0.9f, 0, 0, -1, -h, h, -h, h, h, -h, h, -h, -h, -h, -h, -h);
        face(x, m, n, r * 0.9f, g * 0.9f, b * 0.9f, 0, 0, 1, -h, -h, h, h, -h, h, h, h, h, -h, h, h);
        face(x, m, n, r * 0.85f, g * 0.85f, b * 0.85f, -1, 0, 0, -h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h);
        face(x, m, n, r * 0.85f, g * 0.85f, b * 0.85f, 1, 0, 0, h, h, -h, h, h, h, h, -h, h, h, -h, -h);
    }

    private static void face(Body x, Matrix4f m, Matrix3f n, float r, float g, float b, float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            x.vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 1f).uv(uv[i][0], uv[i][1])
                    .overlayCoords(x.overlay).uv2(x.light).normal(n, nx, ny, nz).endVertex();
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ClayContent.FIGURE.get(), ClayFigureRenderer::new);
        }
    }
}
