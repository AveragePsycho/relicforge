package com.jams.relicforge.client.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.player.Input;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Ring three's ink on the local player (from {@code InkPacket}): struck out by a Redactor, every HUD overlay is gone
 * but the chat until it wears off; pinned by a Quill's stroke, their keys move them nowhere and they can't jump (the
 * server's slowness holds them too, but a player's own client moves them).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class InkClient {
    private InkClient() {}

    /** Ticks left struck out, and pinned. */
    private static int struck, pinned;

    public static void accept(int struckTicks, int pinnedTicks) {
        struck = Math.max(struck, struckTicks);
        pinned = Math.max(pinned, pinnedTicks);
    }

    public static boolean struckOut() {
        return struck > 0;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (struck > 0) struck--;
        if (pinned > 0) pinned--;
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (struck > 0 && !event.getOverlay().id().equals(VanillaGuiOverlay.CHAT_PANEL.id())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent event) {
        if (pinned <= 0) return;
        Input in = event.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        struck = 0;
        pinned = 0;
    }
}
