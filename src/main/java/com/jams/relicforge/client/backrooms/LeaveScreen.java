package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.LeaveAnswerPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Instrument family. Leave / Stay, asked at a door out of the Backrooms (LeaveConfirm on the server). Nothing else on it: the door
 * already said where it goes. Escape, or anything else taking the screen, is Stay.
 */
public class LeaveScreen extends Screen {
    private static final int W = 150, H = 62, BW = 60, BH = 18;

    private final int token;
    private boolean answered;
    private int left, top;

    public static void open(int token) {
        Minecraft.getInstance().setScreen(new LeaveScreen(token));
    }

    private LeaveScreen(int token) {
        super(Component.translatable("screen.relicforge.backrooms.leave"));
        this.token = token;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        int y = top + H - BH - 10;
        addRenderableWidget(new FitButton(left + 12, y, BW, BH, Component.translatable("screen.relicforge.backrooms.leave.go"), b -> answer(true)));
        addRenderableWidget(new FitButton(left + W - 12 - BW, y, BW, BH, Component.translatable("screen.relicforge.backrooms.leave.stay"), b -> answer(false)));
    }

    private void answer(boolean leave) {
        if (answered) return;
        answered = true;
        ModNetwork.CHANNEL.sendToServer(new LeaveAnswerPacket(token, leave));
        if (minecraft != null && minecraft.screen == this) minecraft.setScreen(null);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        ForgeFrame.window(g::fill, left, top, W, H, 0xD00F);
        int tw = font.width(title);
        g.drawCenteredString(font, title, left + W / 2, top + 12, ForgeFrame.VALUE);
        ForgeFrame.rule(g::fill, left + 10, left + W / 2 - tw / 2 - 6, top + 15);
        ForgeFrame.rule(g::fill, left + W / 2 + tw / 2 + 6, left + W - 10, top + 15);
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        answer(false);
    }

    @Override
    public void removed() {
        answer(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
