package com.jams.relicforge.client.form;

import com.jams.relicforge.core.form.MeshSink;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Draws a form's shapes into the game's buffers (rf83). Lit quads use the entity translucent type, so
 * the world's light and shade fall on the cloth and stone (the rf78 lesson); glowing parts are additive
 * and full bright; puffs face the camera, lighter on top. Points come in world space and are written
 * relative to {@code origin}, which is where the pose stack already stands. Parts within {@code skip}
 * of the camera are left out (your own head in first person).
 */
final class FormDraw implements MeshSink {
    private final PoseStack.Pose pose;
    private final MultiBufferSource buffers;
    private final Vec3 origin, eye;
    private final Vector3f left, up;
    private final int light;
    private final double skip2;

    FormDraw(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 origin, Camera camera, int light, double skip) {
        this.pose = pose;
        this.buffers = buffers;
        this.origin = origin;
        this.eye = camera.getPosition();
        this.left = camera.getLeftVector();
        this.up = camera.getUpVector();
        this.light = light;
        this.skip2 = skip * skip;
    }

    private boolean skipped(double[] a, double[] c) {
        if (skip2 <= 0) return false;
        double x = (a[0] + c[0]) / 2 - eye.x, y = (a[1] + c[1]) / 2 - eye.y, z = (a[2] + c[2]) / 2 - eye.z;
        return x * x + y * y + z * z < skip2;
    }

    @Override
    public void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
        if (skipped(a, c)) return;
        // Face the normal towards the eye so both sides of the cloth take light the same way.
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-9) {
            // A triangle given as a quad with a repeated corner: take the other diagonal.
            vx = d[0] - a[0];
            vy = d[1] - a[1];
            vz = d[2] - a[2];
            nx = uy * vz - uz * vy;
            ny = uz * vx - ux * vz;
            nz = ux * vy - uy * vx;
            len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-9) return;
        }
        nx /= len;
        ny /= len;
        nz /= len;
        if (nx * (eye.x - a[0]) + ny * (eye.y - a[1]) + nz * (eye.z - a[2]) < 0) {
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        VertexConsumer vc = buffers.getBuffer(ClientForms.LIT);
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, bl = (rgb & 0xFF) / 255f;
        for (double[] p : new double[][]{a, b, c, d}) {
            vc.vertex(pose.pose(), (float) (p[0] - origin.x), (float) (p[1] - origin.y), (float) (p[2] - origin.z))
                    .color(r, g, bl, alpha).uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(pose.normal(), (float) nx, (float) ny, (float) nz).endVertex();
        }
    }

    @Override
    public void glow(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
        if (skipped(a, c)) return;
        VertexConsumer vc = buffers.getBuffer(ClientForms.GLOW);
        // Additive: the colour itself carries the strength.
        float r = ((rgb >> 16) & 0xFF) / 255f * alpha, g = ((rgb >> 8) & 0xFF) / 255f * alpha, bl = (rgb & 0xFF) / 255f * alpha;
        for (double[] p : new double[][]{a, b, c, d}) {
            vc.vertex(pose.pose(), (float) (p[0] - origin.x), (float) (p[1] - origin.y), (float) (p[2] - origin.z))
                    .color(r, g, bl, 1f).uv(0.5f, 0.5f).uv2(LightTexture.FULL_BRIGHT).endVertex();
        }
    }

    @Override
    public void puff(double[] c, double radius, int rgb, float alpha) {
        if (skipped(c, c)) return;
        VertexConsumer vc = buffers.getBuffer(ClientForms.PUFF);
        float lx = left.x() * (float) radius, ly = left.y() * (float) radius, lz = left.z() * (float) radius;
        float ux = up.x() * (float) radius, uy = up.y() * (float) radius, uz = up.z() * (float) radius;
        float x = (float) (c[0] - origin.x), y = (float) (c[1] - origin.y), z = (float) (c[2] - origin.z);
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, bl = (rgb & 0xFF) / 255f;
        // Lit from above: the bottom edge is darker, as a cloud's underside is.
        float[][] corners = {{1, 1, 0, 0}, {-1, 1, 1, 0}, {-1, -1, 1, 1}, {1, -1, 0, 1}};
        Vector3f n = new Vector3f((float) (eye.x - c[0]), (float) (eye.y - c[1]), (float) (eye.z - c[2]));
        if (n.lengthSquared() < 1e-6f) n.set(0, 1, 0);
        n.normalize();
        for (float[] k : corners) {
            float shade = k[1] > 0 ? 1.0f : 0.72f;
            vc.vertex(pose.pose(), x + lx * k[0] + ux * k[1], y + ly * k[0] + uy * k[1], z + lz * k[0] + uz * k[1])
                    .color(r * shade, g * shade, bl * shade, alpha).uv(k[2], k[3]).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(pose.normal(), n.x(), n.y(), n.z()).endVertex();
        }
    }
}
