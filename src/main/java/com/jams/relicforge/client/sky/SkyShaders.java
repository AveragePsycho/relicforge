package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ShaderPacks;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.io.IOException;

/**
 * The shaders Relicforge's skies draw with, and how they get past a shader pack (rf337, rf338).
 *
 * <p>Without a pack they are vanilla's own, drawn in the sky's usual place. A pack swaps vanilla's sky shaders for its
 * own sky programs, which throw our colours away, and Oculus masks out colour and depth for any other shader while the
 * pack draws the world, so a mod's own shader draws nothing at all (rf337 found this the hard way). So under a pack
 * the skies stand aside in the sky pass and are drawn afterwards instead ({@link #overlay}), at Forge's
 * {@code AFTER_LEVEL} stage: the pack has finished by then, its picture is in Minecraft's main framebuffer and its
 * depth is the main depth buffer. Our own copies of the two sky shaders ({@code relicforge:sky_color},
 * {@code sky_tex}) pin the sky's depth to the far plane, so with the depth test on it lands only where nothing else
 * was drawn; with Distant Horizons they also skip pixels where an LOD was drawn, read from DH's depth texture. The
 * picture is already tone-mapped by then, so the colours go in as they are, nudged by {@code shaderSkyContrast} and
 * {@code shaderSkyBrightness} to sit with the pack's look.
 */
public final class SkyShaders {
    private SkyShaders() {}

    private static ShaderInstance color, tex;
    /** True while a sky is being drawn over a shader pack's finished picture. */
    private static boolean overlay;
    /**
     * The frame's view (the camera's turn), kept from the {@code AFTER_SKY} stage. Forge 1.20.1 hands
     * {@code AFTER_LEVEL} the wrong pose stack (the projection's, with the view bob and no camera turn), which
     * stuck the overlaid sky to the screen.
     */
    private static Matrix4f view;
    private static long viewFrame = -1;

    /** For flat-coloured sky quads ({@code POSITION_COLOR}). */
    public static ShaderInstance color() {
        return pick(color, GameRenderer.getPositionColorShader());
    }

    /** For textured sky quads ({@code POSITION_TEX_COLOR}). */
    public static ShaderInstance tex() {
        return pick(tex, GameRenderer.getPositionTexColorShader());
    }

    private static ShaderInstance pick(ShaderInstance own, ShaderInstance vanilla) {
        if (own == null || !overlay) return vanilla;
        own.safeGetUniform("SkyGamma").set((float) ClientConfig.shaderSkyContrast());
        own.safeGetUniform("SkyGain").set((float) ClientConfig.shaderSkyBrightness());
        own.safeGetUniform("SkyOverlay").set(1f);
        int dh = DhDepth.texture();
        own.safeGetUniform("UseDh").set(dh > 0 ? 1f : 0f);
        if (dh > 0) own.setSampler("DhDepth", dh);
        return own;
    }

    /**
     * Where the skies would turn the depth test off: drawn over a pack's picture, it is on instead, and the sky's
     * pinned depth keeps it behind everything.
     */
    public static void depthOff() {
        if (overlay) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(515); // GL_LEQUAL: only the far plane, where nothing was drawn
        } else {
            RenderSystem.disableDepthTest();
        }
    }

    /**
     * Whether something that isn't a sky (the Interstice's far web) can be drawn over a pack's finished picture: our
     * shaders are loaded. Unlike {@link #afterPack} it doesn't ask {@code indoorSkyUnderShaders}, which only chooses
     * between our skies and the pack's.
     */
    public static boolean canOverlay() {
        return color != null;
    }

    /** Whether a sky should stand aside in the sky pass and be drawn over the finished picture instead. */
    public static boolean afterPack() {
        return color != null && tex != null && ShaderPacks.inUse() && ClientConfig.skiesUnderShaders();
    }

    /** A sky drawn the way it is in the sky pass. */
    public interface Sky {
        void draw(PoseStack stack, Camera camera, float partial);
    }

    /**
     * Draws {@code sky} over the finished picture of a shader pack: in Minecraft's main framebuffer, with the frame's
     * projection put back (the pack's passes may have left their own), unless the camera is in something that hides
     * the sky.
     */
    public static void overlay(RenderLevelStageEvent event, Sky sky) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = event.getCamera();
        FogType fluid = camera.getFluidInCamera();
        if (fluid != FogType.NONE || IndoorSky.blind(camera)) return;
        if (mc.level != null) {
            var cam = camera.getPosition();
            if (mc.level.effects().isFoggyAt(Mth.floor(cam.x), Mth.floor(cam.y)) || mc.gui.getBossOverlay().shouldCreateWorldFog()) return;
        }
        if (view == null || viewFrame != frame()) return;
        PoseStack stack = new PoseStack();
        stack.last().pose().set(view);
        mc.getMainRenderTarget().bindWrite(false);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(event.getProjectionMatrix()), VertexSorting.DISTANCE_TO_ORIGIN);
        overlay = true;
        try {
            sky.draw(stack, camera, event.getPartialTick());
        } finally {
            overlay = false;
            RenderSystem.depthFunc(515);
            RenderSystem.restoreProjectionMatrix();
        }
    }

    private static long frame() {
        return Minecraft.getInstance().levelRenderer.getTicks() * 1_000_003L + Math.round(Minecraft.getInstance().getFrameTime() * 1000);
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        /** Keeps the frame's real view for the overlay (see {@link #view}). */
        @SubscribeEvent
        public static void afterSky(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
            view = new Matrix4f(event.getPoseStack().last().pose());
            viewFrame = frame();
        }
    }

    /** Distant Horizons' depth texture, through its API, or 0 when DH isn't here or won't say. */
    static final class DhDepth {
        private static boolean looked;
        private static java.lang.reflect.Field proxy;
        private static java.lang.reflect.Method depthId;

        static int texture() {
            if (!looked) {
                looked = true;
                if (ModList.get() == null || !ModList.get().isLoaded("distanthorizons")) return 0;
                try {
                    Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
                    proxy = delayed.getField("renderProxy");
                    depthId = proxy.getType().getMethod("getDhDepthTextureId");
                } catch (ReflectiveOperationException | LinkageError e) {
                    RelicForge.LOGGER.warn("Relicforge: couldn't reach Distant Horizons' depth texture; the indoor sky may cover LODs under a shader pack", e);
                    proxy = null;
                }
            }
            if (proxy == null) return 0;
            try {
                Object p = proxy.get(null);
                if (p == null) return 0;
                Object id = depthId.invoke(p);
                if (id instanceof Integer i) return i;
                // DhApiResult<Integer>
                Object payload = id == null ? null : id.getClass().getField("payload").get(id);
                return payload instanceof Integer i ? i : 0;
            } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
                return 0;
            }
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), RelicForge.id("sky_color"), DefaultVertexFormat.POSITION_COLOR), s -> color = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), RelicForge.id("sky_tex"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> tex = s);
        }
    }
}
