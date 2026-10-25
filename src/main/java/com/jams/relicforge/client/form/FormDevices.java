package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.FormDevicePacket;
import com.jams.relicforge.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Traps written as data, drawn as their own models where they were set (rf252, network.FormDevicePacket): caltrops
 * scattered on the ground, a bear trap's open jaws, a minefield's mines. Each sinks into the ground over its last
 * second; one that springs shows its "_sprung" model (the jaws shut) for a moment if it has one, else is gone at once.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FormDevices {
    private FormDevices() {}

    private static final int SPRUNG_TICKS = 30;
    private static final int SINK_TICKS = 20;

    private static final class Device {
        ItemStack stack;
        String form;
        Vec3 at;
        float yaw;
        int left;
        boolean sprung;
        /** P7b: a thrown form in flight (a Saw Blade, a Life Ring): flat, spinning, where it is in the air. */
        boolean flying;
        Vec3 prevAt;
        float prevYaw;
    }

    private static final Map<Integer, Device> DEVICES = new HashMap<>();

    public static void receive(FormDevicePacket msg) {
        if (msg.state() == FormDevicePacket.GONE) {
            DEVICES.remove(msg.id());
            return;
        }
        if (msg.state() == FormDevicePacket.MOVE) {
            Device moving = DEVICES.get(msg.id());
            if (moving == null) return;
            moving.prevAt = moving.at;
            moving.prevYaw = moving.yaw;
            moving.at = msg.at();
            moving.yaw = msg.yaw();
            moving.left = msg.ticks();
            return;
        }
        Device d = DEVICES.get(msg.id());
        if (d == null) {
            RelicGenome g = RelicNbt.read(msg.relic()).orElse(null);
            if (g == null || !g.hasForm()) return;
            Item item = ModItems.conjured(g.form());
            if (item == null || FormModels.of(g.form()) == null) return; // no model of its own: its particles are its look
            d = new Device();
            d.stack = ConjuredItem.create(item, g, new UUID(0, 0), 0, Integer.MAX_VALUE / 2, 1.0, 1);
            d.form = g.form();
            d.flying = msg.state() == FormDevicePacket.FLY;
            DEVICES.put(msg.id(), d);
        }
        d.at = msg.at();
        d.yaw = msg.yaw();
        d.prevAt = d.at;
        d.prevYaw = d.yaw;
        if (msg.state() == FormDevicePacket.SPRUNG) {
            d.sprung = true;
            d.left = FormModels.of(d.form, "_sprung") != null ? SPRUNG_TICKS : 0;
            if (d.left == 0) DEVICES.remove(msg.id());
        } else if (!d.sprung) {
            d.left = msg.ticks();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DEVICES.isEmpty()) return;
        if (Minecraft.getInstance().isPaused()) return;
        for (Iterator<Device> it = DEVICES.values().iterator(); it.hasNext(); ) {
            if (--it.next().left <= 0) it.remove();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DEVICES.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || DEVICES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pt = event.getPartialTick();
        for (Device d : DEVICES.values()) {
            if (d.at.distanceToSqr(cam) > 48 * 48) continue;
            BakedModel model = d.sprung ? FormModels.of(d.form, "_sprung") : FormModels.of(d.form);
            if (model == null) continue;
            // It settles into the ground over its last second rather than blinking out.
            float sink = d.sprung ? 0 : Math.max(0, (SINK_TICKS - (d.left - pt)) / SINK_TICKS) * 0.3f;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(d.at.x, d.at.y + 0.2, d.at.z));
            if (d.flying) {
                // In flight: eased between its last two places, flat and whirling in its own plane like a thrown disc.
                Vec3 at = d.prevAt.lerp(d.at, pt);
                ps.pushPose();
                ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
                ps.mulPose(Axis.YP.rotationDegrees(-(d.prevYaw + (d.yaw - d.prevYaw) * pt)));
                ps.mulPose(Axis.XP.rotationDegrees(90));
                ps.scale(0.8f, 0.8f, 0.8f);
                mc.getItemRenderer().render(d.stack, ItemDisplayContext.NONE, false, ps, buffers, light, OverlayTexture.NO_OVERLAY, model);
                ps.popPose();
                continue;
            }
            ps.pushPose();
            ps.translate(d.at.x - cam.x, d.at.y - cam.y - sink, d.at.z - cam.z);
            ps.mulPose(Axis.YP.rotationDegrees(-d.yaw));
            // The model is drawn about its centre: lift it so its floor (y 0 in the model) sits on the ground.
            ps.translate(0, 0.5, 0);
            mc.getItemRenderer().render(d.stack, ItemDisplayContext.NONE, false, ps, buffers, light, OverlayTexture.NO_OVERLAY, model);
            ps.popPose();
        }
        buffers.endBatch();
    }
}
