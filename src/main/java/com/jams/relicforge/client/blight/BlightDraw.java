package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.facsimile.Mat4;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Drawing helpers for the Blight's growths: cubes of chitin or light, threads, and a model part's frame. */
final class BlightDraw {
    private BlightDraw() {}

    /** Applies the frames of part {@code index} and its ancestors (as they are posed now), root first. -1 = none. */
    static void frame(PoseStack pose, ModelAnatomy ma, int index) {
        if (index < 0) return;
        int parent = ma.anatomy.parts.get(index).parent();
        frame(pose, ma, parent);
        ma.parts.get(index).translateAndRotate(pose);
    }

    static Matrix4f matrix(Mat4 m) {
        return new Matrix4f(
                (float) m.get(0, 0), (float) m.get(1, 0), (float) m.get(2, 0), 0,
                (float) m.get(0, 1), (float) m.get(1, 1), (float) m.get(2, 1), 0,
                (float) m.get(0, 2), (float) m.get(1, 2), (float) m.get(2, 2), 0,
                (float) m.get(0, 3), (float) m.get(1, 3), (float) m.get(2, 3), 1);
    }

    /** A unit cube centred on the origin, in the pose's current frame. */
    static void cube(PoseStack pose, VertexConsumer vc, float r, float g, float b, float a, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float h = 0.5f;
        quad(vc, m, n, r, g, b, a, light, overlay, 0, -1, 0, -h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h);
        quad(vc, m, n, r, g, b, a, light, overlay, 0, 1, 0, -h, h, h, h, h, h, h, h, -h, -h, h, -h);
        quad(vc, m, n, r, g, b, a, light, overlay, 0, 0, -1, -h, h, -h, h, h, -h, h, -h, -h, -h, -h, -h);
        quad(vc, m, n, r, g, b, a, light, overlay, 0, 0, 1, -h, -h, h, h, -h, h, h, h, h, -h, h, h);
        quad(vc, m, n, r, g, b, a, light, overlay, -1, 0, 0, -h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h);
        quad(vc, m, n, r, g, b, a, light, overlay, 1, 0, 0, h, h, -h, h, h, h, h, -h, h, h, -h, -h);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float r, float g, float b, float a, int light, int overlay,
                             float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, a).uv(uv[i][0], uv[i][1])
                    .overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    /** A thin bar from a to b (in the pose's frame, already in the units a and b are in). */
    static void thread(PoseStack pose, VertexConsumer vc, Vector3f a, Vector3f b, float width, float r, float g, float bl, int light, int overlay) {
        Vector3f d = new Vector3f(b).sub(a);
        float len = d.length();
        if (len < 1e-4f) return;
        pose.pushPose();
        pose.translate(a.x, a.y, a.z);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d.div(len)));
        pose.translate(0, len / 2, 0);
        pose.scale(width, len, width);
        cube(pose, vc, r, g, bl, 1, light, overlay);
        pose.popPose();
    }

    /**
     * A flat hex prism centred on the origin, its faces up and down (the pose's y), {@code r} from its middle to a
     * corner and {@code thickness} through: three bars, each between a pair of opposite edges, turned 60 degrees
     * apart (their union is the hexagon).
     */
    static void prism(PoseStack pose, VertexConsumer vc, float r, float thickness, float red, float g, float b, float a, int light, int overlay) {
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(new Quaternionf().rotationY((float) (i * Math.PI / 3)));
            pose.scale(r, thickness, r * 1.7320508f);
            cube(pose, vc, red, g, b, a, light, overlay);
            pose.popPose();
        }
    }

    /** A hex ring of threads round the origin in the pose's xz plane, at {@code y}, turned by {@code spin}. */
    static void ring(PoseStack pose, VertexConsumer vc, float y, float r, float spin, float width, float red, float g, float b, int light, int overlay) {
        for (int i = 0; i < 6; i++) {
            double a0 = spin + i * Math.PI / 3, a1 = spin + (i + 1) * Math.PI / 3;
            thread(pose, vc, new Vector3f((float) Math.cos(a0) * r, y, (float) Math.sin(a0) * r),
                    new Vector3f((float) Math.cos(a1) * r, y, (float) Math.sin(a1) * r), width, red, g, b, light, overlay);
        }
    }

    /** Moves the pose to {@code at} with its y along {@code axis} (push it first). */
    static void orient(PoseStack pose, Vector3f at, Vector3f axis) {
        pose.translate(at.x, at.y, at.z);
        if (axis.lengthSquared() > 1e-8f) pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f(axis).normalize()));
    }

    /**
     * Draws a part (and what hangs under it) at the origin of the pose, ignoring where the model put it, once per pass
     * (its skin, its rot, its seams), each with its own buffer, colour and light.
     */
    static void partAtOrigin(ModelPart p, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
                             net.minecraft.client.renderer.RenderType[] passes, float[][] colours, int[] lights, int overlay) {
        float x = p.x, y = p.y, z = p.z, xr = p.xRot, yr = p.yRot, zr = p.zRot, xs = p.xScale, ys = p.yScale, zs = p.zScale;
        p.x = p.y = p.z = 0;
        p.xRot = p.yRot = p.zRot = 0;
        p.xScale = p.yScale = p.zScale = 1;
        for (int i = 0; i < passes.length; i++) {
            float[] c = colours[i];
            // One buffer at a time: asking for the next one may close the last.
            p.render(pose, buffers.getBuffer(passes[i]), lights[i], overlay, c[0], c[1], c[2], 1);
        }
        p.x = x; p.y = y; p.z = z;
        p.xRot = xr; p.yRot = yr; p.zRot = zr;
        p.xScale = xs; p.yScale = ys; p.zScale = zs;
    }
}
