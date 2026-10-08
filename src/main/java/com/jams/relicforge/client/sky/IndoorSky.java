package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The overworld's indoor sky (rf163): the world stands inside a superstructure. Overhead is a vast ribbed vault,
 * kilometres up and kilometres across, with rings of lamps along its ring beams and a glowing oculus at the crown
 * where the sun should be; round the horizon runs the structure's wall, floor upon floor of windows. Day and night
 * are its lighting: the oculus brightens and dims with the sun, the lamp rings wake one after another from the crown
 * outward at dawn and go out again from the edge inward at dusk, and at night a few lamps and the lit windows are
 * the stars. Everything is hazed by distance.
 *
 * <p>Purely visual and client-side: the day cycle, skylight, crops, spawning and beds are untouched. It replaces
 * vanilla's overworld sky effects (Forge's registration is a plain map put) and falls back to the vanilla sky when
 * {@code indoorSky} is off in the client config, or in any other dimension that borrows the overworld's effects.
 * The vault is centred on the camera like any sky, so its wall stays on the horizon however far you travel.
 *
 * <p>Built in real units round the camera and scaled down by {@link #K} to fit inside the far plane at any render
 * distance. The structure is convex seen from inside, so it is drawn painter's-order with no depth test.
 */
public final class IndoorSky {
    private IndoorSky() {}

    /** World units: the vault's crown above the floor, the wall's radius, the rim where vault meets wall. */
    static final float CROWN = 1500, WALL = 3600, RIM = 260, FLOOR_Y = 63;
    /** Paraboloid curvature so the vault meets the wall at the rim. */
    static final float CURVE = WALL * WALL / (2 * (CROWN - RIM));
    static final float OCULUS = 380, RING_STEP = 500;
    static final int RIBS = 48, RINGS = 7, LAMPS_PER_RING = 192;
    /** Scale from world units to sky units; the farthest point lands ~72 out, inside the smallest far plane. */
    static final float K = 0.02f;

    static final int SHELL = 0x4A4F57, BEAM = 0x26292E, WALL_C = 0x3E4148, SLAB = 0x2A2C31, BUTTRESS = 0x30333A;
    static final int LAMP = 0xFFF1D6, GLOW = 0xFFE7C0, OCULUS_C = 0xFFF6E4;
    static final int HAZE_DAY = 0xB9BDB6, HAZE_DUSK = 0x6A5A55, HAZE_NIGHT = 0x10141C;

    /** Lit windows in the wall: angle, height, warm or cool, and the hash that decides when it is lit. */
    private static float[] windows;

    static boolean enabled() {
        return ClientConfig.indoorSky();
    }

    static boolean active(ClientLevel level) {
        return level != null && level.dimension() == Level.OVERWORLD && enabled();
    }

    // ---- the frame's lighting ------------------------------------------------------------------------------------

    /** Lighting for one frame, from the level's clock and weather. */
    static final class Light {
        float day, rain, moon;
        float[] haze = new float[3];
        float hazeLen, ambient;

        Light(ClientLevel level, float partial) {
            float angle = level.getTimeOfDay(partial);
            day = clamp((float) Math.cos(angle * Math.PI * 2) * 2 + 0.5f);
            rain = level.getRainLevel(partial);
            moon = level.getMoonBrightness();
            float dusk = 4 * day * (1 - day);
            for (int i = 0; i < 3; i++) {
                float n = channel(HAZE_NIGHT, i), d = channel(HAZE_DAY, i), u = channel(HAZE_DUSK, i);
                float c = n + (d - n) * day;
                c = c + (u - c) * dusk * 0.55f;
                haze[i] = c * (1 - 0.25f * rain);
            }
            hazeLen = 2200 + 1000 * day - 600 * rain;
            ambient = (0.13f + 0.87f * day) * (1 - 0.3f * rain);
        }

        /** How much of ring {@code i} (0 = innermost) is lit: they wake from the crown outward. */
        float ring(int i) {
            float from = 0.08f + 0.1f * i;
            float on = clamp((day - from) / 0.1f);
            return Math.max(0.06f, on * 0.9f) * (1 - 0.3f * rain);
        }

        float oculus() {
            return Math.max(day * (1 - 0.4f * rain), 0.18f * moon * (1 - day));
        }

        float windowsLit() {
            return 0.12f + 0.3f * (1 - day);
        }
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    /** One frame's vertex sink: positions in world units round the camera, hazed by distance, scaled by K. */
    static final class Sink {
        final BufferBuilder b;
        final Matrix4f pose;
        final Light light;
        final float floor;

        Sink(BufferBuilder b, Matrix4f pose, Light light, float floor) {
            this.b = b;
            this.pose = pose;
            this.light = light;
            this.floor = floor;
        }

        void v(float x, float y, float z, float r, float g, float bl, float a) {
            float d = (float) Math.sqrt(x * x + y * y + z * z);
            float f = 1 - (float) Math.exp(-d / light.hazeLen);
            float[] h = light.haze;
            b.vertex(pose, x * K, y * K, z * K)
                    .color(clamp(r * (1 - f) + h[0] * f), clamp(g * (1 - f) + h[1] * f), clamp(bl * (1 - f) + h[2] * f), a)
                    .endVertex();
        }

        /** A point on the vault at radius r and angle th. */
        void vault(float r, float th, float lift, float[] c, float a) {
            v(r * (float) Math.cos(th), floor + vaultY(r) - lift, r * (float) Math.sin(th), c[0], c[1], c[2], a);
        }

        /** A quad on the vault spanning radii r0..r1 and angles t0..t1. */
        void vaultQuad(float r0, float r1, float t0, float t1, float lift, float[] c0, float[] c1, float a0, float a1) {
            vault(r0, t0, lift, c0, a0);
            vault(r1, t0, lift, c1, a1);
            vault(r1, t1, lift, c1, a1);
            vault(r0, t1, lift, c0, a0);
        }

        void wallQuad(float t0, float t1, float y0, float y1, float inset, float[] c) {
            float r = WALL - inset;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            v(r * c0, floor + y0, r * s0, c[0], c[1], c[2], 1);
            v(r * c0, floor + y1, r * s0, c[0], c[1], c[2], 1);
            v(r * c1, floor + y1, r * s1, c[0], c[1], c[2], 1);
            v(r * c1, floor + y0, r * s1, c[0], c[1], c[2], 1);
        }
    }

    static float vaultY(float r) {
        return CROWN - r * r / (2 * CURVE);
    }

    static void draw(ClientLevel level, float partial, PoseStack stack, Camera camera) {
        Light light = new Light(level, partial);
        Vec3 cam = camera.getPosition();
        float floor = (float) (FLOOR_Y - cam.y);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Sink s = new Sink(b, stack.last().pose(), light, floor);

        wall(s, light);
        shell(s, light);
        beams(s, light);
        glow(s, light);
        lamps(s, light);
        oculus(s, light);

        BufferUploader.drawWithShader(b.end());
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    private static void shell(Sink s, Light l) {
        int radial = 30, around = 64;
        float sun = l.oculus();
        for (int i = 0; i < radial; i++) {
            float r0 = OCULUS + (WALL - OCULUS) * i / radial, r1 = OCULUS + (WALL - OCULUS) * (i + 1) / radial;
            float[] c0 = shellColour(r0, l, sun, 1), c1 = shellColour(r1, l, sun, 1);
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                // panels vary a little in tone, so the vault does not read as one flat sheet
                float k = 0.88f + 0.22f * hash(i, j, 4);
                s.vaultQuad(r0, r1, t0, t1, 0, scale(c0, k), scale(c1, k), 1, 1);
            }
        }
    }

    /** The vault's colour at radius r: dim ambient, brightened round the oculus by day. */
    private static float[] shellColour(float r, Light l, float sun, float k) {
        float lit = 0.28f * l.ambient + 1.2f * sun * (float) Math.exp(-Math.max(r - OCULUS, 0) / 900f);
        return new float[] {channel(SHELL, 0) * lit * k, channel(SHELL, 1) * lit * k, channel(SHELL, 2) * lit * k};
    }

    private static void beams(Sink s, Light l) {
        float sun = l.oculus();
        // radial ribs from the oculus to the rim
        int steps = 24;
        for (int rib = 0; rib < RIBS; rib++) {
            float th = (float) (Math.PI * 2 * rib / RIBS);
            for (int i = 0; i < steps; i++) {
                float r0 = OCULUS + (WALL - OCULUS) * i / steps, r1 = OCULUS + (WALL - OCULUS) * (i + 1) / steps;
                float w0 = 30 / r0, w1 = 30 / r1;
                float[] c0 = beamColour(shellColour(r0, l, sun, 1)), c1 = beamColour(shellColour(r1, l, sun, 1));
                s.vault(r0, th - w0, 6, c0, 1);
                s.vault(r1, th - w1, 6, c1, 1);
                s.vault(r1, th + w1, 6, c1, 1);
                s.vault(r0, th + w0, 6, c0, 1);
            }
        }
        // ring beams, and the oculus's own rim
        for (int ring = 0; ring <= RINGS; ring++) {
            float r = ring == 0 ? OCULUS : ring * RING_STEP;
            float[] c = beamColour(shellColour(r, l, sun, 1));
            int around = 128;
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                s.vaultQuad(r - 22, r + 22, t0, t1, 8, c, c, 1, 1);
            }
        }
    }

    private static float[] beamColour(float[] lit) {
        // beams are darker than the panels, but catch the same light
        float k = 0.55f;
        return new float[] {lit[0] * k + channel(BEAM, 0) * 0.15f, lit[1] * k + channel(BEAM, 1) * 0.15f, lit[2] * k + channel(BEAM, 2) * 0.15f};
    }

    /** The light each lamp row throws on the vault round it. */
    private static void glow(Sink s, Light l) {
        float[] g = rgb(GLOW);
        int around = 128;
        for (int ring = 1; ring <= RINGS; ring++) {
            float r = ring * RING_STEP + 40;
            if (r > WALL - 60) continue;
            float a = 0.32f * l.ring(ring - 1);
            if (a < 0.01f) continue;
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                s.vaultQuad(r - 90, r, t0, t1, 10, g, g, 0, a);
                s.vaultQuad(r, r + 90, t0, t1, 10, g, g, a, 0);
            }
        }
    }

    private static void lamps(Sink s, Light l) {
        float[] c = rgb(LAMP);
        for (int ring = 1; ring <= RINGS; ring++) {
            float r = ring * RING_STEP + 40;
            if (r > WALL - 60) continue;
            float on = l.ring(ring - 1);
            for (int j = 0; j < LAMPS_PER_RING; j++) {
                if (hash(ring, j, 7) >= on) continue;
                float th = (float) (Math.PI * 2 * (j + 0.5) / LAMPS_PER_RING), w = 9 / r;
                s.vaultQuad(r - 8, r + 8, th - w, th + w, 12, c, c, 1, 1);
            }
        }
    }

    private static void oculus(Sink s, Light l) {
        float sun = l.oculus();
        float[] eye = rgb(OCULUS_C);
        float[] dim = new float[] {0.04f, 0.05f, 0.07f};
        float[] c = new float[3];
        for (int i = 0; i < 3; i++) c[i] = dim[i] + (eye[i] - dim[i]) * Math.min(1, sun * 1.4f);
        int around = 48;
        for (int j = 0; j < around; j++) {
            float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
            s.vaultQuad(0, OCULUS - 22, t0, t1, 4, c, c, 1, 1);
            // the bloom round the eye
            s.vaultQuad(OCULUS, OCULUS + 700, t0, t1, 14, eye, eye, 0.55f * sun, 0);
        }
    }

    private static void wall(Sink s, Light l) {
        float amb = 0.35f * l.ambient + 0.05f;
        float[] wall = scale(rgb(WALL_C), amb), slab = scale(rgb(SLAB), amb), butt = scale(rgb(BUTTRESS), amb);
        float bottom = -900, top = RIM;
        int around = 96;
        for (int j = 0; j < around; j++) {
            float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
            s.wallQuad(t0, t1, bottom, top, 0, wall);
            for (float y = bottom + 60; y < top; y += 60) s.wallQuad(t0, t1, y - 4, y + 4, 2, slab);
        }
        int buttresses = Math.round((float) (Math.PI * 2 * WALL / 400));
        for (int i = 0; i < buttresses; i++) {
            float th = (float) (Math.PI * 2 * i / buttresses), w = 22 / WALL;
            s.wallQuad(th - w, th + w, bottom, top, 6, butt);
        }
        // windows only from just below the floor up: lower ones would always be behind the land
        if (windows == null) windows = buildWindows(-150, top);
        float lit = l.windowsLit();
        float[] warm = scale(rgb(0xFFD9A0), 1), cool = scale(rgb(0xA8D0FF), 1);
        for (int i = 0; i < windows.length; i += 4) {
            if (windows[i + 3] >= lit) continue;
            float th = windows[i], y = windows[i + 1], w = 8 / WALL;
            s.wallQuad(th - w, th + w, y - 10, y + 10, 4, windows[i + 2] < 0.7f ? warm : cool);
        }
    }

    private static float[] buildWindows(float bottom, float top) {
        int cols = Math.round((float) (Math.PI * 2 * WALL / 40));
        int rows = (int) ((top - bottom) / 60);
        float[] out = new float[cols * rows * 4];
        int n = 0;
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows; r++) {
                out[n++] = (float) (Math.PI * 2 * (c + 0.5) / cols);
                out[n++] = bottom + 30 + 60 * r;
                out[n++] = hash(c, r, 13);
                out[n++] = hash(c, r, 12);
            }
        }
        return out;
    }

    // ---- small maths ---------------------------------------------------------------------------------------------

    static float hash(int x, int z, int seed) {
        long h = (x * 374761393L + z * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static float channel(int rgb, int i) {
        return ((rgb >> (16 - 8 * i)) & 255) / 255f;
    }

    static float[] rgb(int c) {
        return new float[] {channel(c, 0), channel(c, 1), channel(c, 2)};
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }

    static boolean blind(Camera camera) {
        return camera.getEntity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS));
    }

    // ---- hooks ---------------------------------------------------------------------------------------------------

    /** Vanilla's overworld effects, but the sky is the vault while the indoor sky is on. */
    static final class Effects extends DimensionSpecialEffects.OverworldEffects {
        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, Camera camera,
                                 Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            if (!active(level)) return false;
            FogType fluid = camera.getFluidInCamera();
            if (fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA) return false;
            // thick fog and blindness show no sky at all, as in vanilla
            if (isFoggy || blind(camera)) return true;
            draw(level, partialTick, poseStack, camera);
            return true;
        }

        @Override
        public float[] getSunriseColor(float timeOfDay, float partialTicks) {
            // the sunrise band would tint the fog orange through the wall; the haze carries dusk instead
            return enabled() ? null : super.getSunriseColor(timeOfDay, partialTicks);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void effects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(new net.minecraft.resources.ResourceLocation("overworld"), new Effects());
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        /** The fog takes the vault's haze, so the land fades into the same air the wall stands in. */
        @SubscribeEvent
        public static void fogColour(ViewportEvent.ComputeFogColor event) {
            Minecraft mc = Minecraft.getInstance();
            if (!active(mc.level) || event.getCamera().getFluidInCamera() != FogType.NONE) return;
            if (blind(event.getCamera())) return;
            Light l = new Light(mc.level, (float) event.getPartialTick());
            float k = 0.85f;
            event.setRed(event.getRed() * (1 - k) + l.haze[0] * k);
            event.setGreen(event.getGreen() * (1 - k) + l.haze[1] * k);
            event.setBlue(event.getBlue() * (1 - k) + l.haze[2] * k);
        }
    }
}
