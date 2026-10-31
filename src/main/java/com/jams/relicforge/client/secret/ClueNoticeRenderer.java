package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.secret.ClueBlock;
import com.jams.relicforge.secret.ClueBlockEntity;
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
 * A House Script notice (secrets step 6): its line in dark enamel strokes on the cream plate, up to six glyphs a row. A
 * glyph scratched off is a pale scuffed patch where it was. Bells draw nothing here: they're heard.
 */
public class ClueNoticeRenderer implements BlockEntityRenderer<ClueBlockEntity> {
    static final int INK = 0xFF23324A, SCUFF = 0xFFBFB49A;
    /** The plate's face on the block (blocks): 10 x 8 px, centred, 1 px off the wall. */
    static final float PW = 10 / 16f, PH = 8 / 16f, FACE = 0.5f - 1 / 16f, LIFT = 0.003f;

    public ClueNoticeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 24;
    }

    @Override
    public void render(ClueBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof ClueBlock b) || b.isBell()) return;
        int[] glyphs = be.glyphs();
        if (glyphs.length == 0) return;
        Direction face = be.getBlockState().getValue(ClueBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(0, 0, -FACE + LIFT);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        int nx = face.getStepX(), nz = face.getStepZ();
        int rows = glyphs.length > 6 ? 2 : 1, per = (glyphs.length + rows - 1) / rows;
        float cw = Math.min(PW * 0.9f / per, PH * 0.8f / rows * 0.75f), ch = cw / 0.75f;
        float gapY = (PH - rows * ch) / (rows + 1);
        for (int i = 0; i < glyphs.length; i++) {
            int row = i / per, col = i % per, inRow = Math.min(per, glyphs.length - row * per);
            float x0 = -inRow * cw / 2 + col * cw, y0 = PH / 2 - gapY - (row + 1) * ch - row * gapY;
            if (glyphs[i] < 0) {
                quad(vc, m, x0 + cw * 0.15f, y0 + ch * 0.2f, x0 + cw * 0.85f, y0 + ch * 0.8f, LIFT, SCUFF, light, nx, nz);
                continue;
            }
            glyph(vc, m, glyphs[i], x0, y0, cw, ch, light, nx, nz);
        }
        pose.popPose();
    }

    private static void glyph(VertexConsumer vc, Matrix4f m, int g, float x0, float y0, float w, float h, int light, int nx, int nz) {
        float gx = x0 + w * 0.2f, gy = y0 + h * 0.14f, sw = w * 0.6f / 2, sh = h * 0.72f / 2, t = w * 0.07f;
        for (int[] s : HouseScript.strokes(g)) {
            float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
            quad(vc, m, Math.min(ax, bx) - t, Math.min(ay, by) - t, Math.max(ax, bx) + t, Math.max(ay, by) + t, LIFT, INK, light, nx, nz);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb,
                             int light, int nx, int nz) {
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
    }
}
