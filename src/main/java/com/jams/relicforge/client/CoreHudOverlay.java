package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Selected relic, Mana (blue) and Stamina (gold) bars, left of the hotbar.
 * Green pips above the icon count active toggles and channels.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CoreHudOverlay {
    private CoreHudOverlay() {}

    private static final int BAR_WIDTH = 62;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "spatial_core", CoreHudOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || !gui.shouldDrawSurvivalElements()) return;

        double maxMana = SpatialCore.max(player, ResourceKind.MANA);
        double maxStamina = SpatialCore.max(player, ResourceKind.STAMINA);
        boolean resourcesFull = ClientCoreState.mana >= maxMana - 0.01 && ClientCoreState.stamina >= maxStamina - 0.01;
        if (!ClientCoreState.anyEquipped() && resourcesFull) return;

        // Left of the offhand slot so it never overlaps vanilla elements.
        int x = width / 2 - 91 - 29 - 8 - (20 + BAR_WIDTH);
        int y = height - 21;

        int slot = ClientCoreState.selected;
        ItemStack stack = ClientCoreState.stack(slot);
        g.fill(x, y, x + 20, y + 20, 0x80000000);
        if (!stack.isEmpty()) {
            g.renderItem(stack, x + 2, y + 2);
            CastProfile profile = ClientCoreState.profile(slot);
            int cd = ClientCoreState.cooldown(slot);
            if (cd > 0 && profile != null && profile.cooldownTicks() > 0) {
                int h = (int) Math.ceil(20 * Math.min(1.0, cd / (double) profile.cooldownTicks()));
                g.fill(x, y + 20 - h, x + 20, y + 20, 0xA0000000);
            }
        }
        g.renderOutline(x, y, 20, 20, 0xFFFFD24A);

        int active = Integer.bitCount(ClientCoreState.toggledMask) + (ClientCoreState.channeling >= 0 ? 1 : 0);
        for (int i = 0; i < active; i++) g.fill(x + 1 + i * 4, y - 4, x + 4 + i * 4, y - 1, 0xFF55FF77);

        bar(g, x + 22, y + 4, ClientCoreState.mana / maxMana, 0xFF3A7BFF);
        bar(g, x + 22, y + 12, ClientCoreState.stamina / maxStamina, 0xFFE8C040);
    }

    private static void bar(GuiGraphics g, int x, int y, double fraction, int color) {
        double f = Double.isFinite(fraction) ? Math.max(0, Math.min(1, fraction)) : 0;
        g.fill(x, y, x + BAR_WIDTH, y + 5, 0xC0101018);
        g.fill(x + 1, y + 1, x + 1 + (int) Math.round((BAR_WIDTH - 2) * f), y + 4, color);
    }
}
