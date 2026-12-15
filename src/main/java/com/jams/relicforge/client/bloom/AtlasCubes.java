package com.jams.relicforge.client.bloom;

import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.FacsimileAtlas;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws a Facsimile part's cube on a vanilla model part (the risen copy's growths, a Rooting player's brackets): its
 * material's patch of the Facsimile atlas, one texel to a pixel from the patch's corner, in model part space (pixels).
 */
final class AtlasCubes {
    private AtlasCubes() {}

    /** @param m row-major 4x4 taking the cube's frame to the model part's space (pixels), or null for none */
    static void draw(PoseStack pose, VertexConsumer vc, double[] m, BodyPart.Cube c, int light) {
        draw(pose, vc, m, c.from(), c.to(), c.mat(), light);
    }

    static void draw(PoseStack pose, VertexConsumer vc, double[] m, double[] from, double[] to, String mat, int light) {
        FacsimileAtlas.Region r = FacsimileAtlas.get(mat);
        if (r == null) return;
        pose.pushPose();
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        if (m != null) {
            // (JOML takes columns first.)
            Matrix4f t = new Matrix4f((float) m[0], (float) m[4], (float) m[8], (float) m[12], (float) m[1], (float) m[5], (float) m[9], (float) m[13],
                    (float) m[2], (float) m[6], (float) m[10], (float) m[14], (float) m[3], (float) m[7], (float) m[11], (float) m[15]);
            pose.mulPoseMatrix(t);
        }
        Matrix4f pm = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        float x0 = (float) from[0], y0 = (float) from[1], z0 = (float) from[2], x1 = (float) to[0], y1 = (float) to[1], z1 = (float) to[2];
        float sx = x1 - x0, sy = y1 - y0, sz = z1 - z0;
        // -X, +X, -Y, +Y, -Z, +Z: corners, then the face's size across and down (for its patch of the atlas)
        face(vc, pm, nm, r, light, -1, 0, 0, sz, sy, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0);
        face(vc, pm, nm, r, light, 1, 0, 0, sz, sy, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1);
        face(vc, pm, nm, r, light, 0, -1, 0, sx, sz, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0);
        face(vc, pm, nm, r, light, 0, 1, 0, sx, sz, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        face(vc, pm, nm, r, light, 0, 0, -1, sx, sy, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0);
        face(vc, pm, nm, r, light, 0, 0, 1, sx, sy, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1);
        pose.popPose();
    }

    private static void face(VertexConsumer vc, Matrix4f pm, Matrix3f nm, FacsimileAtlas.Region r, int light, float nx, float ny, float nz,
                             float across, float down, float... p) {
        float s = FacsimileAtlas.SIZE;
        float u0 = r.x() / s, v0 = r.y() / s;
        float u1 = (r.x() + Math.max(1, Math.min(r.w(), across))) / s, v1 = (r.y() + Math.max(1, Math.min(r.h(), down))) / s;
        float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(pm, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(1f, 1f, 1f, 1f).uv(uv[i][0], uv[i][1])
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, nx, ny, nz).endVertex();
        }
    }
}
