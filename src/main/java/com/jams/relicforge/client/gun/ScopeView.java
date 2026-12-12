package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.assembly.Hands;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;

/**
 * Picture-in-picture scopes (Jams 2026-12-11): while a scoped gun is up, the world is drawn a second time, after the
 * frame's own and before the HUD, into a target of its own at the scope's narrower field of view and turned with the gun's sway, so the picture is
 * where shots go. {@link SightOverlay} lays it into the eyepiece; the world round it stays at the normal field of view and
 * the gun stays in hand. The pass swaps the game's main target for its own while it draws (vanilla binds the main target
 * by name mid-frame), then puts it back.
 *
 * <p>Where a second pass can't be trusted (a shader pack is on, Fabulous graphics' own targets, or the pass threw once)
 * the whole view zooms instead, turned with the sway, the gun drops out and the same eyepiece and reticle sit in the
 * middle with dark round it ({@link #pip()} false). Iris/Oculus draws the world through its own pipeline, which a second
 * level pass from outside can't re-enter.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ScopeView {
    private ScopeView() {}

    /** True while the scope's pass is being drawn: listeners that note the main view's matrices stay out of it. */
    static boolean drawing;
    /** Whether the picture was drawn this frame (SightOverlay only lays in a fresh one). */
    static boolean fresh;
    private static boolean failed;
    private static TextureTarget target;
    private static Field mainField;
    private static double mag = 4;

    /** Whether scopes draw as picture-in-picture here (else the old full-screen zoom). */
    public static boolean pip() {
        Minecraft mc = Minecraft.getInstance();
        return !failed && mc.options.graphicsMode().get() != GraphicsStatus.FABULOUS && !shaders();
    }

    /** A gun up to the eye with a scope on it, in first person. */
    static boolean wanted(float pt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return false;
        GunModels.GunModel g = GunModels.of(mc.player.getMainHandItem());
        return g != null && g.scoped() && g.hands != Hands.HIP && GunClient.aim(pt) > 0.6f;
    }

    /** The scope's magnification for the held gun. */
    static double magnification() {
        if (forcedMag > 0) return forcedMag;
        var p = GunClient.held();
        return p == null ? 4 : Math.max(1.5, p.get("zoom", 4));
    }

    /** The scope's target, or null when no picture was drawn this frame. */
    static RenderTarget picture() {
        return fresh ? target : null;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) fresh = false;
    }

    /**
     * The scope's pass runs once the frame's own world and hand are drawn and before the HUD (Jams 2026-12-11: drawn
     * before the frame, water and mobs in the scope fell out of step with the main view). The HUD's flat projection,
     * model view and item lighting are put back afterwards.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onGui(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        float pt = event.getPartialTick();
        if (!wanted(pt) || !pip()) return;
        pass(pt);
    }

    /** The QA scope probe's forced magnification (client/qa/ScopeProbe), or 0. */
    private static double forcedMag;
    /** The QA scope probe's forced picture scale against the window, or 0. */
    public static double probeScale;

    /** Whether the scope's pass is drawing now. */
    public static boolean drawingNow() {
        return drawing;
    }

    /** Draws the scope's picture now at {@code m} power, for the QA scope probe; null if the pass failed. */
    public static RenderTarget probe(float pt, double m) {
        forcedMag = m;
        try {
            pass(pt);
        } finally {
            forcedMag = 0;
        }
        return fresh ? target : null;
    }

    private static void pass(float pt) {
        // the HUD has set a flat projection and pushed its own model view (z -11000); the world expects identity there
        // (vanilla draws entities, block entities and weather through the global model view)
        org.joml.Matrix4f proj = new org.joml.Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();
        try {
            draw(pt);
            fresh = true;
        } catch (Throwable t) {
            failed = true;
            RelicForge.LOGGER.warn("Scope picture-in-picture pass failed; scopes fall back to the full-screen view", t);
        } finally {
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(proj, sorting);
            net.minecraft.client.renderer.FogRenderer.setupNoFog();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            RenderSystem.clear(256, Minecraft.ON_OSX);
        }
    }

    private static void draw(float pt) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        Window win = mc.getWindow();
        // at most 720 rows: the picture fills a disc a little under half the screen's height, so this is plenty
        double k = probeScale > 0 ? probeScale : Math.min(1, 720.0 / Math.max(1, win.getHeight()));
        int w = Math.max(16, (int) (win.getWidth() * k)), h = Math.max(16, (int) (win.getHeight() * k));
        if (target == null) {
            target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 1);
            // a plain target's depth is GL_DEPTH_COMPONENT, which drivers may give 16 bits: at range, water and its bed or a
            // cow and the leaves in front of it fight (Jams's clips). Forge's stencil option makes it 32-bit float depth.
            target.enableStencil();
        } else if (target.width != w || target.height != h) target.resize(w, h, Minecraft.ON_OSX);
        Field f = mainField();
        RenderTarget main = mc.getMainRenderTarget();
        mag = magnification();
        f.set(mc, target);
        refreshTerrain(mc);
        drawing = true;
        mc.gameRenderer.setRenderHand(false);
        try {
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            mc.gameRenderer.renderLevel(pt, Util.getNanos(), new PoseStack());
        } finally {
            mc.gameRenderer.setRenderHand(true);
            drawing = false;
            f.set(mc, main);
            refreshTerrain(mc); // and again for the main pass, which comes straight after with the wide view
            main.bindWrite(true);
            RenderSystem.viewport(0, 0, main.width, main.height);
        }
    }

    private static Field frustumFlag;
    private static java.lang.reflect.Method sodiumInstance, sodiumUpdate;
    private static boolean sodiumLooked;

    /**
     * The terrain's visible list is kept from one draw to the next and only rebuilt when the camera moves or turns, not
     * when the field of view changes, so each pass would draw with the other's list (Jams's clip: wedges of missing
     * terrain and water in the scope). Ask for a rebuild before each pass: vanilla's frustum flag (found by type, the
     * only AtomicBoolean on LevelRenderer), and Embeddium/Sodium's terrain update where it's present.
     */
    private static void refreshTerrain(Minecraft mc) {
        try {
            if (frustumFlag == null) {
                for (Field f : net.minecraft.client.renderer.LevelRenderer.class.getDeclaredFields())
                    if (f.getType() == java.util.concurrent.atomic.AtomicBoolean.class) {
                        f.setAccessible(true);
                        frustumFlag = f;
                        break;
                    }
            }
            if (frustumFlag != null) ((java.util.concurrent.atomic.AtomicBoolean) frustumFlag.get(mc.levelRenderer)).set(true);
        } catch (Throwable ignored) {
        }
        try {
            if (!sodiumLooked) {
                sodiumLooked = true;
                Class<?> c = Class.forName("me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer");
                sodiumInstance = c.getMethod("instanceNullable");
                sodiumUpdate = c.getMethod("scheduleTerrainUpdate");
            }
            if (sodiumInstance != null) {
                Object r = sodiumInstance.invoke(null);
                if (r != null) sodiumUpdate.invoke(r);
            }
        } catch (Throwable ignored) {
            sodiumInstance = null;
        }
    }

    /** Minecraft's main render target field, found by its type (it is the only one), so no mapped name is needed. */
    private static Field mainField() throws NoSuchFieldException {
        if (mainField != null) return mainField;
        for (Field f : Minecraft.class.getDeclaredFields()) {
            if (f.getType() == RenderTarget.class) {
                f.setAccessible(true);
                return mainField = f;
            }
        }
        throw new NoSuchFieldException("Minecraft main render target");
    }

    /** The scope's field of view: the world's, narrowed by the magnification. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!drawing || !event.usedConfiguredFov()) return;
        double base = Math.max(5, GunClient.fov());
        event.setFOV(Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(base) / 2) / mag)));
    }

    /** The scope looks where the gun points: the view turned by the gun's sway. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
        float pt = (float) event.getPartialTick();
        // the pass turns fully; without one (shader packs) the whole view turns as the eye settles onto the scope
        float k = drawing ? 1 : !pip() && wanted(pt) ? net.minecraft.util.Mth.clamp((GunClient.aim(pt) - 0.85f) / 0.1f, 0, 1) : 0;
        if (k <= 0) return;
        double[] sw = GunClient.sway(pt);
        event.setYaw(event.getYaw() + (float) (sw[0] * k));
        event.setPitch(event.getPitch() + (float) (sw[1] * k));
    }

    private static Boolean irisApi;

    /** Whether a shader pack is drawing the world (Oculus/Iris): a second pass there is left alone. */
    private static boolean shaders() {
        if (Boolean.FALSE.equals(irisApi)) return false;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            irisApi = true;
            return (Boolean) api.getMethod("isShaderPackInUse").invoke(inst);
        } catch (Throwable t) {
            irisApi = false;
            return false;
        }
    }
}
