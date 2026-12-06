package com.jams.relicforge.client.ui;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Plan 08, house rule 4: the inventory key closes every Relicforge screen, as Escape does. Container screens already do
 * this themselves. It only acts on a key the screen left unhandled, never while a text box has the keyboard, and it goes
 * the same way as Escape, so a screen that would lose work still asks first (a forging game's Leave / Stay plaque).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ScreenKeys {
    private ScreenKeys() {}

    /** A screen whose keys are letters while something is being typed into it. */
    public interface Typing {
        boolean typing();
    }

    @SubscribeEvent
    public static void onKey(ScreenEvent.KeyPressed.Post event) {
        Screen screen = event.getScreen();
        Minecraft mc = Minecraft.getInstance();
        if (screen == null || screen instanceof AbstractContainerScreen<?> || mc.screen != screen) return;
        if (!screen.getClass().getName().startsWith("com.jams.relicforge.")) return;
        if (!mc.options.keyInventory.matches(event.getKeyCode(), event.getScanCode())) return;
        if (screen.getFocused() instanceof EditBox || screen instanceof Typing t && t.typing()) return;
        if (screen instanceof com.jams.relicforge.client.workshop.MinigameScreen m && m.escape()) return;
        screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
    }
}
