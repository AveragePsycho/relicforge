package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.CastPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenCorePacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Turns key presses into packets. The server decides what actually happens. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientInput {
    private ClientInput() {}

    private static boolean castWasDown;
    private static int castSlot = -1;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            castWasDown = false;
            return;
        }

        // Stats and artifacts scale relics on the client too (the radial menu's numbers), read off the
        // synced attributes and the worn pieces; set counts feed the artifact tooltips.
        if (mc.player.tickCount % 10 == 0) {
            var artifacts = com.jams.relicforge.artifact.ArtifactLoadout.of(mc.player, ClientCoreState.trinkets());
            ClientCoreState.setArtifacts(artifacts);
            ClientCoreState.setStatBook(com.jams.relicforge.core.stats.StatBook.of(com.jams.relicforge.stats.StatValues.derived(mc.player))
                    .plus(artifacts.book()));
        }
        while (ModKeys.CHARACTER.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new CharacterScreen());
        }

        // Opening the radial menu. Drain queued clicks so a tap doesn't reopen it.
        while (ModKeys.RADIAL.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new RadialMenuScreen());
        }
        while (ModKeys.PANEL.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.OpenPanelPacket(true, 0));
        }
        while (ModKeys.UNLEASH.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.UnleashPacket(ClientCoreState.selected));
        }
        while (ModKeys.CORE.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new OpenCorePacket());
        }
        while (ModKeys.CAST.consumeClick()) {
            // Presses are handled from isDown() below; consuming keeps the queue empty.
        }

        // Edge-detect the cast key so channels know when they're released.
        boolean castDown = mc.screen == null && ModKeys.CAST.isDown();
        if (castDown && !castWasDown) {
            castSlot = ClientCoreState.selected;
            ModNetwork.CHANNEL.sendToServer(new CastPacket(castSlot, true));
        } else if (!castDown && castWasDown && castSlot >= 0) {
            ModNetwork.CHANNEL.sendToServer(new CastPacket(castSlot, false));
            castSlot = -1;
        }
        castWasDown = castDown;
    }
}
