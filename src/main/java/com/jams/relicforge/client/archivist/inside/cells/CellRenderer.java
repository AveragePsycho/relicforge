package com.jams.relicforge.client.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.cells.Cell;
import com.jams.relicforge.archivist.inside.cells.CellContent;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Draws ring one's cells from their shapes ({@link CellModels}): untextured boxes, the tissue lit by the world and the
 * lattice (the Blight's blue, or gold once cleansed) at full brightness. Hurt, they flash red like any creature; dying,
 * they topple.
 */
public class CellRenderer<T extends Cell> extends EntityRenderer<T> {
    static final int FULL = 0xF000F0;

    /** Builds a cell's boxes for this frame: the cell, its age in ticks, how far it has walked. */
    interface Shape<T> {
        void build(List<CellModels.Part> out, T cell, float age, float walk);
    }

    private final Shape<T> shape;

    CellRenderer(EntityRendererProvider.Context ctx, Shape<T> shape, float shadow) {
        super(ctx);
        this.shape = shape;
        shadowRadius = shadow;
    }

    @Override
    public ResourceLocation getTextureLocation(T e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    public void render(T e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        List<CellModels.Part> parts = new ArrayList<>();
        shape.build(parts, e, e.tickCount + partial, e.walkAnimation.position(partial));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
        if (e.deathTime > 0) {
            float f = Mth.sqrt(Math.min(1f, (e.deathTime + partial - 1f) / 20f * 1.6f));
            pose.mulPose(Axis.ZP.rotationDegrees(f * 90f));
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(e, 0);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (CellModels.Part p : parts) {
            int c = p.rgb();
            float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
            part(pose, vc, p, r, g, b, p.glow() ? FULL : light, overlay);
        }
        pose.popPose();
        super.render(e, yaw, partial, pose, buffers, light);
    }

    /** One box: moved to its centre, turned (x toward z by its yaw), sized, a unit cube. */
    private static void part(PoseStack pose, VertexConsumer vc, CellModels.Part p, float r, float g, float b, int light, int overlay) {
        pose.pushPose();
        pose.translate(p.cx(), p.cy(), p.cz());
        pose.mulPose(Axis.YP.rotation(-p.yaw()));
        pose.scale(p.hx() * 2, p.hy() * 2, p.hz() * 2);
        cube(pose, vc, r, g, b, light, overlay);
        pose.popPose();
    }

    /** A unit cube centred on the origin, in the pose's frame. */
    private static void cube(PoseStack pose, VertexConsumer vc, float r, float g, float b, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float h = 0.5f;
        face(vc, m, n, r, g, b, light, overlay, 0, -1, 0, -h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h);
        face(vc, m, n, r, g, b, light, overlay, 0, 1, 0, -h, h, h, h, h, h, h, h, -h, -h, h, -h);
        face(vc, m, n, r, g, b, light, overlay, 0, 0, -1, -h, h, -h, h, h, -h, h, -h, -h, -h, -h, -h);
        face(vc, m, n, r, g, b, light, overlay, 0, 0, 1, -h, -h, h, h, -h, h, h, h, h, -h, h, h);
        face(vc, m, n, r, g, b, light, overlay, -1, 0, 0, -h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h);
        face(vc, m, n, r, g, b, light, overlay, 1, 0, 0, h, h, -h, h, h, h, h, -h, h, h, -h, -h);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, float r, float g, float b, int light, int overlay,
                             float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 1f).uv(uv[i][0], uv[i][1])
                    .overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(CellContent.ENGULFER.get(), c -> new CellRenderer<>(c, (o, e, t, w) -> CellModels.engulfer(o, e, t), 2.2f));
            event.registerEntityRenderer(CellContent.SWARMER.get(), c -> new CellRenderer<>(c, CellModels::swarmer, 0.5f));
            event.registerEntityRenderer(CellContent.MARKER.get(), c -> new CellRenderer<>(c, (o, e, t, w) -> CellModels.marker(o, e, t), 0.3f));
            event.registerEntityRenderer(CellContent.LANCER.get(), c -> new CellRenderer<>(c, (o, e, t, w) -> CellModels.lancer(o, e, t), 0.6f));
            event.registerEntityRenderer(CellContent.MENDER.get(), c -> new CellRenderer<>(c, (o, e, t, w) -> CellModels.mender(o, e, t), 0.6f));
            event.registerEntityRenderer(CellContent.SCRIBE.get(), c -> new CellRenderer<>(c, (o, e, t, w) -> CellModels.scribe(o, e, t), 1.0f));
        }
    }
}
