package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.annex.Haul;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The haul in the Annex (part 5, step 2): a plaque at the top left while you're there, counting what you carry that
 * isn't yours until you get out, and a line on each haul item's tooltip.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HaulHud {
    private HaulHud() {}

    private static final ResourceLocation ANNEX = RelicForge.id("annex");
    private static final int BLUE = 0x2E9BFF;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "annex_haul", HaulHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || mc.options.renderDebug) return;
        if (!mc.level.dimension().location().equals(ANNEX)) return;
        Component line = Component.translatable("annex.relicforge.haul_hud", Haul.count(mc.player.getInventory()));
        Component hint = Component.translatable("annex.relicforge.haul_hud_hint");
        int x = 6, y = 6;
        int w = Math.max(mc.font.width(line), Math.round(mc.font.width(hint) * 0.75f));
        ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, 23, BLUE);
        g.drawString(mc.font, line, x, y, ForgeFrame.INK, true);
        g.pose().pushPose();
        g.pose().translate(x, y + 10, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(mc.font, hint, 0, 0, ForgeFrame.MUTED, true);
        g.pose().popPose();
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class Tips {
        private Tips() {}

        @SubscribeEvent
        public static void onTooltip(ItemTooltipEvent event) {
            if (Haul.is(event.getItemStack())) event.getToolTip().add(1, Component.translatable("annex.relicforge.haul_tip").withStyle(ChatFormatting.AQUA));
        }
    }
}
