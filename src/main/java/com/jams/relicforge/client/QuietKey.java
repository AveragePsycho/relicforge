package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.PropertyMode;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.QuietPacket;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** rf494: the Mute key over an artifact with a property, or a reactive or passive relic, steps it on, muted, off. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class QuietKey {
    private QuietKey() {}

    @SubscribeEvent
    public static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (!ModKeys.QUIET.matches(event.getKeyCode(), event.getScanCode())) return;
        // The creative screen's slots aren't the server menu's.
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || screen instanceof CreativeModeInventoryScreen) return;
        if (screen.getFocused() instanceof net.minecraft.client.gui.components.EditBox) return; // typing an M
        Slot slot = screen.getSlotUnderMouse();
        if (slot == null || !PropertyMode.toggles(slot.getItem())) return;
        ModNetwork.CHANNEL.sendToServer(new QuietPacket(slot.index));
        UiSounds.click(0.8f);
        event.setCanceled(true);
    }
}
