package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.entity.Facsimile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * The carriers pass (rf654): a Facsimile's staff name badge, a little cream enamel bar pinned on its front with its line
 * in House Script. Drawn on the body's front at chest height, turned with the body.
 */
public final class BadgeRender {
    private BadgeRender() {}

    static final int PLATE = 0xFFEDE6D2, RIM = 0xFF8A6A2E, INK = 0xFF23324A;

    public static void draw(Facsimile f, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        int[] glyphs = f.badge();
        if (glyphs.length == 0 || f.isInvisible()) return;
        pose.pushPose();
        float yaw = Mth.rotLerp(partial, f.yBodyRotO, f.yBodyRot);
        pose.translate(0, f.getBbHeight() * 0.62f, 0);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-yaw));
        pose.translate(-f.getBbWidth() * 0.18f, 0, f.getBbWidth() * 0.5f + 0.02f);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        float cw = 0.045f, ch = 0.06f, w = glyphs.length * cw + 0.03f, h = ch + 0.03f;
        quad(vc, m, -w / 2 - 0.008f, -h / 2 - 0.008f, w / 2 + 0.008f, h / 2 + 0.008f, 0, RIM, light);
        quad(vc, m, -w / 2, -h / 2, w / 2, h / 2, 0.001f, PLATE, light);
        float x0 = -glyphs.length * cw / 2;
        for (int i = 0; i < glyphs.length; i++) {
            if (glyphs[i] < 0) continue;
            float gx = x0 + i * cw + cw * 0.2f, gy = -ch / 2 + ch * 0.1f, sw = cw * 0.6f / 2, sh = ch * 0.8f / 2, t = cw * 0.08f;
            for (int[] s : HouseScript.strokes(glyphs[i])) {
                float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
                quad(vc, m, Math.min(ax, bx) - t, Math.min(ay, by) - t, Math.max(ax, bx) + t, Math.max(ay, by) + t, 0.002f, INK, light);
            }
        }
        pose.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb, int light) {
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0, 0, 1).endVertex();
    }
}
