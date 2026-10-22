package com.jams.relicforge.client.crew;

import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;

/**
 * Crews: an offer of a place, sliding in on a walnut plaque: who offers it and, if they have one, their Crew's name.
 * It says nothing of how to take it; the Crew page lists it, and using them back takes it.
 */
final class CrewToast implements Toast {
    private static final int W = 180, H = 30;
    private final String from, crew;

    CrewToast(String from, String crew) {
        this.from = from;
        this.crew = crew;
    }

    @Override
    public int width() {
        return W;
    }

    @Override
    public int height() {
        return H;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
        Font font = toasts.getMinecraft().font;
        GuiCanvas c = GuiCanvas.fills(g);
        ForgeFrame.plaque(c::fill, 0, 0, W, H, ForgeFrame.BRASS & 0xFFFFFF);
        g.drawString(font, Component.translatable("crew.relicforge.toast.offer", from), 8, 6, ForgeFrame.BRASS_LIGHT, false);
        Component line = crew.isEmpty() ? Component.translatable("crew.relicforge.toast.new") : Component.literal(crew);
        g.drawString(font, line, 8, 17, ForgeFrame.INK, false);
        return time >= 8000L * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }
}
