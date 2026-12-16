package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.CastPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenCorePacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Turns key presses into packets. The server decides what actually happens. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientInput {
    private ClientInput() {}

    private static boolean castWasDown;
    private static int castSlot = -1;
    /** rf122: a press on a metamorph relic waits to see whether it's a tap (cast) or a hold (its shape wheel). */
    private static int pendingSlot = -1, pendingTicks;
    private static final int WHEEL_HOLD = 6;

    /** The radial menu is a screen, which blanks movement; it hands the held keys back. Runs first so stuns still win. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if ((Minecraft.getInstance().screen instanceof RadialMenuScreen || Minecraft.getInstance().screen instanceof KitFanScreen)
                && event.getEntity() instanceof net.minecraft.client.player.LocalPlayer player) {
            RadialMenuScreen.steer(event.getInput(), player);
        }
    }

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
        while (ModKeys.PONDER.consumeClick()) {
            if (mc.screen == null) com.jams.relicforge.compat.PonderCompat.lookAt(mc);
        }
        while (ModKeys.KIT.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new KitFanScreen());
        }
        while (ModKeys.NEXT_IN_EMBLEM.consumeClick()) {
            if (mc.screen == null) nextInEmblem();
        }
        while (ModKeys.POCKET.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.OpenPocketPacket());
        }
        while (ModKeys.PANEL.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.OpenPanelPacket(true, 0));
        }
        while (ModKeys.UNLEASH.consumeClick()) {
            if (mc.screen == null) ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.UnleashPacket(ClientCoreState.selected));
        }
        while (ModKeys.INVOKE.consumeClick()) {
            if (mc.screen == null && mc.player != null) {
                ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.InvokeSigilPacket(mc.player.isShiftKeyDown()));
            }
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
            int sel = ClientCoreState.selected;
            com.jams.relicforge.core.relic.RelicGenome g = ClientCoreState.genome(sel);
            if (g != null && g.delivery().equals(com.jams.relicforge.core.shape.ShapeRoll.DELIVERY) && !mc.player.isShiftKeyDown()) {
                pendingSlot = sel;
                pendingTicks = 0;
            } else {
                castSlot = sel;
                ModNetwork.CHANNEL.sendToServer(new CastPacket(castSlot, true));
            }
        } else if (castDown && pendingSlot >= 0) {
            if (++pendingTicks >= WHEEL_HOLD) {
                var g = ClientCoreState.genome(pendingSlot);
                if (g != null) mc.setScreen(new com.jams.relicforge.client.shape.ShapeWheelScreen(pendingSlot,
                        com.jams.relicforge.core.shape.ShapeRoll.roll(g, com.jams.relicforge.RelicContent.bodies(), com.jams.relicforge.shape.ShapeService.bloomShapes(g))));
                pendingSlot = -1;
            }
        } else if (!castDown && castWasDown) {
            if (pendingSlot >= 0) {
                // A tap: a plain cast (switches it on or off).
                ModNetwork.CHANNEL.sendToServer(new CastPacket(pendingSlot, true));
                ModNetwork.CHANNEL.sendToServer(new CastPacket(pendingSlot, false));
                pendingSlot = -1;
            } else if (castSlot >= 0) {
                ModNetwork.CHANNEL.sendToServer(new CastPacket(castSlot, false));
                castSlot = -1;
            }
        }
        castWasDown = castDown;
    }

    /**
     * Emblems step 4: picks the next member of the emblem the selected relic sits in, wrapping round, and flashes its
     * name over the relic panel. Nothing happens when the selected relic isn't in an emblem.
     */
    static void nextInEmblem() {
        int slot = ClientCoreState.selectedSlot();
        int k = ClientCoreState.members(slot);
        if (!ClientCoreState.isEmblem(slot) || k < 2) return;
        int seat = com.jams.relicforge.core.emblem.Seats.seat(slot, (com.jams.relicforge.core.emblem.Seats.member(ClientCoreState.selected) + 1) % k);
        ClientCoreState.select(seat);
        ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.SelectSlotPacket(seat, false));
        CoreHudOverlay.flashPicked();
        UiSounds.click(1.1f);
    }
}
