package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * The Abyss on the client (Abyss step 1, answer 96A). The world's blocks are the same either side of the loop's fold
 * lines, but creatures aren't drawn twice by the game: so anything swimming near one fold line is drawn again where it
 * shows from the other, and the friend just through the loop ahead of you, or the thing just behind, doesn't blink out.
 * Only drawing: no second entity exists anywhere.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class AbyssClient {
    private AbyssClient() {}

    /** Twins further than this from the camera aren't drawn (the fog has them anyway). */
    static final double REACH = AbyssLevel.FOG + 8;

    /** Whether the camera is in the Abyss. */
    public static boolean here() {
        return here(Minecraft.getInstance().level);
    }

    public static boolean here(@Nullable ClientLevel level) {
        return level != null && level.dimension().equals(BackroomsLevels.ABYSS.key());
    }

    @SubscribeEvent
    public static void twins(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!here(mc.level)) return;
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        // Only near a fold line is there anything to see across it.
        if (AbyssLevel.seenAlso(cam.y) == 0) return;
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        boolean drew = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == camera.getEntity() && !camera.isDetached()) continue;
            int shift = AbyssLevel.seenAlso(e.getY());
            // Only what's across the loop from the camera: shifted toward it, not away.
            if (shift == 0 || shift == AbyssLevel.seenAlso(cam.y)) continue;
            double x = Mth.lerp(pt, e.xOld, e.getX()), y = Mth.lerp(pt, e.yOld, e.getY()) + shift, z = Mth.lerp(pt, e.zOld, e.getZ());
            if (cam.distanceToSqr(x, y, z) > REACH * REACH) continue;
            float yaw = Mth.lerp(pt, e.yRotO, e.getYRot());
            int light = dispatcher.getPackedLightCoords(e, pt);
            dispatcher.render(e, x - cam.x, y - cam.y, z - cam.z, yaw, pt, pose, buffers, light);
            drew = true;
        }
        if (drew) buffers.endBatch();
    }
}
