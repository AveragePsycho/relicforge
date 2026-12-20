package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.crowd.BatchedBackend;
import com.jams.relicforge.client.crowd.CrowdRenderer;
import com.jams.relicforge.core.crowd.gpu.CrowdBackendSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Picks the crowd's drawing path each frame (horde rework W3) and runs the GPU one. Names no Flywheel type, so it
 * loads without Flywheel; {@link GpuCrowd} does the work. AUTO takes the GPU path only where it is known to be right:
 * Flywheel on and no shader pack. INSTANCED also takes it under a pack where Flywheel is on there (Colorwheel).
 * Wherever the GPU path doesn't run, {@link CrowdRenderer} draws the batched way, as before.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class InstancedCrowd {
    private InstancedCrowd() {}

    private static final boolean FLYWHEEL = ModList.get() != null && ModList.get().isLoaded("flywheel");
    private static boolean ran;

    /**
     * Which path drew each frame, and why the GPU one didn't (round 3: Jams's bench couldn't tell). {@link #GPU} is the
     * GPU path; the rest are the reasons the batched path drew instead. Counted every frame, logged once each.
     */
    public static final int GPU = 0, SETTING_BATCHED = 1, NO_FLYWHEEL = 2, FLYWHEEL_OFF = 3, SHADER_PACK = 4,
            NO_MANAGER = 5, NOT_VISUALIZED = 6, DIRECT = 7, DIRECT_OFF = 8;
    public static final String[] PATH_NAMES = {"gpu", "batched_setting", "batched_no_flywheel", "batched_flywheel_off",
            "batched_shader_pack", "batched_no_manager", "batched_not_visualized", "direct", "batched_direct_off"};
    private static final String[] WHY = {"", "the Crowd drawing setting is Batched", "Flywheel isn't installed",
            "Flywheel's backend is off for this level (no backend, or a shader pack without Colorwheel)",
            "a shader pack is on and Crowd drawing is Auto", "Flywheel has no visualization manager for this level",
            "Flywheel hasn't visualized the crowd's effect yet", "", "Crowd drawing is Direct but it can't draw here"};
    private static final long[] PATH_FRAMES = new long[PATH_NAMES.length];
    private static final boolean[] LOGGED = new boolean[PATH_NAMES.length];
    /** Frames in a row the effect has waited to be visualized (one or two are normal after a level loads). */
    private static int waiting;

    /** Frames drawn by each path since the game started (the bench takes differences). */
    public static long pathFrames(int path) {
        return PATH_FRAMES[path];
    }

    private static void path(int p) {
        PATH_FRAMES[p]++;
        waiting = p == NOT_VISUALIZED ? waiting + 1 : 0;
        if (p == GPU || p == DIRECT || LOGGED[p] || p == NOT_VISUALIZED && waiting < 40) return;
        LOGGED[p] = true;
        RelicForge.LOGGER.info("Bloom crowd drawn the batched way (on the processor): {}", WHY[p]);
    }

    private static boolean direct;

    /** Whether this frame's crowd is drawn the Direct way (round 7c: CrowdRenderer runs it at AFTER_ENTITIES). */
    public static boolean directThisFrame() {
        return direct;
    }

    /** Whether this frame's crowd went through the GPU path (CrowdRenderer then draws only what it left over). */
    public static boolean ranThisFrame() {
        return ran;
    }

    // Lowest: the camera's final angles, after any other mod turned it.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        ran = false;
        direct = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        CrowdBackendSetting setting = ClientConfig.crowdBackend();
        if (setting == CrowdBackendSetting.DIRECT) {
            // Round 7c: no Flywheel instances while Direct draws.
            if (FLYWHEEL) GpuCrowd.release();
            String why = com.jams.relicforge.client.crowd.direct.DirectCrowd.unavailable();
            direct = why == null;
            if (why != null && !LOGGED[DIRECT_OFF]) {
                LOGGED[DIRECT_OFF] = true;
                RelicForge.LOGGER.info("Bloom crowd drawn the batched way (on the processor): Crowd drawing is Direct but {}", why);
            }
            path(direct ? DIRECT : DIRECT_OFF);
            return;
        }
        if (!FLYWHEEL) {
            path(NO_FLYWHEEL);
            return;
        }
        if (setting == CrowdBackendSetting.BATCHED) {
            GpuCrowd.release();
            path(SETTING_BATCHED);
            return;
        }
        int p = GpuCrowd.frame(e, level, setting == CrowdBackendSetting.INSTANCED);
        ran = p == GPU;
        path(p);
    }

    /** Main pass, AFTER_ENTITIES: the bodies the GPU path left to the batched one this frame. */
    public static void drawDeferred(RenderLevelStageEvent event, BatchedBackend batched) {
        if (FLYWHEEL) GpuCrowd.drawDeferred(event, batched);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!e.getLevel().isClientSide()) return;
        if (FLYWHEEL) GpuCrowd.unload();
        com.jams.relicforge.client.crowd.direct.DirectCrowd.unload();
    }
}
