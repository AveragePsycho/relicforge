package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.item.WorkpieceItem;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * While a workpiece is in either hand: a heat bar above the hotbar with the time it stays workable
 * ("Workable 1:12"), flashing in its last ten seconds, then "Cooled: reheat it" once it's too cold.
 * Also feeds {@link WorkpieceItem}'s item bar the client's clock.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HeatHud {
    private HeatHud() {}

    private static final int W = 120;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        WorkpieceItem.clock = () -> {
            Minecraft mc = Minecraft.getInstance();
            return mc.level == null ? -1 : mc.level.getGameTime();
        };
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "workpiece_heat", HeatHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui || mc.screen != null) return;
        ItemStack stack = WorkpieceNbt.is(player.getMainHandItem()) ? player.getMainHandItem()
                : WorkpieceNbt.is(player.getOffhandItem()) ? player.getOffhandItem() : ItemStack.EMPTY;
        if (stack.isEmpty()) return;
        long now = mc.level.getGameTime();
        double heat = WorkpieceNbt.heat(stack, now);
        int left = WorkpieceNbt.workableTicks(stack, now);
        // Heat rework (Jams 2026-12-17): a cast is cold work except while it's being forged, so a cold cast shows no clock.
        if (heat <= 0 && WorkpieceNbt.read(stack).cast()) return;
        // Above the action-bar message (the burn warning) and the armour row.
        int x = width / 2 - W / 2, y = height - (gui.shouldDrawSurvivalElements() ? 86 : 74);
        // A brass-framed bar, the Spatial Core's HUD look (rf310).
        g.fill(x - 2, y - 2, x + W + 2, y + 6, 0xFF0A0705);
        g.fill(x - 1, y - 1, x + W + 1, y + 5, com.jams.relicforge.core.ui.ForgeFrame.BRASS_DARK);
        g.fill(x, y, x + W, y + 4, com.jams.relicforge.core.ui.ForgeFrame.FIELD);
        double fill = Math.max(0, Math.min(1, heat));
        int colour = 0xFF000000 | WorkpieceNbt.heatColor(heat);
        boolean urgent = left > 0 && left < 200 && (now / 4) % 2 == 0;
        g.fill(x, y, x + (int) Math.round(W * fill), y + 4, urgent ? 0xFFFFFFFF : colour);
        // The workable line: below it the anvil and the trough won't take it.
        int mark = x + (int) Math.round(W * WorkpieceNbt.WORKABLE);
        g.fill(mark, y - 2, mark + 1, y + 6, 0xFF6FA8E0);
        Component text;
        int textColour;
        if (left > 0) {
            int s = (left + 19) / 20;
            text = Component.translatable("hud.relicforge.workpiece.workable", String.format("%d:%02d", s / 60, s % 60));
            textColour = left < 200 ? 0xFFFF6A50 : 0xFFFFD08A;
        } else if (WorkpieceNbt.read(stack).done(com.jams.relicforge.core.workshop.Stage.HEAT)) {
            text = Component.translatable("hud.relicforge.workpiece.cold");
            textColour = 0xFF8FC0F0;
        } else {
            text = Component.translatable("hud.relicforge.workpiece.unheated");
            textColour = com.jams.relicforge.core.ui.ForgeFrame.INK;
        }
        g.drawString(mc.font, text, width / 2 - mc.font.width(text) / 2, y - 11, textColour, true);
    }
}
