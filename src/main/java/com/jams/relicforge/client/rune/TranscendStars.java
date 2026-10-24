package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.network.TranscendStarsPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Transcendent's stars (TranscendStarsPacket): one fixed white-gold star in the overworld's night sky per Transcendent
 * relic, brighter and slower to twinkle than the rest, and never moving with them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class TranscendStars {
    private TranscendStars() {}

    private static List<float[]> stars = List.of();

    public static void apply(TranscendStarsPacket msg) {
        stars = List.copyOf(msg.stars());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || stars.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD) return;
        float partial = event.getPartialTick();
        float night = mc.level.getStarBrightness(partial) * (1 - mc.level.getRainLevel(partial));
        if (night <= 0.02f) return;
        float time = mc.level.getGameTime() + partial;
        Matrix4f m = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.SKY_WASH);
        for (int i = 0; i < stars.size(); i++) {
            float[] s = stars.get(i);
            float yaw = (float) Math.toRadians(s[0]), pitch = (float) Math.toRadians(s[1]);
            Vector3f dir = new Vector3f(Mth.cos(pitch) * Mth.sin(yaw), Mth.sin(pitch), Mth.cos(pitch) * Mth.cos(yaw)).mul(15f);
            Vector3f right = new Vector3f(Mth.cos(yaw), 0, -Mth.sin(yaw));
            Vector3f up = new Vector3f(dir).cross(right).normalize();
            float tw = 0.8f + 0.2f * Mth.sin(time * 0.03f + i * 2.1f);
            float a = night * tw;
            quad(vc, m, dir, right, up, 0.35f, 1f, 0.95f, 0.78f, a * 0.25f); // halo
            quad(vc, m, dir, right, up, 0.12f, 1f, 0.98f, 0.9f, a);
        }
        buffers.endBatch(RelicRenderTypes.SKY_WASH);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vector3f at, Vector3f right, Vector3f up, float half,
                             float r, float g, float b, float a) {
        for (int k = 0; k < 4; k++) {
            float sx = k == 0 || k == 3 ? -half : half, sy = k < 2 ? -half : half;
            vc.vertex(m, at.x + right.x * sx + up.x * sy, at.y + right.y * sx + up.y * sy, at.z + right.z * sx + up.z * sy)
                    .color(r, g, b, a).endVertex();
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        stars = List.of();
    }
}
