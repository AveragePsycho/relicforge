package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.ForgeFrame;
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

/** Draws the variant HP number on a small plaque beside the vanilla hearts. The hearts themselves are untouched. */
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

        String text = text(player);
        Font font = gui.getFont();
        int x = width / 2 - 91 - font.width(text) - 6; // just left of the heart row
        int y = top(height) + 3;
        // Pain: paying health makes the plaque throb red for a moment, in step with the heartbeat.
        float pulse = com.jams.relicforge.client.juice.PainClient.plaque(partialTick);
        if (pulse > 0.01f) {
            graphics.fill(x - 5, top(height) - 2, x + font.width(text) + 4, top(height) + PLAQUE_H + 2, ((int) (pulse * 170) << 24) | 0xE02828);
        }
        // On a small walnut plaque with a red line along its top, like the other HUD labels.
        ForgeFrame.plaque(graphics::fill, x - 3, top(height), font.width(text) + 5, PLAQUE_H, 0xC03030);
        graphics.drawString(font, text, x, y - 1, 0xFF8A8A, true);
    }

    static final int PLAQUE_H = 12;

    /** The top of the number's plaque; it runs {@link #PLAQUE_H} down from there. */
    static int top(int height) {
        return height - 42;
    }

    private static String text(Player player) {
        return (int) Math.ceil(VariantHealth.current(player)) + " / " + (int) Math.ceil(VariantHealth.max(player));
    }

    /**
     * The left edge of the number's plaque this frame, so the stack row above the relic panel can stop short of it
     * ({@code Integer.MAX_VALUE} when it isn't drawn: creative, spectator or the HUD hidden).
     */
    static int left(Minecraft mc, int width) {
        Player player = mc.player;
        if (player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer() || mc.options.hideGui) return Integer.MAX_VALUE;
        return width / 2 - 91 - mc.font.width(text(player)) - 6 - 4;
    }
}
