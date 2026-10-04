package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Draws the variant HP number beside the vanilla hearts. The hearts themselves are untouched. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class VariantHealthOverlay {
    private VariantHealthOverlay() {}

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.PLAYER_HEALTH.id(), "variant_health", VariantHealthOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || !gui.shouldDrawSurvivalElements()) return;

        String text = (int) Math.ceil(VariantHealth.current(player)) + " / " + (int) Math.ceil(VariantHealth.max(player));
        Font font = gui.getFont();
        int x = width / 2 - 91 - font.width(text) - 4; // just left of the heart row
        int y = height - 39;
        graphics.drawString(font, text, x, y, 0xFF6B6B, true);
    }
}
