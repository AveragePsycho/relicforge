package com.jams.relicforge.client.coupling;

import com.jams.relicforge.block.coupling.CouplingBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.Map;

/**
 * The flange on each coupled face of a {@link CouplingBlockEntity}: an iron collar bolted to the stone where the Create
 * part meets it, and a hub in the middle that turns while things pass, one way for an Intake and the other for an
 * Outflow. That is the whole tell: no text, the player reads it off the moving part.
 */
public class CouplingRenderer implements BlockEntityRenderer<CouplingBlockEntity> {
    private static final ResourceLocation IRON = new ResourceLocation("minecraft", "textures/block/iron_block.png");
    private static final ResourceLocation HUB = new ResourceLocation("minecraft", "textures/block/polished_blackstone.png");
    /** Ticks the hub keeps turning after something last passed. */
    private static final int SPIN = 12;
    private static final float PX = 1 / 16f;

    public CouplingRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(CouplingBlockEntity c, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (c.getLevel() == null || c.faces().isEmpty()) return;
        long now = c.getLevel().getGameTime();
        float since = now - c.lastMoved + partial;
        for (Map.Entry<Direction, CouplingBlockEntity.Face> e : c.faces().entrySet()) {
            Direction d = e.getKey();
            int lit = LevelRenderer.getLightColor(c.getLevel(), c.getBlockPos().relative(d));
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(d.getRotation()); // +y now points out of this face
            VertexConsumer iron = buffers.getBuffer(RenderType.entityCutout(IRON));
            // The collar: four bars round a 10 px opening, one pixel proud of the face.
            float o = 6 * PX, i = 4 * PX, y0 = 0.5f, y1 = 0.5f + PX;
            box(pose, iron, -o, y0, -o, o, y1, -i, lit, 0xFFB8B8B8);
            box(pose, iron, -o, y0, i, o, y1, o, lit, 0xFFB8B8B8);
            box(pose, iron, -o, y0, -i, -i, y1, i, lit, 0xFFB8B8B8);
            box(pose, iron, i, y0, -i, o, y1, i, lit, 0xFFB8B8B8);
            // Bolts at the corners, a shade darker and a pixel higher.
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2) {
                    float bx = sx * 5 * PX, bz = sz * 5 * PX;
                    box(pose, iron, bx - PX / 2, y1, bz - PX / 2, bx + PX / 2, y1 + PX / 2, bz + PX / 2, lit, 0xFF8A8A8A);
                }
            // The hub: turns while things pass, the way they go.
            float turn = since < SPIN ? since * (e.getValue().intake ? 9f : -9f) : 0;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(turn + (float) (c.getBlockPos().asLong() % 4) * 22.5f));
            VertexConsumer hub = buffers.getBuffer(RenderType.entityCutout(HUB));
            box(pose, hub, -3 * PX, y0, -PX / 2, 3 * PX, y1 - PX / 4, PX / 2, lit, 0xFFFFFFFF);
            box(pose, hub, -PX / 2, y0, -3 * PX, PX / 2, y1 - PX / 4, 3 * PX, lit, 0xFFFFFFFF);
            pose.popPose();
            pose.popPose();
        }
    }

    /** A textured box, its uvs the size it is (so the texture isn't stretched). */
    private static void box(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int light, int argb) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        float[][][] faces = {
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}},
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}},
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}},
                {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {0, 0, -1}},
                {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {1, 0, 0}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
        };
        for (float[][] f : faces) {
            float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
            float uw = Math.max(Math.abs(f[1][0] - f[0][0]), Math.abs(f[1][2] - f[0][2])), vh = Math.max(Math.abs(f[2][1] - f[1][1]), Math.abs(f[2][2] - f[1][2]));
            for (int k = 0; k < 4; k++) {
                vc.vertex(m, f[k][0], f[k][1], f[k][2]).color(r, g, b, a).uv(us[k] * uw, vs[k] * vh)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, f[4][0], f[4][1], f[4][2]).endVertex();
            }
        }
    }
}
