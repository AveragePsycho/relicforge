package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.light.Flare;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.effect.Flares;
import com.jams.relicforge.network.FlarePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Light powers on the client (rf100): flares flown from the server's start and seed and drawn with their
 * canopy, casing, flame, smoke and sparks. The light itself is the server's block, so the world lights
 * up as it does for any lamp.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientLights {
    private ClientLights() {}

    private static final int MAX_FLARES = 48;
    private static final List<Flare> FLARES = new ArrayList<>();

    public static void flare(FlarePacket msg) {
        if (Minecraft.getInstance().level == null || FLARES.size() >= MAX_FLARES) return;
        VisualProfile look = VisualProfile.of(msg.seed(), msg.elements(), "flare", msg.rarity());
        // A pale canopy, a dark casing, and the flame in the relic's own brightest colour.
        int canopy = mix(look.primary(), 0xF0EBE0, 0.7), casing = mix(look.secondary(), 0x34343A, 0.7);
        FLARES.add(new Flare(new double[]{msg.x(), msg.y(), msg.z()}, msg.seed(), msg.ticks(), true, canopy, casing,
                mix(look.highlight(), 0xFFE0A0, 0.35)));
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) FLARES.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            FLARES.clear();
            return;
        }
        if (mc.isPaused() || FLARES.isEmpty()) return;
        FormWorld world = Flares.world(mc.level);
        FLARES.removeIf(f -> {
            f.tick(world);
            return f.gone();
        });
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FLARES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Flare f : FLARES) {
            double[] p = f.position();
            if (cam.distanceToSqr(p[0], p[1], p[2]) > 128 * 128) continue;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p[0], p[1], p[2]));
            f.draw(new FormDraw(pose, buffers, cam, camera, light, 0), event.getPartialTick());
        }
        buffers.endBatch(ClientForms.LIT);
        buffers.endBatch(ClientForms.PUFF);
        buffers.endBatch(ClientForms.GLOW);
    }

    private static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
