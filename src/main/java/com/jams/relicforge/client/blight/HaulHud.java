package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.annex.Haul;
import com.jams.relicforge.client.HudCorners;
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
 * The haul in the Annex (part 5, step 2): a plaque at the top left while you're there (top right when a narrow window
 * has put the relic panel there), counting what you carry that isn't yours until you get out, and a line on each haul
 * item's tooltip.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HaulHud {
    private HaulHud() {}

    private static final ResourceLocation ANNEX = RelicForge.id("annex");
    private static final int BLUE = 0x2E9BFF;
    /** The region's Attention, as the server last sent it (step 3). */
    private static float attention;

    public static void attention(float value) {
        attention = value;
    }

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
        int w = Math.max(mc.font.width(line), Math.round(mc.font.width(hint) * 0.75f));
        // Top left; but when a narrow window has put the relic panel there, top right under the Ledger tracker.
        int x, y;
        if (HudCorners.panelInCorner(mc, width, height)) {
            int ledger = LedgerHud.height();
            x = width - w - 40;
            y = HudCorners.rightTop(mc) + (ledger > 0 ? ledger + 4 : 0);
        } else {
            x = 6;
            y = HudCorners.leftTop();
        }
        ForgeFrame.plaque(g::fill, x - 5, y - 4, w + 10, 23, BLUE);
        g.drawString(mc.font, line, x, y, ForgeFrame.INK, true);
        g.pose().pushPose();
        g.pose().translate(x, y + 10, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(mc.font, hint, 0, 0, ForgeFrame.MUTED, true);
        g.pose().popPose();
        ring(g, mc, x + w + 22, y + 7);
    }

    /**
     * Attention as a ring of 40 cells that fill clockwise from the top, the stage marks (25, 50, 75) brighter, and the
     * number inside. It turns from the Annex's blue to red as it climbs.
     */
    private static void ring(GuiGraphics g, Minecraft mc, int cx, int cy) {
        int cells = 40;
        float lit = attention / 100f * cells;
        int colour = attention >= 75 ? 0xFF4A3A : attention >= 50 ? 0xFF9A3A : attention >= 25 ? 0xFFE04A : BLUE;
        for (int i = 0; i < cells; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / cells;
            int px = cx + (int) Math.round(Math.cos(a) * 11), py = cy + (int) Math.round(Math.sin(a) * 11);
            boolean mark = i % 10 == 0 && i > 0;
            int c = i < lit ? 0xFF000000 | colour : mark ? 0xFF8A8A9A : 0xFF3A3A44;
            g.fill(px - 1, py - 1, px + 1, py + 1, c);
        }
        String n = String.valueOf((int) attention);
        g.drawString(mc.font, n, cx - mc.font.width(n) / 2, cy - 4, 0xFF000000 | colour, true);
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
