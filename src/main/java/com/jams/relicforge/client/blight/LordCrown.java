package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A Hive Lord's crown, and a Hold Warden's smaller one (audit P12, finding 21): a ring of upright chitin plates over its
 * head, each tipped with a cube of the Hive's light, turning slowly and lifting on the Hive's beat. Blocky, like the
 * Regalia; it moves rather than bends. Drawn after the creature, in world space over its box, so it sits right on any
 * model.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class LordCrown {
    private LordCrown() {}

    private static final float CHITIN_R = 0x2A / 255f, CHITIN_G = 0x1F / 255f, CHITIN_B = 0x38 / 255f;

    @SubscribeEvent
    public static void onPost(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity e = event.getEntity();
        ClientBlight.Form form = ClientBlight.form(e.getId());
        if (form == null || !form.lord() && !form.warden() || e.isInvisible() || !e.isAlive()) return;
        ClientBlight.Look look = ClientBlight.get(e.getId());
        int colour = look == null ? 0x9B5CFF : look.colour();
        float r = (colour >> 16 & 255) / 255f, g = (colour >> 8 & 255) / 255f, b = (colour & 255) / 255f;
        float age = e.tickCount + event.getPartialTick();
        float beat = (float) Math.pow(Math.max(0, Math.sin(age * Math.PI * 2 / BlightLayer.BEAT)), 6);
        int plates = form.lord() ? 7 : 5;
        float ring = e.getBbWidth() * 0.32f + 0.12f, tall = form.lord() ? 0.5f : 0.36f;
        float scale = Math.max(0.6f, Math.min(2.4f, e.getBbHeight() / 2.2f));

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight(), overlay = OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        pose.translate(0, e.getBbHeight() + 0.08 + beat * 0.06 * scale, 0);
        pose.mulPose(Axis.YP.rotationDegrees(age * 0.8f));
        pose.scale(scale, scale, scale);
        // two passes, each on its own buffer (asking an immediate source for the second ends the first's batch):
        // the chitin, then the light
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (int i = 0; i < plates; i++) {
            pose.pushPose();
            plate(pose, i, plates, ring / scale, beat);
            float h = tall * (i % 2 == 0 ? 1f : 0.72f);
            pose.translate(0, h * 0.5f, 0);
            pose.scale(0.16f, h, 0.06f);
            BlightDraw.cube(pose, chitin, CHITIN_R, CHITIN_G, CHITIN_B, 1, light, overlay);
            pose.popPose();
        }
        for (int i = 0; i < plates; i++) { // the band they stand on
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation((float) ((i + 0.5) * Math.PI * 2 / plates)));
            pose.translate(0, 0.03f, ring / scale * 0.92f);
            pose.scale((float) (2 * Math.PI * ring / scale / plates), 0.07f, 0.07f);
            BlightDraw.cube(pose, chitin, CHITIN_R, CHITIN_G, CHITIN_B, 1, light, overlay);
            pose.popPose();
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (int i = 0; i < plates; i++) {
            pose.pushPose();
            plate(pose, i, plates, ring / scale, beat);
            float h = tall * (i % 2 == 0 ? 1f : 0.72f);
            // its sheen down the middle, and the lit tip
            pose.pushPose();
            pose.translate(0, h * 0.5f, 0.032f);
            pose.scale(0.04f, h * 0.8f, 0.01f);
            BlightDraw.cube(pose, lit, r * 0.6f, g * 0.6f, b * 0.6f, 1, 0xF000F0, overlay);
            pose.popPose();
            pose.pushPose();
            pose.translate(0, h + 0.05f, 0);
            float t = 0.09f + beat * 0.04f;
            pose.scale(t, t, t);
            BlightDraw.cube(pose, lit, r, g, b, 1, 0xF000F0, overlay);
            pose.popPose();
            pose.popPose();
        }
        pose.popPose();
    }

    /** Into plate i's frame: round the ring, out to it, leaning out and flaring on the beat. */
    private static void plate(PoseStack pose, int i, int plates, float out, float beat) {
        pose.mulPose(Axis.YP.rotation((float) (i * Math.PI * 2 / plates)));
        pose.translate(0, 0, out);
        pose.mulPose(Axis.XP.rotationDegrees(14 + beat * 10));
    }
}
