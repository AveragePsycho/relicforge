package com.jams.relicforge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * Where the top-corner plaques sit (the tracked Ledger contract, the Annex haul), so they step clear of the vanilla
 * status effect icons, the relic panel when a narrow window pushes it into the top-left corner, and (through
 * {@code cornerHudOffset}) a minimap.
 */
public final class HudCorners {
    private HudCorners() {}

    /** The top of the first line of text in the top-right corner (below the Minimap relic's map when it's there, rf386). */
    public static int rightTop(Minecraft mc) {
        int top = Math.max(6, effectsBottom(mc) + 6) + ClientConfig.cornerHudOffset();
        int map = com.jams.relicforge.client.nav.ClientMinimap.bottom(true);
        return map > 0 ? Math.max(top, map + 8) : top;
    }

    /** The top of the first line of text in the top-left corner (below the Minimap relic's map when it's there, rf386). */
    public static int leftTop() {
        int top = 6 + ClientConfig.cornerHudOffset();
        int map = com.jams.relicforge.client.nav.ClientMinimap.bottom(false);
        return map > 0 ? Math.max(top, map + 8) : top;
    }

    /** True while the relic panel has moved to the top-left corner (the window is too narrow beside the hotbar). */
    public static boolean panelInCorner(Minecraft mc, int width, int height) {
        CoreHudOverlay.Layout l = CoreHudOverlay.layout(width, height, mc.options.renderDebug);
        return l.y() != height - CoreHudOverlay.SLOT;
    }

    /** The widest a top-right plaque may be without running under the boss bars in the middle. */
    public static int rightRoom(int width) {
        return Math.max(80, Math.min(220, width / 2 - 106));
    }

    /** {@code text} cut to {@code room} pixels with an ellipsis, or whole when it fits. */
    public static FormattedCharSequence fit(Font font, FormattedText text, int room) {
        if (font.width(text) <= room) return Language.getInstance().getVisualOrder(text);
        FormattedText cut = font.substrByWidth(text, Math.max(0, room - font.width("…")));
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of("…")));
    }

    /**
     * The bottom of the vanilla status effect icons in the top-right (0 when none show): helpful effects in a row at
     * y 1, harmful ones in a second row at y 27, each 24 tall, as {@code Gui.renderEffects} lays them out.
     */
    public static int effectsBottom(Minecraft mc) {
        if (mc.player == null) return 0;
        int bottom = 0;
        for (MobEffectInstance fx : mc.player.getActiveEffects()) {
            if (!fx.showIcon() || !IClientMobEffectExtensions.of(fx).isVisibleInGui(fx)) continue;
            bottom = Math.max(bottom, fx.getEffect().isBeneficial() ? 25 : 51);
        }
        if (bottom > 0 && mc.isDemo()) bottom += 15;
        return bottom;
    }
}
