package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.client.sky.SkyShaders;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideClient;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The sky inside the Archivist ({@code relicforge:witness}, blight/archivist-inside-design.md I2A): standing on ring
 * one, its band runs off both ways and arches up overhead until it meets itself, rings two and three cross the sky
 * inside it and the sun-eye hangs in the middle, looking down. Painted by {@link InsideView} from the game's own
 * {@link WitnessMesh} as the approved previews were: ring one's districts gold and its great eyes open as the fight
 * inside has them ({@link InsideClient}), rings two and three the Blight's and sealed until they are fought.
 *
 * <p>The body is some 60k quads at the detail the inside needs, so it is built and sorted off the render thread and
 * kept on the GPU, rebuilt as often as the worker keeps up (up to every tick, at the game time a tick or so ahead, so
 * its rings turn and its seams pulse smoothly); between builds the last one is turned about ring one's axis by how far
 * you have walked round from where it was built (on the ring copy nearest you, since the band repeats every
 * {@link RingPlan#LEN} blocks), so the band ahead and the horizon move with you instead of sliding and snapping. The dark behind it and the
 * haze low over the horizon are a few hundred quads drawn each frame. The blocks fog into the same haze.
 */
public final class InsideSky {
    private InsideSky() {}

    /** The sky's far plane: past the farthest of the body (some 1,500 blocks off at the most). */
    static final float FAR = 6000;
    /**
     * How often the body is rebuilt at the most, ticks (as soon as the last build is up, so it moves as smoothly as the
     * worker keeps up); how far you may move before it is rebuilt for where you stand, blocks.
     */
    static final double EVERY = 1;
    static final double MOVE = 12, MOVE_ACROSS = 16, MOVE_UP = 8;
    /** Builds are asked for this far ahead, ticks, as one is drawn a tick or two after it was asked for. */
    static final double AHEAD = 1.5;

    static final class Effects extends DimensionSpecialEffects {
        Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            float[] h = InsideView.HAZE;
            return new Vec3(h[0], h[1], h[2]);
        }

        @Override
        public boolean isFoggyAt(int x, int y) {
            return false;
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, Camera camera,
                                 Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            if (!SkyShaders.afterPack()) safeDraw(level, partialTick, poseStack, camera, true);
            return true;
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY,
                                    double camZ, Matrix4f projectionMatrix) {
            return true;
        }

        @Override
        public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture, double camX,
                                         double camY, double camZ) {
            return true;
        }

        @Override
        public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
            return true;
        }
    }

    // ---- the body, built off the render thread ---------------------------------------------------------------------

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Relicforge inside sky");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    /** The worker's own: its builder is begun again only once the render thread has uploaded (and so freed) the last. */
    private static final BufferBuilder WORK_BUFFER = new BufferBuilder(1 << 21);
    private static final SkyQuads WORK_QUADS = new SkyQuads();

    /** What a build was asked for. */
    private record Ask(int ring, double x, double eyeH, double z, double time, int clean, int eyes, float cut) {
        boolean stale(Ask now) {
            return now.ring != ring || now.clean != clean || now.eyes != eyes || Math.abs(now.cut - cut) > 4 || now.time - time >= EVERY || now.time < time - 2 * AHEAD
                    || Math.abs(near(now.x) - now.x) > MOVE || Math.abs(now.z - z) > MOVE_ACROSS || Math.abs(now.eyeH - eyeH) > MOVE_UP;
        }

        /** This build's x on the copy of the ring nearest {@code cx}. */
        double near(double cx) {
            return x + Bands.len(ring) * Math.rint((cx - x) / Bands.len(ring));
        }
    }

    /** A finished build, waiting for the render thread to upload it. */
    private record Built(Ask ask, BufferBuilder.RenderedBuffer buffer) {}

    private static volatile Built ready;
    /** Render thread only: a build is out (asked and not yet uploaded). */
    private static boolean building;
    private static Ask asked, shown;
    private static VertexBuffer body;
    private static boolean bodyEmpty = true;

    /** Starts a build if the shown one has gone stale and none is out; uploads one that has finished. */
    private static void keep(Ask now) {
        Built b = ready;
        if (b != null) {
            ready = null;
            if (b.buffer == null) {
                bodyEmpty = true;
            } else if (b.buffer.isEmpty()) {
                b.buffer.release();
                bodyEmpty = true;
            } else {
                if (body == null) body = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                body.bind();
                body.upload(b.buffer);
                VertexBuffer.unbind();
                bodyEmpty = false;
            }
            shown = b.ask;
            building = false;
        }
        if (building || failed) return;
        Ask against = asked != null ? asked : shown;
        if (against != null && !against.stale(now)) return;
        building = true;
        asked = now;
        WORKER.execute(() -> {
            try {
                ready = new Built(now, build(now));
            } catch (RuntimeException | LinkageError e) {
                failed = true;
                RelicForge.LOGGER.error("Relicforge: the sky inside the Archivist failed to build; leaving it dark", e);
                ready = new Built(now, null);
            }
        });
    }

    /** The body for {@code a}, in blocks round (a.x, the floor's surface, 0), farthest from the eye first. */
    private static BufferBuilder.RenderedBuffer build(Ask a) {
        WitnessMesh.Look l = InsideView.look(a.time, a.clean, a.eyes);
        BufferBuilder b = WORK_BUFFER;
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        InsideView.paint(l, Bands.meshRing(a.ring), Bands.meshF(a.ring, a.x), (float) a.eyeH, (float) a.z, a.cut, WORK_QUADS,
                (x, y, z, r, g, bl, al) -> b.vertex(x, y, z).color(clamp(r), clamp(g), clamp(bl), clamp(al)).endVertex());
        return b.end();
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** Set when drawing failed once: the sky is left dark rather than taking the game down with it. */
    private static volatile boolean failed;

    static void safeDraw(ClientLevel level, float partial, PoseStack stack, Camera camera, boolean ownDepth) {
        try {
            draw(level, partial, stack, camera, ownDepth);
        } catch (RuntimeException | LinkageError e) {
            if (!failed) RelicForge.LOGGER.error("Relicforge: the sky inside the Archivist failed to draw; leaving it dark", e);
            failed = true;
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            if (b.building()) b.end().release();
            VertexBuffer.unbind();
        }
    }

    /** Where the blocks' fog ends, and so where the painted ground is cut and bent to meet it. */
    static float cut() {
        return Math.min(InsideView.FOG1, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16f);
    }

    static void draw(ClientLevel level, float partial, PoseStack stack, Camera camera, boolean ownDepth) {
        Vec3 cam = camera.getPosition();
        double time = level.getGameTime() + partial + AHEAD;
        double eyeH = Math.max(-16, Math.min(400, cam.y - (RingPlan.FLOOR + 1)));
        // which ring you stand on (bands lie side by side across z), and where across it
        int ring = Math.max(1, Bands.ring(cam.z));
        double across = cam.z - Bands.middle(ring);
        if (!failed) keep(new Ask(ring, cam.x, eyeH, Math.max(-240, Math.min(240, across)), time, InsideClient.cleanMask(),
                InsideClient.eyeMask(), cut()));
        Matrix4f view = new Matrix4f(stack.last().pose());
        pushProjection();
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            SkyShaders.depthOff();
            RenderSystem.setShader(SkyShaders::color);
            // the dark round the body, lit warm toward the core overhead
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            background(b, view);
            BufferUploader.drawWithShader(b.end());
            // the body, built farthest first
            if (!bodyEmpty && body != null && shown != null) {
                if (ownDepth) {
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(515);
                    RenderSystem.depthMask(true);
                }
                // walked on from where it was built: ring one curves up under you, so the body turns about ring one's
                // axis (the core, R over the floor) rather than sliding, and the horizon keeps up with you
                double r = WitnessMesh.floorR(Bands.meshRing(shown.ring)) * InsideView.K;
                float turn = (float) ((cam.x - shown.near(cam.x)) / r);
                Matrix4f pose = new Matrix4f(view).translate(0, (float) (RingPlan.FLOOR + 1 - cam.y), (float) (Bands.middle(shown.ring) - cam.z))
                        .translate(0, (float) r, 0).rotateZ(-turn).translate(0, (float) -r, 0);
                body.bind();
                body.drawWithShader(pose, RenderSystem.getProjectionMatrix(), SkyShaders.color());
                VertexBuffer.unbind();
            }
            // the haze low over the horizon, over everything the sky paints
            RenderSystem.depthMask(false);
            SkyShaders.depthOff();
            RenderSystem.setShader(SkyShaders::color);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            haze(b, view);
            BufferUploader.drawWithShader(b.end());
        } finally {
            popProjection();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(515);
            // the sky's own depth is in another projection's terms: clear it before the world is drawn
            if (ownDepth) RenderSystem.clear(256, Minecraft.ON_OSX);
        }
    }

    /** A sphere round the camera coloured as {@link InsideView#background} has it. */
    static void background(BufferBuilder b, Matrix4f view) {
        float r = FAR * 0.6f;
        int rows = 16, cols = 32;
        for (int i = 0; i < rows; i++) {
            double p0 = -Math.PI / 2 + Math.PI * i / rows, p1 = -Math.PI / 2 + Math.PI * (i + 1) / rows;
            for (int j = 0; j < cols; j++) {
                double a0 = Math.PI * 2 * j / cols, a1 = Math.PI * 2 * (j + 1) / cols;
                dir(b, view, r, p0, a0, null);
                dir(b, view, r, p0, a1, null);
                dir(b, view, r, p1, a1, null);
                dir(b, view, r, p1, a0, null);
            }
        }
    }

    /** The haze: a band round the camera from straight down up to {@link InsideView#HAZE_EL}, fading out as it climbs. */
    static void haze(BufferBuilder b, Matrix4f view) {
        float r = FAR * 0.5f;
        float[] els = {-90, -20, -6, 0, InsideView.HAZE_EL - 4, InsideView.HAZE_EL - 3, InsideView.HAZE_EL - 2, InsideView.HAZE_EL - 1, InsideView.HAZE_EL};
        int cols = 48;
        for (int i = 0; i + 1 < els.length; i++) {
            double p0 = Math.toRadians(els[i]), p1 = Math.toRadians(els[i + 1]);
            float[] h0 = {InsideView.haze(els[i])}, h1 = {InsideView.haze(els[i + 1])};
            for (int j = 0; j < cols; j++) {
                double a0 = Math.PI * 2 * j / cols, a1 = Math.PI * 2 * (j + 1) / cols;
                dir(b, view, r, p0, a0, h0);
                dir(b, view, r, p0, a1, h0);
                dir(b, view, r, p1, a1, h1);
                dir(b, view, r, p1, a0, h1);
            }
        }
    }

    /** A vertex {@code r} off along (pitch, yaw): the haze's colour at {@code alpha[0]}, or the dark's colour there. */
    private static void dir(BufferBuilder b, Matrix4f view, float r, double pitch, double yaw, float[] alpha) {
        float dx = (float) (Math.cos(pitch) * Math.cos(yaw)), dy = (float) Math.sin(pitch), dz = (float) (Math.cos(pitch) * Math.sin(yaw));
        float[] c = alpha != null ? InsideView.HAZE : InsideView.background(dx, dy, dz);
        b.vertex(view, dx * r, dy * r, dz * r).color(clamp(c[0]), clamp(c[1]), clamp(c[2]), alpha != null ? clamp(alpha[0]) : 1f).endVertex();
    }

    /** Swaps the frame's projection for the same one with a far plane past the farthest of the body. */
    static void pushProjection() {
        RenderSystem.backupProjectionMatrix();
        float far = Minecraft.getInstance().gameRenderer.getDepthFar();
        Matrix4f swap = new Matrix4f().perspective(1, 1, 0.5f, FAR).mul(new Matrix4f().perspective(1, 1, 0.05f, far).invert());
        RenderSystem.setProjectionMatrix(swap.mul(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting());
    }

    static void popProjection() {
        RenderSystem.restoreProjectionMatrix();
    }

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static boolean here(ClientLevel level) {
        return level != null && level.effects() instanceof Effects;
    }

    // ---- hooks ------------------------------------------------------------------------------------------------------

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        /** Under a shader pack it is drawn over the finished picture instead (as every Relicforge sky is, rf338). */
        @SubscribeEvent
        public static void afterPack(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            ClientLevel level = Minecraft.getInstance().level;
            if (!here(level) || !SkyShaders.afterPack()) return;
            SkyShaders.overlay(event, (stack, camera, partial) -> safeDraw(level, partial, stack, camera, false));
        }

        /** The blocks fade into the haze from 80 blocks and are gone by 200 (or the render distance), where the paint takes over. */
        @SubscribeEvent
        public static void fog(ViewportEvent.RenderFog event) {
            if (!here(Minecraft.getInstance().level) || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
            if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
            // never further than the game would fog (blindness, darkness, a short render distance)
            float far = Math.min(event.getFarPlaneDistance(), cut());
            event.setFarPlaneDistance(far);
            event.setNearPlaneDistance(Math.min(InsideView.FOG0, far * 0.4f));
            event.setCanceled(true);
        }

        @SubscribeEvent
        public static void fogColour(ViewportEvent.ComputeFogColor event) {
            if (!here(Minecraft.getInstance().level) || event.getCamera().getFluidInCamera() != FogType.NONE) return;
            float[] h = InsideView.HAZE;
            event.setRed(h[0]);
            event.setGreen(h[1]);
            event.setBlue(h[2]);
        }

        @SubscribeEvent
        public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            // a build still out lands in ready and is dropped with the rest next time
            shown = null;
            asked = null;
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void effects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(RelicForge.id("witness"), new Effects());
        }
    }
}
