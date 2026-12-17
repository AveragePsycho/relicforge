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
    /** Testbench swap view: crowd figures drawn flat blue. */
    static boolean tint;

    /** Whether this frame's crowd went through the GPU path (CrowdRenderer then draws only what it left over). */
    public static boolean ranThisFrame() {
        return ran;
    }

    public static void tint(boolean on) {
        tint = on;
    }

    // Lowest: the camera's final angles, after any other mod turned it.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        ran = false;
        if (!FLYWHEEL) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        CrowdBackendSetting setting = ClientConfig.crowdBackend();
        if (setting == CrowdBackendSetting.BATCHED) {
            GpuCrowd.release();
            return;
        }
        ran = GpuCrowd.frame(e, level, setting == CrowdBackendSetting.INSTANCED);
    }

    /** Main pass, AFTER_ENTITIES: the bodies the GPU path left to the batched one this frame. */
    public static void drawDeferred(RenderLevelStageEvent event, BatchedBackend batched) {
        if (FLYWHEEL) GpuCrowd.drawDeferred(event, batched);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (FLYWHEEL && e.getLevel().isClientSide()) GpuCrowd.unload();
    }
}
