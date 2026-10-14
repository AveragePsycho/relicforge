package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import com.jams.relicforge.client.sky.SkyShaders;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The Annex's sky (part 5, section 2.2): there is no sky left. Overhead is the <b>Lattice</b>, a vast ribbed shell over
 * the whole world in hex cells, its seams lit in the Annex's blue, with a pulse running across it on the Blight's beat
 * outward from the caged light. The light hangs where the sun would be (toward {@link AnnexRegions#heart}, where every
 * Mast points), a white core in three turning rings. No sun, moon, stars or clouds.
 *
 * <p>Drawn round the camera in sky units (inside the smallest far plane), with no depth test, painter's order.
 */
public final class AnnexSky {
    private AnnexSky() {}

    /** The shell: a shallow dome, its crown this high over the eye, reaching this far out; hex cells this wide. */
    static final float CROWN = 34, REACH = 58, CELL = 5.5f;
    /** Where the caged light hangs: this far out, this far up. */
    static final float LIGHT_OUT = 50, LIGHT_UP = 17;

    static float shellY(float r) {
        return CROWN - r * r / (2 * 44f);
    }

    static final class Effects extends DimensionSpecialEffects {
        Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color;
        }

        @Override
        public boolean isFoggyAt(int x, int y) {
            return false;
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, Camera camera,
                                 Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            // under a shader pack it is drawn over the finished picture instead (rf338)
            if (!SkyShaders.afterPack()) draw(partialTick, poseStack, camera);
            return true;
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY,
                                    double camZ, Matrix4f projectionMatrix) {
            return true;
        }
    }

    static void draw(float partial, PoseStack stack, Camera camera) {
        Vec3 cam = camera.getPosition();
        int cell = AnnexRegions.cell((int) Math.floor(cam.x), (int) Math.floor(cam.z));
        double heart = cell < 0 ? 0 : AnnexRegions.heart(cell);
        double beat = BlightClock.beat(partial), phase = BlightClock.phase(partial);
        int c = Aspect.ANNEX.colour;
        float lr = ((c >> 16) & 255) / 255f, lg = ((c >> 8) & 255) / 255f, lb = (c & 255) / 255f;

        RenderSystem.setShader(SkyShaders::color);
        RenderSystem.depthMask(false);
        SkyShaders.depthOff();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f pose = stack.last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        // The shell's plates: near-black, a shade lighter toward the light.
        float lx = (float) Math.cos(heart), lz = (float) Math.sin(heart);
        int rings = 14, around = 48;
        for (int i = 0; i < rings; i++) {
            float r0 = REACH * i / rings, r1 = REACH * (i + 1) / rings;
            for (int j = 0; j < around; j++) {
                double a0 = j * 2 * Math.PI / around, a1 = (j + 1) * 2 * Math.PI / around;
                float toward = (float) Math.max(0, Math.cos((a0 + a1) / 2 - heart)) * (r1 / REACH);
                float k = 0.035f + 0.05f * toward;
                quad(b, pose, r0, a0, r1, a1, k * 0.8f, k * 0.85f, k * 1.25f, 1);
            }
        }
        // The seams: hex cells, lit faintly, with the beat's pulse running out from under the light.
        float h = CELL, w = 0.11f;
        int n = (int) (REACH / h) + 2;
        for (int q = -n; q <= n; q++) {
            for (int r = -n; r <= n; r++) {
                float cx = h * 1.5f * q, cz = h * (float) Math.sqrt(3) * (r + q / 2f);
                for (int e = 0; e < 3; e++) {
                    double a0 = Math.PI / 3 * e, a1 = Math.PI / 3 * (e + 1);
                    float x0 = cx + h * (float) Math.cos(a0), z0 = cz + h * (float) Math.sin(a0);
                    float x1 = cx + h * (float) Math.cos(a1), z1 = cz + h * (float) Math.sin(a1);
                    float mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
                    float rr = (float) Math.hypot(mx, mz);
                    if (rr > REACH - 1) continue;
                    // The pulse: a ring travelling out from the light's side of the shell, once a beat.
                    float along = (mx * lx + mz * lz + REACH) / (2 * REACH);
                    float wave = (float) Math.max(0, 1 - Math.abs(((1 - along) - phase) * 7));
                    float glow = 0.22f + 0.25f * (float) beat + 0.9f * wave;
                    float fade = 1 - rr / REACH;
                    seam(b, pose, x0, z0, x1, z1, w, lr * glow, lg * glow, lb * glow, Math.min(1, 0.35f + fade));
                }
            }
        }
        // The caged light: a halo, a white core, and three rings turning round it.
        float px = lx * LIGHT_OUT, pz = lz * LIGHT_OUT, py = LIGHT_UP;
        float t = (float) ((BlightClock.ticks() + partial) * 0.01);
        Vec3 out = new Vec3(px, py, pz).normalize();
        Vec3 side = new Vec3(-lz, 0, lx).normalize();
        Vec3 up = out.cross(side).normalize();
        float swell = 1 + 0.12f * (float) beat;
        disc(b, pose, px, py, pz, side, up, 9 * swell, lr, lg, lb, 0.18f);
        disc(b, pose, px, py, pz, side, up, 4.5f * swell, lr * 1.4f, lg * 1.3f, lb * 1.2f, 0.35f);
        disc(b, pose, px, py, pz, side, up, 2.2f, 1, 1, 1, 1);
        for (int ring = 0; ring < 3; ring++) {
            double tilt = t * (0.6 + 0.35 * ring) + ring * 1.1;
            Vec3 ax = side.scale(Math.cos(tilt)).add(out.scale(Math.sin(tilt)));
            ring(b, pose, px, py, pz, ax, up, 3.4f + ring * 1.3f, 0.22f, lr * 0.9f + 0.1f, lg * 0.9f + 0.1f, lb * 0.9f + 0.1f);
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    private static void v(BufferBuilder b, Matrix4f pose, float x, float y, float z, float r, float g, float bl, float a) {
        b.vertex(pose, x, y, z).color(Math.min(1, r), Math.min(1, g), Math.min(1, bl), a).endVertex();
    }

    private static void quad(BufferBuilder b, Matrix4f pose, float r0, double a0, float r1, double a1, float r, float g, float bl, float a) {
        float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
        v(b, pose, r0 * c0, shellY(r0) + 0.2f, r0 * s0, r, g, bl, a);
        v(b, pose, r1 * c0, shellY(r1) + 0.2f, r1 * s0, r, g, bl, a);
        v(b, pose, r1 * c1, shellY(r1) + 0.2f, r1 * s1, r, g, bl, a);
        v(b, pose, r0 * c1, shellY(r0) + 0.2f, r0 * s1, r, g, bl, a);
    }

    /** A seam from (x0, z0) to (x1, z1) on the shell, {@code w} wide. */
    private static void seam(BufferBuilder b, Matrix4f pose, float x0, float z0, float x1, float z1, float w, float r, float g, float bl, float a) {
        float dx = x1 - x0, dz = z1 - z0, len = (float) Math.hypot(dx, dz);
        if (len < 1e-4) return;
        float nx = -dz / len * w, nz = dx / len * w;
        float y0 = shellY((float) Math.hypot(x0, z0)), y1 = shellY((float) Math.hypot(x1, z1));
        v(b, pose, x0 - nx, y0, z0 - nz, r, g, bl, a);
        v(b, pose, x0 + nx, y0, z0 + nz, r, g, bl, a);
        v(b, pose, x1 + nx, y1, z1 + nz, r, g, bl, a);
        v(b, pose, x1 - nx, y1, z1 - nz, r, g, bl, a);
    }

    /** A flat disc facing the eye, as a fan of quads. */
    private static void disc(BufferBuilder b, Matrix4f pose, float x, float y, float z, Vec3 side, Vec3 up, float rad,
                             float r, float g, float bl, float a) {
        int n = 24;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            v(b, pose, x, y, z, r, g, bl, a);
            v(b, pose, x, y, z, r, g, bl, a);
            v(b, pose, x + (float) (side.x * Math.cos(a0) + up.x * Math.sin(a0)) * rad, y + (float) (side.y * Math.cos(a0) + up.y * Math.sin(a0)) * rad,
                    z + (float) (side.z * Math.cos(a0) + up.z * Math.sin(a0)) * rad, r, g, bl, 0);
            v(b, pose, x + (float) (side.x * Math.cos(a1) + up.x * Math.sin(a1)) * rad, y + (float) (side.y * Math.cos(a1) + up.y * Math.sin(a1)) * rad,
                    z + (float) (side.z * Math.cos(a1) + up.z * Math.sin(a1)) * rad, r, g, bl, 0);
        }
    }

    /** A thin ring in the plane of {@code ax} and {@code up}. */
    private static void ring(BufferBuilder b, Matrix4f pose, float x, float y, float z, Vec3 ax, Vec3 up, float rad, float w,
                             float r, float g, float bl) {
        int n = 40;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            Vec3 d0 = ax.scale(Math.cos(a0)).add(up.scale(Math.sin(a0))), d1 = ax.scale(Math.cos(a1)).add(up.scale(Math.sin(a1)));
            float ri = rad - w, ro = rad + w;
            v(b, pose, x + (float) d0.x * ri, y + (float) d0.y * ri, z + (float) d0.z * ri, r, g, bl, 0.9f);
            v(b, pose, x + (float) d0.x * ro, y + (float) d0.y * ro, z + (float) d0.z * ro, r, g, bl, 0.9f);
            v(b, pose, x + (float) d1.x * ro, y + (float) d1.y * ro, z + (float) d1.z * ro, r, g, bl, 0.9f);
            v(b, pose, x + (float) d1.x * ri, y + (float) d1.y * ri, z + (float) d1.z * ri, r, g, bl, 0.9f);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        @SubscribeEvent
        public static void afterPack(net.minecraftforge.client.event.RenderLevelStageEvent event) {
            if (event.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null || !(level.effects() instanceof Effects) || !SkyShaders.afterPack()) return;
            SkyShaders.overlay(event, (stack, camera, partial) -> draw(partial, stack, camera));
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void effects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(RelicForge.id("annex"), new Effects());
        }
    }
}
