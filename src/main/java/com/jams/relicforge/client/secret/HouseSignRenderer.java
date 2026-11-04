package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.Signage;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.secret.HouseSignBlock;
import com.jams.relicforge.secret.HouseSignBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * Draws a House Sign (rf667, {@link Signage}): a plate on the wall behind it, in the building's sign styles, with its
 * House Script beside what it pairs it with. Plates, glyphs, arrows, pictograms and the clock are flat quads; printed
 * text goes last, through the font (which may end other batches, so nothing is drawn to {@code vc} after it).
 */
public class HouseSignRenderer implements BlockEntityRenderer<HouseSignBlockEntity> {
    static final float LIFT = 0.003f, BACK = -0.5f + 0.02f;

    public HouseSignRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void render(HouseSignBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof HouseSignBlock)) return;
        Direction face = be.getBlockState().getValue(HouseSignBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(0, 0, BACK);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        int nx = face.getStepX(), nz = face.getStepZ();
        D d = new D(vc, m, light, nx, nz);
        int[] g = be.glyphs;
        String text = null;
        int textColor = 0, textY = 0;
        float textScale = 0;
        switch (be.kind) {
            case NUMBER -> {
                d.plate(-0.21f, -0.17f, 0.21f, 0.17f, 0xFF7A5A2E, 0xFFB08D57);
                d.line(g, 0, -0.08f, 0.36f, 0.12f, 0xFF2A2018);
                text = be.text;
                textColor = 0x2A2018;
                textY = 0;
                textScale = 0.012f;
            }
            case LEVEL -> {
                d.plate(-0.45f, -0.25f, 0.45f, 0.25f, 0xFF0E2A1C, 0xFF1F4A33);
                d.line(g, 0, -0.1f, 0.3f, 0.2f, 0xFFF2EEDC);
                text = be.text;
                textColor = 0xF2EEDC;
                textScale = 0.0105f;
            }
            case CLOCK -> clock(d, g, be);
            case ARROW -> {
                d.plate(-0.35f, -0.16f, 0.35f, 0.16f, 0xFF0B3D24, 0xFF16603A);
                boolean vertical = be.arg >= 2;
                float ax = vertical ? 0.14f : (be.arg == 0 ? -0.12f : 0.12f), gx = vertical ? -0.14f : -ax * 1.6f;
                arrow(d, ax, 0, be.arg, 0xFFF2EEDC);
                d.line(g, gx, 0, 0.16f, 0.2f, 0xFFF2EEDC);
            }
            case WORD -> {
                d.plate(-0.25f, -0.15f, 0.25f, 0.15f, 0xFF15171A, 0xFF22252A);
                d.line(g, 0, 0, 0.4f, 0.2f, 0xFFE8C030);
            }
            case FLOOR -> {
                d.rect(-0.42f, -0.2f, 0.42f, 0.2f, LIFT, 0xFFE0B020);
                d.line(g, 0.18f, 0, 0.36f, 0.24f, 0xFF141414);
                text = be.text;
                textColor = 0x141414;
                textScale = 0.025f;
            }
            case CALL -> {
                d.plate(-0.13f, -0.22f, 0.13f, 0.22f, 0xFF6E5A30, 0xFFB89A5A);
                ring(d, 0, 0.09f, 0.075f, 0.02f, 0xFF2A2418);
                ring(d, 0, -0.09f, 0.075f, 0.02f, 0xFF2A2418);
                arrow(d, 0, 0.09f, 2, 0xFF2A2418);
                arrow(d, 0, -0.09f, 3, 0xFF2A2418);
            }
            case PLACARD -> {
                d.plate(-0.25f, -0.35f, 0.25f, 0.35f, 0xFF101010, 0xFFF2F0E8);
                boolean[][] pic = Signage.pictogram(Word.values()[Math.floorMod(be.arg, Word.values().length)]);
                float px = -0.15f, py = 0.32f, cell = 0.03f;
                if (pic != null)
                    for (int r = 0; r < 10; r++)
                        for (int c = 0; c < 10; c++)
                            if (pic[r][c]) d.rect(px + c * cell, py - (r + 1) * cell, px + (c + 1) * cell, py - r * cell, LIFT * 2, 0xFF141414);
                if (be.crossed) {
                    ring(d, 0, py - 0.15f, 0.2f, 0.03f, 0xFFC0281E);
                    d.bar(-0.14f, py - 0.29f, 0.14f, py - 0.01f, 0.03f, LIFT * 4, 0xFFC0281E);
                }
                d.line(g, 0, -0.2f, 0.4f, 0.18f, 0xFF141414);
            }
        }
        if (text != null && !text.isEmpty()) {
            Font font = Minecraft.getInstance().font;
            pose.pushPose();
            float tx = be.kind == Signage.Kind.FLOOR ? -0.2f : 0, ty = be.kind == Signage.Kind.NUMBER ? 0.075f : be.kind == Signage.Kind.LEVEL ? 0.12f : 0;
            pose.translate(tx, ty, LIFT * 6);
            pose.scale(textScale, -textScale, textScale);
            float w = font.width(text);
            font.drawInBatch(text, -w / 2, -font.lineHeight / 2f + 1, textColor, false, pose.last().pose(), buffers,
                    Font.DisplayMode.POLYGON_OFFSET, 0, light);
            pose.popPose();
        }
        pose.popPose();
    }

    /** The wall clock: a round face, its four words at the quarters, the hand on the time now. */
    private static void clock(D d, int[] g, HouseSignBlockEntity be) {
        ring(d, 0, 0, 0.44f, 0.04f, 0xFF2A2A2A);
        disc(d, 0, 0, 0.41f, 0xFFEDE6D2);
        for (int i = 0; i < Math.min(4, g.length); i++) {
            double a = Math.PI / 2 * i;
            d.line(new int[] {g[i]}, (float) Math.sin(a) * 0.27f, (float) Math.cos(a) * 0.27f, 0.11f, 0.13f, 0xFF1A1A1A);
        }
        // The building's clock (audit 2026-11-04 Q3 A), not the sky's.
        long time = be.getLevel() == null ? 0 : com.jams.relicforge.core.secret.HouseClock.time(be.getLevel().getGameTime(), com.jams.relicforge.core.secret.HouseClock.clientOffset);
        double a = Signage.hand(time) * Math.PI * 2;
        float sx = (float) Math.sin(a), sy = (float) Math.cos(a), w = 0.012f;
        d.quad4(-sy * w, sx * w, sx * 0.2f - sy * w, sy * 0.2f + sx * w, sx * 0.2f + sy * w, sy * 0.2f - sx * w, sy * w, -sx * w, LIFT * 5, 0xFF8A1A14);
        d.rect(-0.02f, -0.02f, 0.02f, 0.02f, LIFT * 6, 0xFF1A1A1A);
    }

    /** An arrow centred at (x, y): 0 left, 1 right, 2 up, 3 down. */
    private static void arrow(D d, float x, float y, int dir, int argb) {
        float l = 0.11f, t = 0.025f, h = 0.06f;
        float ux = dir == 0 ? -1 : dir == 1 ? 1 : 0, uy = dir == 2 ? 1 : dir == 3 ? -1 : 0, vx = -uy, vy = ux;
        // shaft
        d.quad4(x - ux * l + vx * t, y - uy * l + vy * t, x + ux * (l - h) + vx * t, y + uy * (l - h) + vy * t,
                x + ux * (l - h) - vx * t, y + uy * (l - h) - vy * t, x - ux * l - vx * t, y - uy * l - vy * t, LIFT * 3, argb);
        // head (a triangle as a degenerate quad)
        float bx = x + ux * (l - h), by = y + uy * (l - h);
        d.quad4(bx + vx * h, by + vy * h, x + ux * l, y + uy * l, x + ux * l, y + uy * l, bx - vx * h, by - vy * h, LIFT * 3, argb);
    }

    private static void disc(D d, float cx, float cy, float r, int argb) {
        int n = 16;
        for (int i = 0; i < n; i += 2) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n, a2 = Math.PI * 2 * (i + 2) / n;
            d.quad4(cx, cy, cx + (float) Math.sin(a0) * r, cy + (float) Math.cos(a0) * r, cx + (float) Math.sin(a1) * r, cy + (float) Math.cos(a1) * r,
                    cx + (float) Math.sin(a2) * r, cy + (float) Math.cos(a2) * r, LIFT * 2, argb);
        }
    }

    private static void ring(D d, float cx, float cy, float r, float w, int argb) {
        int n = 20;
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            float s0 = (float) Math.sin(a0), c0 = (float) Math.cos(a0), s1 = (float) Math.sin(a1), c1 = (float) Math.cos(a1);
            d.quad4(cx + s0 * (r - w), cy + c0 * (r - w), cx + s0 * r, cy + c0 * r, cx + s1 * r, cy + c1 * r, cx + s1 * (r - w), cy + c1 * (r - w), LIFT * 4, argb);
        }
    }

    /** Drawing on a sign's face: x right, y up, z out from the wall. */
    record D(VertexConsumer vc, Matrix4f m, int light, int nx, int nz) {
        void plate(float x0, float y0, float x1, float y1, int edge, int fill) {
            rect(x0, y0, x1, y1, 0, edge);
            float e = 0.015f;
            rect(x0 + e, y0 + e, x1 - e, y1 - e, LIFT, fill);
        }

        void rect(float x0, float y0, float x1, float y1, float z, int argb) {
            quad4(x0, y0, x1, y0, x1, y1, x0, y1, z, argb);
        }

        /** A bar from (x0, y0) to (x1, y1), {@code w} wide. */
        void bar(float x0, float y0, float x1, float y1, float w, float z, int argb) {
            float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy), px = -dy / len * w / 2, py = dx / len * w / 2;
            quad4(x0 + px, y0 + py, x0 - px, y0 - py, x1 - px, y1 - py, x1 + px, y1 + py, z, argb);
        }

        void quad4(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float z, int argb) {
            int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
            vc.vertex(m, ax, ay, z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
            vc.vertex(m, bx, by, z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
            vc.vertex(m, cx, cy, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
            vc.vertex(m, dx, dy, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        }

        /** A line of glyphs centred on (cx, cy), at most {@code w} wide and {@code h} high. */
        void line(int[] glyphs, float cx, float cy, float w, float h, int argb) {
            int n = glyphs.length;
            if (n == 0) return;
            float cw = Math.min(w / n, h * 0.75f), ch = cw / 0.75f, x0 = cx - n * cw / 2;
            for (int i = 0; i < n; i++) glyph(glyphs[i], x0 + i * cw, cy - ch / 2, cw, ch, argb);
        }

        /** One glyph in the cell (x0, y0, w, h), stencilled: each stroke stops short of its nodes. */
        void glyph(int g, float x0, float y0, float w, float h, int argb) {
            if (g < 0) return;
            float gx = x0 + w * 0.2f, gy = y0 + h * 0.14f, sw = w * 0.6f / 2, sh = h * 0.72f / 2, t = w * 0.075f;
            for (int[] s : HouseScript.strokes(g)) {
                float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
                float ex = (bx - ax) * 0.16f, ey = (by - ay) * 0.16f;
                rect(Math.min(ax + ex, bx - ex) - t, Math.min(ay + ey, by - ey) - t, Math.max(ax + ex, bx - ex) + t, Math.max(ay + ey, by - ey) + t,
                        LIFT * 3, argb);
            }
        }
    }
}
