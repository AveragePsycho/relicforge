package com.jams.relicforge.client.gore;

import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Draws gore marks (core.gore.WoundMarks) as flat-coloured boxes, pixels in the pose's space, on a white texture. */
final class GoreDraw {
    private GoreDraw() {}

    static int rgb(WoundMarks.Mat m, GoreFluid fluid) {
        return switch (m) {
            case SKIN, FLESH -> flesh(fluid);
            case DARK -> darken(flesh(fluid), 0.4f);
            case BONE -> 0xE6DFC8;
            case CHAR -> 0x231C18;
            case ICE -> 0xBFE6F2;
            case ROT -> 0x5C6B2A;
            case SPROUT -> 0x4E8A2E;
            case GLOW -> 0xE8F0FF;
            case SHAFT -> 0x6B4A2A;
            case METAL -> 0x8A8D91;
        };
    }

    static int flesh(GoreFluid fluid) {
        return switch (fluid) {
            case RED -> 0x7E1A1C;
            case ROT -> 0x4B2C1E;
            case DUST -> 0xC9C2AA;
            case FACSIMILE -> 0xA0406E;
            case BLIGHT -> 0x5E6A22;
            case ENDER -> 0x4E1C66;
            case NETHER -> 0xB33A10;
            case BRINE -> 0x2A5068;
            case NONE -> 0x555555;
            case POWDER -> 0x5C8A3A;
            case SPORE -> 0x9C8A58;
        };
    }

    static int darken(int rgb, float k) {
        return ((int) (((rgb >> 16) & 255) * k) << 16) | ((int) (((rgb >> 8) & 255) * k) << 8) | (int) ((rgb & 255) * k);
    }

    /**
     * One mark. {@code wholeSkin}: draw a SKIN stub on every face (as its raw face's colour), for a limb that isn't
     * drawn at all; otherwise only its raw face is drawn (the creature's own limb, shortened, is the stub).
     */
    static void mark(PoseStack pose, VertexConsumer vc, WoundMarks.Mark m, GoreFluid fluid, boolean wholeSkin, int light, int overlay) {
        int all = rgb(m.mat() == WoundMarks.Mat.SKIN ? m.faceMat() : m.mat(), fluid);
        int raw = rgb(m.faceMat(), fluid);
        boolean onlyFace = m.mat() == WoundMarks.Mat.SKIN && !wholeSkin;
        box(pose, vc, m.min(), m.max(), all, m.face(), raw, onlyFace, light, overlay);
    }

    static void box(PoseStack pose, VertexConsumer vc, double[] a, double[] b, int rgb, int face, int faceRgb, boolean onlyFace, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float x0 = (float) a[0] / 16, y0 = (float) a[1] / 16, z0 = (float) a[2] / 16;
        float x1 = (float) b[0] / 16, y1 = (float) b[1] / 16, z1 = (float) b[2] / 16;
        for (int f = 0; f < 6; f++) {
            if (onlyFace && f != face) continue;
            int c = f == face ? faceRgb : rgb;
            float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, bl = (c & 255) / 255f;
            switch (f) {
                case 0 -> quad(vc, m, n, -1, 0, 0, r, g, bl, light, overlay, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
                case 1 -> quad(vc, m, n, 1, 0, 0, r, g, bl, light, overlay, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
                case 2 -> quad(vc, m, n, 0, -1, 0, r, g, bl, light, overlay, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
                case 3 -> quad(vc, m, n, 0, 1, 0, r, g, bl, light, overlay, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
                case 4 -> quad(vc, m, n, 0, 0, -1, r, g, bl, light, overlay, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
                default -> quad(vc, m, n, 0, 0, 1, r, g, bl, light, overlay, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            }
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float nx, float ny, float nz, float r, float g, float b,
                             int light, int overlay, float... p) {
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 1f).uv(0.5f, 0.5f).overlayCoords(overlay).uv2(light)
                    .normal(n, nx, ny, nz).endVertex();
        }
    }
}
