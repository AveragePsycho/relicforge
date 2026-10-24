package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.dome.Dome;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The overworld's indoor sky (rf163): the world stands inside a superstructure. Overhead is a vast ribbed vault,
 * kilometres up and kilometres across, with rings of lamps along its ring beams and a glowing oculus at the crown
 * where the sun should be; round the horizon, some fifteen kilometres off, the structure's wall rises out of a sea of
 * fog that hides its lower two thirds, floor upon floor of windows up to a lit cornice under the rim (rf166: the wall
 * was four times nearer and read as a room, not a world). Day and night
 * are its lighting: the oculus brightens and dims with the sun, the lamp rings wake one after another from the crown
 * outward at dawn and go out again from the edge inward at dusk, and at night a few lamps and the lit windows are
 * the stars. Everything is hazed by distance.
 *
 * <p>rf170: that grey vault is now only what the sky is drawn on. Its inner face is tiled with screens that pretend
 * to be the sky and get it wrong enough to tell ({@link SkyScreens}); the bare vault shows through only when they
 * glitch. The land keeps vanilla's colourful light, and its fog takes the screens' horizon.
 *
 * <p>Purely visual and client-side: the day cycle, skylight, crops, spawning and beds are untouched. It replaces
 * vanilla's overworld sky effects (Forge's registration is a plain map put) and falls back to the vanilla sky when
 * {@code indoorSky} is off in the client config, or in any other dimension that borrows the overworld's effects.
 * The vault is centred on the camera like any sky, so its wall stays on the horizon however far you travel.
 *
 * <p>rf333: when the server has the dome's wall up ({@link Dome}), the vault is fixed to the world instead, centred on
 * 0,0 and stretched to the wall's radius, so the wall it paints stands on the real one: walk out and the wall comes
 * to meet you, the fog bank at its foot thins away in the last few kilometres, and below the build limit the wall
 * is painted in the built wall's own pattern ({@link WallPaint}) wherever the blocks are past render distance.
 * It is drawn at its true size with its own far plane, so the view's bobbing moves it as it moves the land.
 *
 * <p>Built in real units round the camera and scaled down by {@link #K} to fit inside the far plane at any render
 * distance. The structure is convex seen from inside, so it is drawn painter's-order with no depth test.
 */
public final class IndoorSky {
    private IndoorSky() {}

    /** World units: the vault's crown above the floor, the wall's radius, the rim where vault meets wall. */
    static final float CROWN = 5200, WALL = 15000, RIM = 2400, FLOOR_Y = 63;
    /** Paraboloid curvature so the vault meets the wall at the rim. */
    static final float CURVE = WALL * WALL / (2 * (CROWN - RIM));
    /** The vault's pattern was laid out for a 3600 wall; S scales it to the real one, WS the wall's storeys. */
    static final float S = WALL / 3600, WS = S * 0.5f;
    static final float OCULUS = 380 * S, RING_STEP = 500 * S;
    static final int RIBS = 48, RINGS = 7, LAMPS_PER_RING = 192;
    /** The fog bank covers the wall to two thirds of the rim, billowing by this much either way. */
    static final float BANK = RIM * 2 / 3f, BILLOW = 0.15f;
    /** Scale from world units to sky units; the farthest point lands ~61 out, inside the smallest far plane. */
    static final float K = 0.004f;

    static final int SHELL = 0x4A4F57, BEAM = 0x26292E, WALL_C = 0x3E4148, SLAB = 0x2A2C31, BUTTRESS = 0x30333A;
    static final int LAMP = 0xFFF1D6, GLOW = 0xFFE7C0, OCULUS_C = 0xFFF6E4;
    static final int HAZE_DAY = 0xB9BDB6, HAZE_DUSK = 0x6A5A55, HAZE_NIGHT = 0x10141C;

    /** Lit windows in the wall: angle, height, warm or cool, and the hash that decides when it is lit. */
    private static float[] windows;

    static boolean enabled() {
        return ClientConfig.indoorSky();
    }

    public static boolean active(ClientLevel level) {
        return level != null && level.dimension() == Level.OVERWORLD && enabled();
    }

    // ---- the frame's lighting ------------------------------------------------------------------------------------

    /** Lighting for one frame, from the level's clock and weather. */
    static final class Light {
        float day, rain, moon;
        /** The sun's direction across the sky (east is +x), for the painted wall's shading (rf348). */
        float sunX, sunY;
        float[] haze = new float[3];
        float hazeLen, ambient;

        Light(Light o) {
            day = o.day;
            rain = o.rain;
            moon = o.moon;
            sunX = o.sunX;
            sunY = o.sunY;
            haze = o.haze.clone();
            hazeLen = o.hazeLen;
            ambient = o.ambient;
        }

        Light(ClientLevel level, float partial) {
            float angle = level.getTimeOfDay(partial);
            day = clamp((float) Math.cos(angle * Math.PI * 2) * 2 + 0.5f);
            rain = level.getRainLevel(partial);
            moon = level.getMoonBrightness();
            sunX = (float) -Math.sin(angle * Math.PI * 2);
            sunY = (float) Math.cos(angle * Math.PI * 2);
            float dusk = 4 * day * (1 - day);
            for (int i = 0; i < 3; i++) {
                float n = channel(HAZE_NIGHT, i), d = channel(HAZE_DAY, i), u = channel(HAZE_DUSK, i);
                float c = n + (d - n) * day;
                c = c + (u - c) * dusk * 0.55f;
                haze[i] = c * (1 - 0.25f * rain);
            }
            hazeLen = WALL / (1.6f - 0.35f * day) * (1 - 0.2f * rain);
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
            return (0.12f + 0.3f * (1 - day)) * 0.45f;
        }

        /** The fog bank's colour: the haze, a little brighter, and faintly lit by the windows at night. */
        float[] bank() {
            float[] b = new float[3];
            float night = 1 - day;
            for (int i = 0; i < 3; i++) b[i] = clamp(Math.max(haze[i] * (1.08f + 0.17f * night), channel(0x252B37, i) * night));
            return b;
        }
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    /** One frame's vertex sink: positions in world units round the camera, hazed by distance, scaled by K. */
    static final class Sink {
        final BufferBuilder b;
        final Matrix4f pose;
        final Light light;
        final float floor;
        /** rf333, a dome fixed to the world: where the camera stands (world x, z), the dome's stretch, and whether
         * the fog bank thins near the camera. */
        float hx, hz, hs = 1;
        boolean fade;

        Sink(BufferBuilder b, Matrix4f pose, Light light, float floor) {
            this.b = b;
            this.pose = pose;
            this.light = light;
            this.floor = floor;
        }

        Sink from(double camX, double camZ, float spread) {
            hx = (float) camX;
            hz = (float) camZ;
            hs = spread;
            return this;
        }

        void v(float x, float y, float z, float r, float g, float bl, float a) {
            float dx = x * hs - hx, dz = z * hs - hz;
            float d = (float) Math.sqrt(dx * dx + y * y + dz * dz);

            float f = 1 - (float) Math.exp(-d / light.hazeLen);
            float[] h = light.haze;
            b.vertex(pose, x * K, y * K, z * K)
                    .color(clamp(r * (1 - f) + h[0] * f), clamp(g * (1 - f) + h[1] * f), clamp(bl * (1 - f) + h[2] * f), a)
                    .endVertex();
        }

        /** A vertex with no haze, for the fog itself. */
        void raw(float x, float y, float z, float r, float g, float bl, float a) {
            if (fade) a *= near(x * hs - hx, z * hs - hz, hs);
            b.vertex(pose, x * K, y * K, z * K).color(clamp(r), clamp(g), clamp(bl), a).endVertex();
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
            float r = WALL - inset * WS;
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

    // ---- fixed to the world (rf333) -------------------------------------------------------------------------------

    /** Whether the dome stands on the world (the server's wall is up) rather than travelling with the camera. */
    static boolean anchored() {
        return Dome.clientWall();
    }

    /** How much the dome is stretched across to reach the wall's radius (heights stay as they are). */
    static float spread() {
        return anchored() ? Dome.clientRadius() / WALL : 1;
    }

    /** The fog bank is gone within this far of the camera and whole past {@code BANK_FULL}, so you can walk up to the wall. */
    static final float BANK_GONE = 1500, BANK_FULL = 6000;

    static float near(float dx, float dz, float spread) {
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        return clamp((d - BANK_GONE * spread) / ((BANK_FULL - BANK_GONE) * spread));
    }

    /**
     * The view for the dome's geometry, which is built round its floor in sky units. Travelling with the camera, only
     * the camera's height is a translation. Fixed to the world, it is moved to 0,0, stretched to the wall's radius and
     * drawn at its true size, in blocks (rf334): the view's bobbing is a translation in blocks, and on a dome shrunk to
     * sky units each step shook the whole sky by hundreds of blocks' worth. Its own far plane ({@link #pushProjection})
     * makes room.
     */
    static Matrix4f pose(Matrix4f view, Camera camera) {
        net.minecraft.world.phys.Vec3 c = camera.getPosition();
        float floor = (float) (FLOOR_Y - c.y);
        if (!anchored()) return new Matrix4f(view).translate(0, floor * K, 0);
        float spread = spread();
        return new Matrix4f(view).scale(1 / K).translate((float) (-c.x * K), floor * K, (float) (-c.z * K)).scale(spread, 1, spread);
    }

    /**
     * Swaps in the same projection (bobbing and all) with a far plane past the far side of the dome at its true size.
     * Nothing in the sky is depth tested, so the depth range doesn't matter.
     */
    static void pushProjection() {
        RenderSystem.backupProjectionMatrix();
        float far = Minecraft.getInstance().gameRenderer.getDepthFar();
        Matrix4f swap = new Matrix4f().perspective(1, 1, 0.05f, 1_000_000f).mul(new Matrix4f().perspective(1, 1, 0.05f, far).invert());
        RenderSystem.setProjectionMatrix(swap.mul(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting());
    }

    static void popProjection() {
        RenderSystem.restoreProjectionMatrix();
    }

    /** Whether the screens are showing the bare vault this frame. */
    static boolean bare(ClientLevel level, float partial) {
        SkyScreens.Events.Glitch g = SkyScreens.Events.glitch;
        return g != null && g.bare(level.getGameTime() + partial);
    }

    /**
     * The bare vault, baked round the dome's floor and rebuilt only when the light has moved on a step (the clock,
     * rain, the moon), not every frame: it is some ten thousand quads. The camera's height is a translation.
     */
    private static VertexBuffer bareVb;
    private static long bareKey = Long.MIN_VALUE;

    /** The light, in the steps the baked vault follows. */
    private static long bareKey(Light l) {
        return Math.round(l.day * 400) * 10_000L + Math.round(l.rain * 40) * 100L + Math.round(l.moon * 8);
    }

    static void draw(ClientLevel level, float partial, PoseStack stack, Camera camera) {
        Light light = new Light(level, partial);
        if (!bare(level, partial)) {
            SkyScreens.draw(level, partial, stack.last().pose(), camera, light);
            return;
        }
        boolean anchored = anchored();
        net.minecraft.world.phys.Vec3 cam = camera.getPosition();
        long key = bareKey(light);
        // fixed to the world, the haze is baked from where you stand: baked again as you travel
        if (anchored) key = key * 31 + Math.floorDiv((long) cam.x, 256) * 1_000_003L + Math.floorDiv((long) cam.z, 256) + Dome.clientRadius() * 7L;
        if (bareVb == null || key != bareKey) {
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Sink s = new Sink(b, new Matrix4f(), light, 0);
            if (anchored) s.from(cam.x, cam.z, spread());
            wall(s, light);
            if (!anchored) bank(s, light.bank());
            shell(s, light);
            beams(s, light);
            glow(s, light);
            lamps(s, light);
            oculus(s, light);
            if (bareVb == null) bareVb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            bareVb.bind();
            bareVb.upload(b.end());
            VertexBuffer.unbind();
            bareKey = key;
        }
        Matrix4f pose = pose(stack.last().pose(), camera);

        RenderSystem.depthMask(false);
        SkyShaders.depthOff();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        bareVb.bind();
        bareVb.drawWithShader(pose, RenderSystem.getProjectionMatrix(), SkyShaders.color());
        VertexBuffer.unbind();
        // the painted band doesn't glitch with the screens (rf335)
        WallPaint.band(pose, cam, anchored, anchored ? level.getMaxBuildHeight() - FLOOR_Y : 0, light, light.haze);
        if (!anchored) {
            // and the fog bank back in front of it
            RenderSystem.setShader(SkyShaders::color);
            BufferBuilder fb = Tesselator.getInstance().getBuilder();
            fb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            bankInto(fb, pose, 0, light.bank());
            com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(fb.end());
        }
        if (anchored) {
            // the built wall's base, then the fog bank, thinning round you
            WallPaint.draw(level, pose, camera, light, light.haze);
            drawBankNear(pose, light.bank(), cam);
        }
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
        float lit = 0.28f * l.ambient + 1.2f * sun * (float) Math.exp(-Math.max(r - OCULUS, 0) / (900f * S));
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
                float w0 = 30 * S / r0, w1 = 30 * S / r1;
                float[] c0 = beamColour(shellColour(r0, l, sun, 1)), c1 = beamColour(shellColour(r1, l, sun, 1));
                s.vault(r0, th - w0, 6 * S, c0, 1);
                s.vault(r1, th - w1, 6 * S, c1, 1);
                s.vault(r1, th + w1, 6 * S, c1, 1);
                s.vault(r0, th + w0, 6 * S, c0, 1);
            }
        }
        // ring beams, and the oculus's own rim
        for (int ring = 0; ring <= RINGS; ring++) {
            float r = ring == 0 ? OCULUS : ring * RING_STEP;
            float[] c = beamColour(shellColour(r, l, sun, 1));
            int around = 128;
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                s.vaultQuad(r - 22 * S, r + 22 * S, t0, t1, 8 * S, c, c, 1, 1);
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
            float r = ring * RING_STEP + 40 * S;
            if (r > WALL - 60 * S) continue;
            float a = 0.32f * l.ring(ring - 1);
            if (a < 0.01f) continue;
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                s.vaultQuad(r - 90 * S, r, t0, t1, 10 * S, g, g, 0, a);
                s.vaultQuad(r, r + 90 * S, t0, t1, 10 * S, g, g, a, 0);
            }
        }
    }

    private static void lamps(Sink s, Light l) {
        float[] c = rgb(LAMP);
        for (int ring = 1; ring <= RINGS; ring++) {
            float r = ring * RING_STEP + 40 * S;
            if (r > WALL - 60 * S) continue;
            float on = l.ring(ring - 1);
            for (int j = 0; j < LAMPS_PER_RING; j++) {
                if (hash(ring, j, 7) >= on) continue;
                float th = (float) (Math.PI * 2 * (j + 0.5) / LAMPS_PER_RING), w = 9 * S / r;
                s.vaultQuad(r - 8 * S, r + 8 * S, th - w, th + w, 12 * S, c, c, 1, 1);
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
            s.vaultQuad(0, OCULUS - 22 * S, t0, t1, 4 * S, c, c, 1, 1);
            // the bloom round the eye
            s.vaultQuad(OCULUS, OCULUS + 700 * S, t0, t1, 14 * S, eye, eye, 0.55f * sun, 0);
        }
    }

    private static void wall(Sink s, Light l) {
        // the wall stands in its own shadow, darker than the vault it holds up
        float amb = (0.35f * l.ambient + 0.05f) * 0.6f;
        float[] wall = scale(rgb(WALL_C), amb), slab = scale(rgb(SLAB), amb), butt = scale(rgb(BUTTRESS), amb);
        float bottom = -2000, top = RIM, storey = 60 * WS;
        int around = 96;
        for (int j = 0; j < around; j++) {
            float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
            s.wallQuad(t0, t1, bottom, top, 0, wall);
            for (float y = bottom + storey; y < top; y += storey) s.wallQuad(t0, t1, y - 4 * WS, y + 4 * WS, 2, slab);
        }
        int buttresses = Math.round((float) (Math.PI * 2 * WALL / (400 * WS)));
        for (int i = 0; i < buttresses; i++) {
            float th = (float) (Math.PI * 2 * i / buttresses), w = 22 * WS / WALL;
            s.wallQuad(th - w, th + w, bottom, top, 6, butt);
        }
        // windows only where the fog bank thins: lower ones are always hidden in it
        if (windows == null) {
            float from = bottom + storey * (float) Math.ceil((BANK * (0.5f - BILLOW) - bottom) / storey);
            windows = buildWindows(from, top - 75 * WS, storey);
        }
        float lit = l.windowsLit();
        float[] warm = scale(rgb(0xFFD9A0), 1), cool = scale(rgb(0xA8D0FF), 1);
        for (int i = 0; i < windows.length; i += 4) {
            if (windows[i + 3] >= lit) continue;
            float th = windows[i], y = windows[i + 1], w = 8 * WS / WALL;
            s.wallQuad(th - w, th + w, y - 10 * WS, y + 10 * WS, 4, windows[i + 2] < 0.7f ? warm : cool);
        }
        // a lit cornice under the rim, so the wall's crown reads against the haze
        float c0 = top - 70 * WS, c1 = top - 25 * WS;
        float[] dark = scale(rgb(0x1A1C20), 1);
        for (int j = 0; j < around; j++) {
            float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
            s.wallQuad(t0, t1, c0, c1, 6, dark);
        }
        float[] bead = scale(rgb(LAMP), Math.min(1, 1.6f * Math.max(l.ring(RINGS - 1), 0.35f)));
        int beads = Math.round((float) (Math.PI * 2 * WALL / (80 * WS)));
        for (int i = 0; i < beads; i++) {
            float th = (float) (Math.PI * 2 * (i + 0.5) / beads), w = 26 * WS / WALL;
            s.wallQuad(th - w, th + w, c0, c1, 8, bead);
        }
    }

    /**
     * The sea of fog round the wall's foot: opaque up to half the bank's height, thinning to nothing at its top,
     * which billows along the horizon. Drawn unhazed in the haze's own colour, so the land's fog runs into it.
     */
    static void bankInto(BufferBuilder b, Matrix4f pose, float floor, float[] c) {
        bank(new Sink(b, pose, null, floor), c);
    }

    /** rf333: the bank on a dome fixed to the world, thinning to nothing round the camera. */
    private static final CachedMesh BANK_NEAR = new CachedMesh();
    private static final Matrix4f IDENTITY = new Matrix4f();

    /**
     * The fog bank thinning round you, kept on the GPU (rf361) and rebuilt as you move, in the painted wall's steps.
     * The shader is set and the mesh drawn here.
     */
    static void drawBankNear(Matrix4f pose, float[] c, net.minecraft.world.phys.Vec3 cam) {
        double step = WallPaint.camStep(cam, com.jams.relicforge.dome.Dome.clientRadius());
        net.minecraft.world.phys.Vec3 at = new net.minecraft.world.phys.Vec3(
                Math.round(cam.x / step) * step, 0, Math.round(cam.z / step) * step);
        int[] key = {(int) step, (int) Math.round(at.x / step), (int) Math.round(at.z / step),
                CachedMesh.q(c[0], 1 / 256.0), CachedMesh.q(c[1], 1 / 256.0), CachedMesh.q(c[2], 1 / 256.0),
                CachedMesh.q(spread(), 1 / 4096.0)};
        BANK_NEAR.draw(key, DefaultVertexFormat.POSITION_COLOR, b -> bankNear(b, IDENTITY, c, at), pose, SkyShaders::color);
    }

    static void bankNear(BufferBuilder b, Matrix4f pose, float[] c, net.minecraft.world.phys.Vec3 cam) {
        Sink s = new Sink(b, pose, null, 0).from(cam.x, cam.z, spread());
        s.fade = true;
        bank(s, c);
    }

    private static void bank(Sink s, float[] c) {
        int around = 360, rows = 6;
        float r = WALL * 0.97f, bottom = -2000;
        for (int j = 0; j < around; j++) {
            float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
            float h0 = BANK * (1 + BILLOW * (2 * billow(t0) - 1)), h1 = BANK * (1 + BILLOW * (2 * billow(t1) - 1));
            float x0 = r * (float) Math.cos(t0), z0 = r * (float) Math.sin(t0);
            float x1 = r * (float) Math.cos(t1), z1 = r * (float) Math.sin(t1);
            // the solid lower half
            s.raw(x0, s.floor + bottom, z0, c[0], c[1], c[2], 1);
            s.raw(x0, s.floor + h0 * 0.5f, z0, c[0], c[1], c[2], 1);
            s.raw(x1, s.floor + h1 * 0.5f, z1, c[0], c[1], c[2], 1);
            s.raw(x1, s.floor + bottom, z1, c[0], c[1], c[2], 1);
            // the thinning upper half, smoothstepped
            for (int k = 0; k < rows; k++) {
                float f0 = (float) k / rows, f1 = (float) (k + 1) / rows;
                float a0 = 1 - smooth(f0), a1 = 1 - smooth(f1);
                float y00 = h0 * (0.5f + 0.5f * f0), y01 = h0 * (0.5f + 0.5f * f1);
                float y10 = h1 * (0.5f + 0.5f * f0), y11 = h1 * (0.5f + 0.5f * f1);
                s.raw(x0, s.floor + y00, z0, c[0], c[1], c[2], a0);
                s.raw(x0, s.floor + y01, z0, c[0], c[1], c[2], a1);
                s.raw(x1, s.floor + y11, z1, c[0], c[1], c[2], a1);
                s.raw(x1, s.floor + y10, z1, c[0], c[1], c[2], a0);
            }
        }
    }

    /** 0..1 along the horizon: slow swells with smaller billows on them. */
    static float billow(float th) {
        return 0.6f * loopNoise(th, 75, 31) + 0.4f * loopNoise(th, 251, 32);
    }

    /** Smooth value noise round the circle with {@code cells} cells, so it meets itself at 2*pi without a seam. */
    static float loopNoise(float th, int cells, int seed) {
        float x = (float) (th / (Math.PI * 2)) * cells;
        int i = (int) Math.floor(x);
        float f = smooth(x - i);
        float a = hash(Math.floorMod(i, cells), 0, seed), b = hash(Math.floorMod(i + 1, cells), 0, seed);
        return a + (b - a) * f;
    }

    static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    private static float[] buildWindows(float bottom, float top, float storey) {
        int cols = Math.round((float) (Math.PI * 2 * WALL / (40 * WS)));
        int rows = (int) ((top - bottom) / storey);
        float[] out = new float[cols * rows * 4];
        int n = 0;
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows; r++) {
                out[n++] = (float) (Math.PI * 2 * (c + 0.5) / cols);
                out[n++] = bottom + storey * (r + 0.5f);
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
            // under a shader pack it is drawn over the finished picture instead (rf338), and the pack's sky stays out
            if (SkyShaders.afterPack()) return true;
            drawSky(level, partialTick, poseStack, camera);
            return true;
        }

        static void drawSky(ClientLevel level, float partialTick, PoseStack poseStack, Camera camera) {
            // the finale's far body stands well past the sky's usual far plane
            boolean swap = anchored() || com.jams.relicforge.core.archivist.ArchivistClient.stage().atLeast(com.jams.relicforge.core.archivist.Stage.PRELUDE);
            if (swap) pushProjection();
            try {
                draw(level, partialTick, poseStack, camera);
            } finally {
                if (swap) popProjection();
            }
            // a Starchart bearer's real stars, shining through the screens (cornerstone 37)
            com.jams.relicforge.client.star.ClientStars.overDome(level, partialTick, poseStack, bare(level, partialTick));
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

        /** Leaving a server forgets its wall: the next one says its own. */
        @SubscribeEvent
        public static void loggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
            Dome.setClient(false, 15000);
        }

        /** rf338: under a shader pack, the sky goes on after the pack has drawn the world ({@link SkyShaders}). */
        @SubscribeEvent
        public static void afterPack(net.minecraftforge.client.event.RenderLevelStageEvent event) {
            if (event.getStage() != net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (!active(level) || !SkyShaders.afterPack()) return;
            FogType fluid = event.getCamera().getFluidInCamera();
            if (fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA) return;
            SkyShaders.overlay(event, (stack, camera, partial) -> Effects.drawSky(level, partial, stack, camera));
        }

        /** The fog takes the vault's haze, so the land fades into the same air the wall stands in. */
        @SubscribeEvent
        public static void fogColour(ViewportEvent.ComputeFogColor event) {
            Minecraft mc = Minecraft.getInstance();
            if (!active(mc.level) || event.getCamera().getFluidInCamera() != FogType.NONE) return;
            if (blind(event.getCamera())) return;
            float partial = (float) event.getPartialTick();
            Light l = new Light(mc.level, partial);
            // under the screens the land's fog takes their horizon; under the bare vault, its grey haze
            float[] c = bare(mc.level, partial) ? l.haze : new SkyScreens.Palette(l).horizon();
            float k = bare(mc.level, partial) ? 0.85f : 0.6f;
            event.setRed(event.getRed() * (1 - k) + c[0] * k);
            event.setGreen(event.getGreen() * (1 - k) + c[1] * k);
            event.setBlue(event.getBlue() * (1 - k) + c[2] * k);
        }
    }
}
