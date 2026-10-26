package com.jams.relicforge.client;

import com.jams.relicforge.core.rune.works.GlyphArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** Lines, discs and rings drawn on screen with soft edges (core.rune.works.GlyphArt shapes): the panels' and the guide's glyphs. */
public final class SmoothShapes {
    private SmoothShapes() {}

    /**
     * Shapes drawn smooth (core.rune.works.GlyphArt): each edge fades out over one screen pixel, so thin lines and rings
     * don't stair-step the way filled rectangles do.
     */
    /** The open panel's own scale, for {@link #art}'s pixel. */
    private static float uiScaleNow = 1;

    public static void draw(GuiGraphics g, List<GlyphArt.Prim> prims, float uiScale) {
        if (prims.isEmpty()) return;
        double px = 1 / Math.max(0.5, Minecraft.getInstance().getWindow().getGuiScale() * uiScale);
        com.mojang.blaze3d.vertex.VertexConsumer vc = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        org.joml.Matrix4f m = g.pose().last().pose();
        for (var p : prims) {
            if (p instanceof GlyphArt.Line l) smoothLine(vc, m, l.x0(), l.y0(), l.x1(), l.y1(), l.width(), l.argb(), px);
            else if (p instanceof GlyphArt.Disc d) smoothRing(vc, m, d.cx(), d.cy(), 0, d.r(), d.argb(), px);
            else if (p instanceof GlyphArt.Annulus a) smoothRing(vc, m, a.cx(), a.cy(), a.r0(), a.r1(), a.argb(), px);
        }
        g.flush();
    }

    private static void smoothLine(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f m, double x0, double y0, double x1, double y1,
                                   double width, int argb, double px) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-4) return;
        double dx = (x1 - x0) / len, dy = (y1 - y0) / len, nx = -dy, ny = dx;
        double half = Math.max(width, px) / 2, in = Math.max(0, half - px / 2), out = half + px / 2;
        boolean solid = (argb >>> 24) == 0xFF;
        // Solid lines get round ends; a translucent one runs on a little so its joints don't show a notch.
        double ext = solid ? 0 : in * 0.6;
        double ax = x0 - dx * ext, ay = y0 - dy * ext, bx = x1 + dx * ext, by = y1 + dy * ext;
        int a = argb >>> 24;
        quad(vc, m, ax + nx * in, ay + ny * in, bx + nx * in, by + ny * in, bx - nx * in, by - ny * in, ax - nx * in, ay - ny * in, argb, a, a, a, a);
        for (int side = -1; side <= 1; side += 2) {
            quad(vc, m, ax + nx * in * side, ay + ny * in * side, bx + nx * in * side, by + ny * in * side,
                    bx + nx * out * side, by + ny * out * side, ax + nx * out * side, ay + ny * out * side, argb, a, a, 0, 0);
        }
        if (solid) {
            smoothRing(vc, m, x0, y0, 0, half, argb, px);
            smoothRing(vc, m, x1, y1, 0, half, argb, px);
        }
    }

    /** A ring from {@code r0} to {@code r1} (a disc when {@code r0} is 0), its edges fading over a pixel. */
    private static void smoothRing(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f m, double cx, double cy, double r0, double r1,
                                   int argb, double px) {
        int a = argb >>> 24;
        int n = (int) net.minecraft.util.Mth.clamp(r1 * 6 / Math.max(px, 0.1), 12, 64);
        double inner = r0 <= 0 ? 0 : r0 + px / 2, outer = r1 - px / 2;
        if (outer < inner) inner = outer = (r0 + r1) / 2;
        for (int i = 0; i < n; i++) {
            double t0 = i * Math.PI * 2 / n, t1 = (i + 1) * Math.PI * 2 / n;
            double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
            // The solid band, then the soft edges.
            quad(vc, m, cx + c0 * inner, cy + s0 * inner, cx + c0 * outer, cy + s0 * outer, cx + c1 * outer, cy + s1 * outer, cx + c1 * inner, cy + s1 * inner,
                    argb, a, a, a, a);
            double fo = r1 + px / 2;
            quad(vc, m, cx + c0 * outer, cy + s0 * outer, cx + c0 * fo, cy + s0 * fo, cx + c1 * fo, cy + s1 * fo, cx + c1 * outer, cy + s1 * outer,
                    argb, a, 0, 0, a);
            if (r0 > 0) {
                double fi = Math.max(0, r0 - px / 2);
                quad(vc, m, cx + c0 * fi, cy + s0 * fi, cx + c0 * inner, cy + s0 * inner, cx + c1 * inner, cy + s1 * inner, cx + c1 * fi, cy + s1 * fi,
                        argb, 0, a, a, 0);
            }
        }
    }

    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer vc, org.joml.Matrix4f m, double x0, double y0, double x1, double y1, double x2, double y2,
                             double x3, double y3, int rgb, int a0, int a1, int a2, int a3) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        // Counter-clockwise on screen either way round, so neither winding is culled.
        if ((x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0) > 0) {
            vc.vertex(m, (float) x0, (float) y0, 0).color(r, g, b, a0).endVertex();
            vc.vertex(m, (float) x3, (float) y3, 0).color(r, g, b, a3).endVertex();
            vc.vertex(m, (float) x2, (float) y2, 0).color(r, g, b, a2).endVertex();
            vc.vertex(m, (float) x1, (float) y1, 0).color(r, g, b, a1).endVertex();
        } else {
            vc.vertex(m, (float) x0, (float) y0, 0).color(r, g, b, a0).endVertex();
            vc.vertex(m, (float) x1, (float) y1, 0).color(r, g, b, a1).endVertex();
            vc.vertex(m, (float) x2, (float) y2, 0).color(r, g, b, a2).endVertex();
            vc.vertex(m, (float) x3, (float) y3, 0).color(r, g, b, a3).endVertex();
        }
    }

}
