package com.jams.relicforge.client.juice;

import com.jams.relicforge.RelicForge;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * The juice pass's screen marks (rf442): the hit mark round the crosshair (white, gold for a crit, a wider red cross for a
 * kill, growing with the blow's weight), and the banner a big moment puts across the upper screen (a relic levelling, a
 * mutation waking, a set bonus on, an artifact broken).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class JuiceOverlays {
    private JuiceOverlays() {}

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "juice_hit_mark", JuiceOverlays::hitMark);
        event.registerAbove(VanillaGuiOverlay.TITLE_TEXT.id(), "juice_banner", JuiceOverlays::banner);
        event.registerAbove(VanillaGuiOverlay.TITLE_TEXT.id(), "satchel_reveal", SatchelReveal::render); // rf481
    }

    // --- the hit mark -----------------------------------------------------------------------------------------------

    private static void hitMark(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (JuiceClient.markAt < 0 || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        long t = Util.getMillis() - JuiceClient.markAt;
        long life = JuiceClient.markKill ? 420 : 240;
        if (t > life) return;
        float a = 1 - t / (float) life;
        float w = JuiceClient.markWeight;
        int colour = JuiceClient.markKill ? 0xFF4040 : JuiceClient.markCrit ? 0xFFD860 : 0xFFFFFF;
        // The cross opens out as it fades; a kill's starts wider and stays longer.
        int gap = 3 + Math.round(2 * w) + (int) (t / 60) + (JuiceClient.markKill ? 1 : 0);
        int len = 3 + Math.round(3 * w) + (JuiceClient.markKill ? 2 : 0);
        int argb = ((int) (a * 255) << 24) | colour;
        int cx = width / 2, cy = height / 2;
        for (int q = 0; q < 4; q++) {
            int sx = (q & 1) == 0 ? 1 : -1, sy = (q & 2) == 0 ? 1 : -1;
            for (int i = 0; i < len; i++) {
                int x = cx + sx * (gap + i), y = cy + sy * (gap + i);
                g.fill(x, y, x + 1, y + 1, argb);
                if (JuiceClient.markKill || w > 0.6f) g.fill(x + sx, y, x + sx + 1, y + 1, argb); // heavier strokes
            }
        }
    }

    // --- banners ----------------------------------------------------------------------------------------------------

    private static Component title, line;
    private static int bannerColour;
    private static long bannerAt = -1;
    private static final long IN = 180, HOLD = 2400, OUT = 600;

    static void banner(@Nullable Component title, @Nullable Component line, int rgb) {
        if (title == null) return;
        JuiceOverlays.title = title;
        JuiceOverlays.line = line;
        bannerColour = rgb & 0xFFFFFF;
        bannerAt = Util.getMillis();
    }

    static void clear() {
        bannerAt = -1;
        title = line = null;
    }

    private static void banner(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (bannerAt < 0 || title == null || mc.options.hideGui) return;
        long t = Util.getMillis() - bannerAt;
        if (t > IN + HOLD + OUT) {
            clear();
            return;
        }
        float alpha = t < IN ? t / (float) IN : t > IN + HOLD ? 1 - (t - IN - HOLD) / (float) OUT : 1;
        float pop = t < IN ? 1.25f - 0.25f * (t / (float) IN) : 1;   // lands a touch big, then settles
        Font font = mc.font;
        int y = (int) (height * 0.22f);
        int a = Mth.clamp((int) (alpha * 255), 4, 255) << 24;

        // A dark band behind it, fading out at its ends, with a hairline of its colour through it.
        int tw = font.width(title) * 2, bw = Math.max(tw, line == null ? 0 : font.width(line)) + 60;
        int bx = width / 2 - bw / 2, by = y - 6, bh = line == null ? 30 : 42;
        int band = (int) (alpha * 0.55f * 255) << 24;
        for (int i = 0; i < bw; i++) {
            float edge = Math.min(1, Math.min(i, bw - 1 - i) / 30f);
            int col = ((int) (((band >>> 24) & 0xFF) * edge) << 24) | 0x0A0806;
            g.fill(bx + i, by, bx + i + 1, by + bh, col);
            int hair = ((int) (alpha * 200 * edge) << 24) | bannerColour;
            g.fill(bx + i, by, bx + i + 1, by + 1, hair);
            g.fill(bx + i, by + bh - 1, bx + i + 1, by + bh, hair);
        }

        g.pose().pushPose();
        g.pose().translate(width / 2f, y + 8, 0);
        g.pose().scale(2 * pop, 2 * pop, 1);
        g.drawString(font, title, -font.width(title) / 2, -4, a | bannerColour, true);
        g.pose().popPose();
        if (line != null) g.drawString(font, line, width / 2 - font.width(line) / 2, y + 22, a | 0xE8E0D0, true);
    }
}
