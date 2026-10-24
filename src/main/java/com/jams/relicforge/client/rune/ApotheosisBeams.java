package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.network.ApotheosisBeamPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * The Apotheosis Engine's Mythic beacon (ApotheosisBeamPacket): a broad beam out of the crucible and up into the sky,
 * drawn whatever the distance and wider the farther off it is, so it reads across the whole dimension. It breathes while
 * the server keeps telling us about it and is gone a few seconds after it stops.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ApotheosisBeams {
    private ApotheosisBeams() {}

    private record Beam(BlockPos base, int top, int rgb, long until, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {}

    private static final Map<BlockPos, Beam> BEAMS = new HashMap<>();
    /** How far above the crucible's mouth the beam reaches. */
    private static final float REACH = 320;

    public static void apply(ApotheosisBeamPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean fresh = !BEAMS.containsKey(msg.base());
        BEAMS.put(msg.base(), new Beam(msg.base(), msg.top(), msg.rgb(), mc.level.getGameTime() + msg.ticks(), mc.level.dimension()));
        if (fresh && mc.player != null) {
            // Heard once as it goes up, softer the farther off.
            double d = Math.sqrt(mc.player.blockPosition().distSqr(msg.base()));
            float v = (float) Mth.clamp(1 - d / 512, 0.15, 1);
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.BEACON_ACTIVATE,
                    SoundSource.AMBIENT, v, 0.5f, false);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BEAMS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        BEAMS.values().removeIf(b -> b.until < now || !b.dim.equals(mc.level.dimension()));
        if (BEAMS.isEmpty()) return;
        float time = now + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f m = event.getPoseStack().last().pose();
        for (Beam b : BEAMS.values()) {
            Vec3 at = new Vec3(b.base.getX() + 0.5, b.base.getY(), b.base.getZ() + 0.5).subtract(cam);
            double dist = Math.hypot(at.x, at.z);
            float half = (float) Math.max(1.2, dist * 0.008);
            float r = ((b.rgb >> 16) & 0xFF) / 255f, g = ((b.rgb >> 8) & 0xFF) / 255f, bl = (b.rgb & 0xFF) / 255f;
            float breathe = 0.75f + 0.25f * Mth.sin(time * 0.08f);
            // It fades in over its last second and up close, so the ones guarding it aren't blinded.
            float fade = Mth.clamp((b.until - now) / 20f, 0, 1) * Mth.clamp((float) (dist - 4) / 12f, 0.2f, 1f);
            float a = 0.5f * breathe * fade;
            double yaw = Math.atan2(at.x, at.z);
            float sx = (float) Math.cos(yaw), sz = (float) -Math.sin(yaw);
            float h = (b.top - b.base.getY()) + REACH;
            strip(vc, m, at, sx, sz, half, h, r, g, bl, a);
            strip(vc, m, at, sx, sz, half * 0.35f, h, 1, 1, 1, a * 0.9f);
        }
        buffers.endBatch(type);
    }

    /** An upright strip {@code half} wide each side, bright at its foot and gone at its top. */
    private static void strip(VertexConsumer vc, Matrix4f m, Vec3 at, float sx, float sz, float half, float h,
                              float r, float g, float b, float a) {
        float x = (float) at.x, y = (float) at.y, z = (float) at.z;
        int light = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x - sx * half, y, z - sz * half).color(r, g, b, a).uv(0, 1).uv2(light).endVertex();
        vc.vertex(m, x + sx * half, y, z + sz * half).color(r, g, b, a).uv(1, 1).uv2(light).endVertex();
        vc.vertex(m, x + sx * half, y + h, z + sz * half).color(r, g, b, 0).uv(1, 0).uv2(light).endVertex();
        vc.vertex(m, x - sx * half, y + h, z - sz * half).color(r, g, b, 0).uv(0, 0).uv2(light).endVertex();
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BEAMS.clear();
    }
}
