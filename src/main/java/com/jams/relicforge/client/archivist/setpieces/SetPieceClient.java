package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.setpieces.AscendPacket;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.network.ModNetwork;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * Act 3 on the client: the Ascend key, an Ascended player's swing sent as the figure's blow, and every Ascended player
 * drawn as a figure of white light {@link GiantFigure} in place of their own body (their eyes are already up in its
 * head: the server and this side agree on that through {@link ReturnClient}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SetPieceClient {
    private SetPieceClient() {}

    private static int seenVersion = -1;
    private static final Set<Integer> SIZED = new HashSet<>();

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        while (SetPieceClientSetup.ASCEND.consumeClick()) ModNetwork.CHANNEL.sendToServer(new AscendPacket(AscendPacket.TOGGLE));
        if (ReturnClient.version() != seenVersion) {
            seenVersion = ReturnClient.version();
            Set<Integer> now = ReturnClient.ascended();
            Set<Integer> changed = new HashSet<>(SIZED);
            changed.addAll(now);
            for (int id : changed) {
                if (SIZED.contains(id) == now.contains(id)) continue;
                Entity e = mc.level.getEntity(id);
                if (e != null) e.refreshDimensions();
            }
            SIZED.clear();
            SIZED.addAll(now);
        }
    }

    /** An Ascended swing is the figure's blow, not a person's punch; its right click is the rest of its moves. */
    @SubscribeEvent
    public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ReturnClient.ascended(mc.player.getId())) return;
        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(true);
            ModNetwork.CHANNEL.sendToServer(new AscendPacket(AscendPacket.BLOW));
        } else if (event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            ModNetwork.CHANNEL.sendToServer(new AscendPacket(AscendPacket.USE));
        }
    }

    /** The beat ring under the crosshair for a giant near a finger. */
    @SubscribeEvent
    public static void onHud(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        FingerFx.hud(event.getGuiGraphics());
    }

    /** The person underneath isn't drawn; the figure is. */
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (ReturnClient.ascended(event.getEntity().getId())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        boolean fx = FingerFx.on();
        if (ReturnClient.ascended().isEmpty() && !fx) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        float partial = event.getPartialTick();
        if (fx) FingerFx.draw(pose, buffers.getBuffer(RenderType.lightning()), cam);
        for (Player p : mc.level.players()) {
            if (!ReturnClient.ascended(p.getId())) continue;
            // your own figure, seen from inside its head, would only fog the view
            if (p == mc.player && mc.options.getCameraType().isFirstPerson()) continue;
            Vec3 at = p.getPosition(partial);
            pose.pushPose();
            pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            GiantFigure.draw(pose, buffers.getBuffer(RenderType.lightning()), p, partial, FingerFx.stance(p.getId()));
            pose.popPose();
        }
        buffers.endBatch(RenderType.lightning());
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ReturnClient.clear();
        SIZED.clear();
        seenVersion = -1;
    }
}
