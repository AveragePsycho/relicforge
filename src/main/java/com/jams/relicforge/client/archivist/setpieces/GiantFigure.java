package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

/**
 * An Ascended player as the design has it: "a figure of white light tall enough to grapple an arm". A person's
 * proportions at one model pixel to a block ({@link ReturnRules#FIGURE} tall), a bright core in a fainter shell,
 * turned with the body, legs trailing as it flies, arms swinging with its walk and its blow, the whole of it breathing.
 * Drawn additively, so it reads as light against the open sky.
 */
final class GiantFigure {
    private GiantFigure() {}

    /** Stances: none, arms crossed to parry, arms out holding a finger. */
    static final int FREE = 0, GUARD = 1, GRIP = 2;

    static void draw(PoseStack pose, VertexConsumer buf, Player p, float partial) {
        draw(pose, buf, p, partial, FREE);
    }

    static void draw(PoseStack pose, VertexConsumer buf, Player p, float partial, int stance) {
        float k = (float) (ReturnRules.FIGURE / 32.0);
        float yaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        float t = p.tickCount + partial;
        float walk = p.walkAnimation.position(partial), speed = Math.min(1, p.walkAnimation.speed(partial));
        float swing = p.getAttackAnim(partial);
        boolean flying = !p.onGround();
        float breath = 1 + 0.015f * Mth.sin(t * 0.08f);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.scale(k * breath, k, k * breath);
        // legs: trailing back in flight, striding on the ground
        float legSwing = flying ? -0.35f + 0.08f * Mth.sin(t * 0.05f) : Mth.cos(walk * 0.6662f) * 1.0f * speed;
        limb(pose, buf, -2, 12, 0, legSwing, -2, -12, -2, 2, 0, 2);
        limb(pose, buf, 2, 12, 0, flying ? legSwing * 0.8f : -legSwing, -2, -12, -2, 2, 0, 2);
        // torso and head
        layered(pose, buf, -4, 12, -2, 4, 24, 2);
        float look = Mth.lerp(partial, p.xRotO, p.getXRot());
        pose.pushPose();
        pose.translate(0, 24, 0);
        pose.mulPose(Axis.XP.rotationDegrees(look));
        layered(pose, buf, -4, 0, -4, 4, 8, 4);
        pose.popPose();
        // arms: the right swings the blow
        float armSwing = flying ? -0.25f + 0.06f * Mth.sin(t * 0.07f) : Mth.cos(walk * 0.6662f + Mth.PI) * speed;
        float blow = swing > 0 ? -Mth.sin(swing * Mth.PI) * 2.2f : 0;
        if (stance == GUARD) {
            // forearms crossed before the face, braced for the swat
            limb(pose, buf, -4.5f, 22, 1, 1.7f, -2, -10, -2, 2, 2, 2);
            limb(pose, buf, 4.5f, 22, 1, 1.5f, -2, -10, -2, 2, 2, 2);
        } else if (stance == GRIP) {
            // both hands out and down, bearing on what it holds
            limb(pose, buf, -5, 22, 0, 1.0f + 0.05f * Mth.sin(t * 0.6f), -2, -10, -2, 2, 2, 2);
            limb(pose, buf, 5, 22, 0, 1.0f + 0.05f * Mth.sin(t * 0.6f + 1), -2, -10, -2, 2, 2, 2);
        } else {
            limb(pose, buf, -6, 22, 0, armSwing + blow, -2, -10, -2, 2, 2, 2);
            limb(pose, buf, 6, 22, 0, flying ? armSwing : -armSwing, -2, -10, -2, 2, 2, 2);
        }
        pose.popPose();
    }

    /** A limb pivoting at (px, py, pz), swung forward by {@code angle} (radians), its box relative to the pivot. */
    private static void limb(PoseStack pose, VertexConsumer buf, float px, float py, float pz, float angle,
                             float x0, float y0, float z0, float x1, float y1, float z1) {
        pose.pushPose();
        pose.translate(px, py, pz);
        pose.mulPose(Axis.XP.rotation(-angle));
        layered(pose, buf, x0, y0, z0, x1, y1, z1);
        pose.popPose();
    }

    /** A bright core and a fainter shell round it. */
    private static void layered(PoseStack pose, VertexConsumer buf, float x0, float y0, float z0, float x1, float y1, float z1) {
        box(pose, buf, x0, y0, z0, x1, y1, z1, 1f, 0.98f, 0.92f, 0.42f);
        float g = 0.6f;
        box(pose, buf, x0 - g, y0 - g, z0 - g, x1 + g, y1 + g, z1 + g, 0.75f, 0.85f, 1f, 0.16f);
    }

    private static void box(PoseStack pose, VertexConsumer b, float x0, float y0, float z0, float x1, float y1, float z1,
                            float r, float g, float bl, float a) {
        Matrix4f m = pose.last().pose();
        // six faces
        quad(b, m, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, r, g, bl, a);
        quad(b, m, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, r, g, bl, a);
        quad(b, m, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, r, g, bl, a);
        quad(b, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, r, g, bl, a);
        quad(b, m, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, r, g, bl, a);
        quad(b, m, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, r, g, bl, a);
    }

    static void quad(VertexConsumer b, Matrix4f m, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float r, float g, float bl, float a) {
        // both windings: light has no back, and the far side glowing through reads as depth
        b.vertex(m, ax, ay, az).color(r, g, bl, a).endVertex();
        b.vertex(m, bx, by, bz).color(r, g, bl, a).endVertex();
        b.vertex(m, cx, cy, cz).color(r, g, bl, a).endVertex();
        b.vertex(m, dx, dy, dz).color(r, g, bl, a).endVertex();
        b.vertex(m, dx, dy, dz).color(r, g, bl, a).endVertex();
        b.vertex(m, cx, cy, cz).color(r, g, bl, a).endVertex();
        b.vertex(m, bx, by, bz).color(r, g, bl, a).endVertex();
        b.vertex(m, ax, ay, az).color(r, g, bl, a).endVertex();
    }
}
