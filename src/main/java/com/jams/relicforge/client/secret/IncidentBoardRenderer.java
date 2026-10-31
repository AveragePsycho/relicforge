package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.secret.IncidentBoardBlock;
import com.jams.relicforge.secret.IncidentBoardBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * Secrets step 3: an Incident Board's cork in the world: its cards and notes as little blocky slips with red pin
 * heads, and the red thread between them, so a board reads as worked on from across the room. What the cards say is
 * only on the cork screen.
 */
public class IncidentBoardRenderer implements BlockEntityRenderer<IncidentBoardBlockEntity> {
    /** The cork's half size on the face, a card's size, and how far things stand off the cork. */
    static final float HALF = 7 / 16f, CW = 0.16f, CH = 0.11f, LIFT = 0.002f;

    public IncidentBoardRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(IncidentBoardBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Board b = be.board();
        if (b.pins.isEmpty() || be.getLevel() == null) return;
        Direction face = be.getBlockState().getValue(IncidentBoardBlock.FACING);
        // rf655: a joined board's anchor draws the whole wall; the others draw nothing of their own.
        int[] g = IncidentBoardBlock.group(be.getLevel(), be.getBlockPos(), be.getBlockState());
        if (g[0] != 0 || g[1] != 0) g = new int[] {0, 0, 1, 1};
        float spanX = g[2] - 1 + 2 * HALF, spanY = g[3] - 1 + 2 * HALF, top = g[3] - 1 + HALF;
        pose.pushPose();
        // Into the cork's frame: origin at its middle, x to the viewer's right, y up, z out of the cork.
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(0, 0, -7 / 16f + 0.001f);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        int nx = face.getStepX(), nz = face.getStepZ();
        for (Board.Pin p : b.pins) {
            float x = x(p, spanX), y = y(p, spanY, top);
            int c = p.isNote() ? 0xFFF4E37A : colour(p.card.kind());
            quad(vc, m, x, y - CH, x + CW, y, LIFT, 0xFF3A2614, light, nx, nz, 0.008f);
            quad(vc, m, x, y - CH, x + CW, y, LIFT * 2, c, light, nx, nz, 0);
            quad(vc, m, x + CW / 2 - 0.012f, y - 0.03f, x + CW / 2 + 0.012f, y - 0.006f, LIFT * 5, 0xFFB02424, light, nx, nz, 0);
        }
        for (int[] t : b.threads) {
            Board.Pin a = b.find(t[0]), c = b.find(t[1]);
            if (a == null || c == null) continue;
            line(vc, m, x(a, spanX) + CW / 2, y(a, spanY, top) - 0.018f, x(c, spanX) + CW / 2, y(c, spanY, top) - 0.018f, light, nx, nz);
        }
        pose.popPose();
    }

    /** A pin's top left on the cork (x right, y up). */
    private static float x(Board.Pin p, float span) {
        return -HALF + p.x * (span - CW);
    }

    private static float y(Board.Pin p, float span, float top) {
        return top - p.y * (span - CH);
    }

    @Override
    public boolean shouldRenderOffScreen(IncidentBoardBlockEntity be) {
        return true;
    }

    private static int colour(Evidence.Kind k) {
        return switch (k) {
            case PAGE -> 0xFFE8DDBF;
            case SIGN -> 0xFF2E2C28;
            case PLACE -> 0xFFC8D6AE;
            case SOUND -> 0xFFD3DFE8;
            case SKY -> 0xFF1D2338;
            case FACE -> 0xFFF2F0EA;
        };
    }

    /** Red thread: a thin strip from a to b. */
    private static void line(VertexConsumer vc, Matrix4f m, float ax, float ay, float bx, float by, int light, int nx, int nz) {
        float dx = bx - ax, dy = by - ay, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        float ox = -dy / len * 0.004f, oy = dx / len * 0.004f;
        int r = 0xB0, g = 0x22, bl = 0x22, z = 0;
        float zz = LIFT * 4;
        vc.vertex(m, ax - ox, ay - oy, zz).color(r, g, bl, 255).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, bx - ox, by - oy, zz).color(r, g, bl, 255).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, bx + ox, by + oy, zz).color(r, g, bl, 255).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, ax + ox, ay + oy, zz).color(r, g, bl, 255).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
    }

    /** A flat rectangle on the cork, grown by {@code grow} on every side (for a card's shadow). */
    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb,
                             int light, int nx, int nz, float grow) {
        x0 -= grow;
        y0 -= grow;
        x1 += grow;
        y1 += grow;
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
    }
}
