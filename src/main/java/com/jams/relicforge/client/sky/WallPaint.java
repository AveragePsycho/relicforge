package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Pillar;
import com.jams.relicforge.dome.WallFace;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The built wall's base, painted (rf333). Below the build limit the dome's wall is real blocks, but blocks are only
 * drawn within render distance; past that the sky paints the same face, block for block, so the wall reads as one
 * thing from any distance. One texel is one block of {@link WallFace}'s pattern, which repeats every
 * {@link WallFace#REPEAT} blocks along the wall; a second texture holds what glows (lamps, the doors' signs, lit
 * windows), laid on additively so it stays lit at night as the blocks do. The haze is worked out per vertex from
 * where you stand, in the colour the land's fog takes. The stair pillars (rf334) stand out of it as plain boxes.
 */
final class WallPaint {
    private WallPaint() {}

    static final ResourceLocation FACE = RelicForge.id("dome_wall_face");
    static final ResourceLocation GLOW = RelicForge.id("dome_wall_glow");
    /** Rows of the pattern on a vanilla-height overworld: the apron at y64 to the build limit at y320. */
    static final int ROWS = 256;
    /** Strips round the circle; the bottom of the wall below the apron, in world units under the floor. */
    static final int AROUND = 1440;
    static final float FOOT = -2000;
    /** Pillars nearer than this are left to their blocks. */
    static final float NEAR_PILLAR = 600;

    private static DynamicTexture face, glow;

    private static void ensureTextures() {
        if (face != null) return;
        face = new DynamicTexture(WallFace.REPEAT, ROWS, false);
        glow = new DynamicTexture(WallFace.REPEAT, ROWS, false);
        NativeImage f = face.getPixels(), g = glow.getPixels();
        for (int row = 0; row < ROWS; row++) {
            int v = ROWS - 1 - row;
            for (int u = 0; u < WallFace.REPEAT; u++) {
                WallFace.Part part = WallFace.at(u, v, ROWS);
                f.setPixelRGBA(u, row, abgr(part.colour, 1));
                g.setPixelRGBA(u, row, part.glow == 0 ? 0 : abgr(part.glow, 1));
            }
        }
        face.upload();
        glow.upload();
        Minecraft mc = Minecraft.getInstance();
        mc.getTextureManager().register(FACE, face);
        mc.getTextureManager().register(GLOW, glow);
        for (DynamicTexture t : new DynamicTexture[] {face, glow}) {
            t.setFilter(false, false);
            t.bind();
            GlStateManager._texParameter(3553, 10242, 10497); // repeat along the wall
            GlStateManager._texParameter(3553, 10243, 33071); // clamp up it
        }
    }

    static int abgr(int rgb, float a) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        return (Math.round(a * 255) << 24) | (b << 16) | (gr << 8) | r;
    }

    /** Draws the base in the dome's pose; {@code fog} is the colour the land's fog has just now. */
    static void draw(ClientLevel level, Matrix4f pose, Camera camera, Light l, float[] fog) {
        ensureTextures();
        float spread = spread(), radius = Dome.clientRadius();
        float apron = Dome.APRON_Y - FLOOR_Y, top = level.getMaxBuildHeight() - FLOOR_Y;
        Vec3 cam = camera.getPosition();
        // inside a stair pillar you stand behind the wall's line: its near stretch would hang between you and the doorway
        behind = Dome.r(cam.x, cam.z) >= radius - 1;
        camTh = (float) Math.atan2(cam.z, cam.x);
        hideTh = 2000 / radius;
        // the face is lit like the blocks: by day nearly full, by night dim
        float lit = (0.18f + 0.72f * l.day) * (1 - 0.25f * l.rain);
        float[] base = rgb(WallFace.Part.CONCRETE.colour);

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, FACE);
        BufferBuilder b = SkyScreens.begin(DefaultVertexFormat.POSITION_TEX_COLOR);
        strips(b, pose, radius, apron, top, lit, 1);
        BufferUploader.drawWithShader(b.end());

        // what glows, added on
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderTexture(0, GLOW);
        b = SkyScreens.begin(DefaultVertexFormat.POSITION_TEX_COLOR);
        strips(b, pose, radius, apron, top, 1, 0.9f);
        BufferUploader.drawWithShader(b.end());
        RenderSystem.defaultBlendFunc();

        // the foundations under the apron, then the haze over all of it
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        b = SkyScreens.begin(DefaultVertexFormat.POSITION_COLOR);
        for (int j = 0; j < AROUND; j++) {
            float t0 = th(j), t1 = th(j + 1);
            if (hidden(t0, t1)) continue;
            quad(b, pose, t0, t1, FOOT, apron, scale(base, lit), 1, 1);
        }
        float hazeLen = l.hazeLen * spread;
        for (int j = 0; j < AROUND; j++) {
            float t0 = th(j), t1 = th(j + 1);
            if (hidden(t0, t1)) continue;
            float a0 = haze(cam, t0, radius, hazeLen), a1 = haze(cam, t1, radius, hazeLen);
            quad(b, pose, t0, t1, FOOT, top, fog, a0, a1);
        }
        pillars(b, pose, cam, radius, spread, top, lit, fog, hazeLen);
        BufferUploader.drawWithShader(b.end());
    }

    /** rf334: the stair pillars, as plain boxes standing out of the painted wall, hazed like it. */
    private static void pillars(BufferBuilder b, Matrix4f pose, Vec3 cam, float radius, float spread, float top, float lit, float[] fog, float hazeLen) {
        float[] c = scale(rgb(WallFace.Part.PILASTER.colour), lit);
        int half = (int) Math.floor(Math.PI * radius);
        float front = WALL * (radius - Pillar.OUT) / radius;
        for (int slot = Math.floorDiv(-half, Pillar.EVERY); slot <= Math.floorDiv(half, Pillar.EVERY); slot++) {
            int s = Pillar.start(slot, (int) radius);
            if (s == Integer.MIN_VALUE) continue;
            float t0 = s / radius, t1 = (s + Pillar.WIDE) / radius;
            // near enough, the real one is there in blocks (and you may be inside it)
            float mid = (t0 + t1) / 2;
            if (Math.hypot(radius * Math.cos(mid) - cam.x, radius * Math.sin(mid) - cam.z) < NEAR_PILLAR) continue;
            float a = haze(cam, (t0 + t1) / 2, radius - Pillar.OUT, hazeLen);
            float[] k = new float[] {c[0] + (fog[0] - c[0]) * a, c[1] + (fog[1] - c[1]) * a, c[2] + (fog[2] - c[2]) * a};
            float[] side = scale(k, 0.85f);
            box(b, pose, front, WALL, t0, t1, top, k, side);
        }
    }

    /** A box's front face at radius r0 and its two sides back to r1, between angles t0 and t1. */
    private static void box(BufferBuilder b, Matrix4f pose, float r0, float r1, float t0, float t1, float top, float[] face, float[] side) {
        float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
        vert(b, pose, r0 * c0, FOOT, r0 * s0, face);
        vert(b, pose, r0 * c0, top, r0 * s0, face);
        vert(b, pose, r0 * c1, top, r0 * s1, face);
        vert(b, pose, r0 * c1, FOOT, r0 * s1, face);
        for (float[] cs : new float[][] {{c0, s0}, {c1, s1}}) {
            vert(b, pose, r0 * cs[0], FOOT, r0 * cs[1], side);
            vert(b, pose, r0 * cs[0], top, r0 * cs[1], side);
            vert(b, pose, r1 * cs[0], top, r1 * cs[1], side);
            vert(b, pose, r1 * cs[0], FOOT, r1 * cs[1], side);
        }
    }

    private static void vert(BufferBuilder b, Matrix4f pose, float x, float y, float z, float[] c) {
        b.vertex(pose, x * K, y * K, z * K).color(clamp(c[0]), clamp(c[1]), clamp(c[2]), 1).endVertex();
    }

    private static boolean behind;
    private static float camTh, hideTh;

    /** Whether the strip between t0 and t1 is the near stretch hidden while you stand behind the wall's line. */
    static boolean hidden(float t0, float t1) {
        if (!behind) return false;
        float d = (float) Math.abs(Math.IEEEremainder((t0 + t1) / 2 - camTh, Math.PI * 2));
        return d < hideTh;
    }

    static float th(int j) {
        return (float) (-Math.PI + Math.PI * 2 * j / AROUND);
    }

    /** The textured face from the apron to the build limit, strip by strip; u counts blocks along the wall as the worldgen does. */
    private static void strips(BufferBuilder b, Matrix4f pose, float radius, float apron, float top, float c, float a) {
        for (int j = 0; j < AROUND; j++) {
            float t0 = th(j), t1 = th(j + 1);
            if (hidden(t0, t1)) continue;
            float u0 = t0 * radius / WallFace.REPEAT, u1 = t1 * radius / WallFace.REPEAT;
            float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
            float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
            b.vertex(pose, x0 * K, apron * K, z0 * K).uv(u0, 1).color(c, c, c, a).endVertex();
            b.vertex(pose, x0 * K, top * K, z0 * K).uv(u0, 0).color(c, c, c, a).endVertex();
            b.vertex(pose, x1 * K, top * K, z1 * K).uv(u1, 0).color(c, c, c, a).endVertex();
            b.vertex(pose, x1 * K, apron * K, z1 * K).uv(u1, 1).color(c, c, c, a).endVertex();
        }
    }

    private static void quad(BufferBuilder b, Matrix4f pose, float t0, float t1, float y0, float y1, float[] c, float a0, float a1) {
        float x0 = WALL * (float) Math.cos(t0), z0 = WALL * (float) Math.sin(t0);
        float x1 = WALL * (float) Math.cos(t1), z1 = WALL * (float) Math.sin(t1);
        b.vertex(pose, x0 * K, y0 * K, z0 * K).color(c[0], c[1], c[2], a0).endVertex();
        b.vertex(pose, x0 * K, y1 * K, z0 * K).color(c[0], c[1], c[2], a0).endVertex();
        b.vertex(pose, x1 * K, y1 * K, z1 * K).color(c[0], c[1], c[2], a1).endVertex();
        b.vertex(pose, x1 * K, y0 * K, z1 * K).color(c[0], c[1], c[2], a1).endVertex();
    }

    /** The haze between you and the wall at angle t: the same distance haze the rest of the dome takes. */
    private static float haze(Vec3 cam, float t, float radius, float hazeLen) {
        double dx = radius * Math.cos(t) - cam.x, dz = radius * Math.sin(t) - cam.z;
        return clamp(1 - (float) Math.exp(-Math.sqrt(dx * dx + dz * dz) / hazeLen));
    }
}
