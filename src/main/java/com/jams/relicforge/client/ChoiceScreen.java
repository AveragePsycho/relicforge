package com.jams.relicforge.client;

import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.ChoiceAnswerPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Instrument family. Pick one (evolve.Choices on the server): a boss evolution's pick, what an Ashen relic burns off or which relic a
 * Knotted one is tied to. One button an option; Escape picks nothing, and the relic waits to be picked another time.
 */
public class ChoiceScreen extends Screen {
    private static final int W = 220, BH = 18, GAP = 3, PAD = 12, HEAD = 26;

    private final int token;
    private final List<Component> options;
    private boolean answered;
    private int left, top, h;

    public static void open(int token, Component title, List<Component> options) {
        Minecraft.getInstance().setScreen(new ChoiceScreen(token, title, options));
    }

    private ChoiceScreen(int token, Component title, List<Component> options) {
        super(title);
        this.token = token;
        this.options = options;
    }

    @Override
    protected void init() {
        h = HEAD + options.size() * (BH + GAP) - GAP + PAD;
        left = (width - W) / 2;
        top = Math.max(4, (height - h) / 2);
        for (int i = 0; i < options.size(); i++) {
            int pick = i;
            addRenderableWidget(new FitButton(left + PAD, top + HEAD + i * (BH + GAP), W - 2 * PAD, BH, options.get(i), b -> answer(pick)));
        }
    }

    private void answer(int picked) {
        if (answered) return;
        answered = true;
        ModNetwork.CHANNEL.sendToServer(new ChoiceAnswerPacket(token, picked));
        if (minecraft != null && minecraft.screen == this) minecraft.setScreen(null);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        ForgeFrame.window(g::fill, left, top, W, h, 0xD00F);
        int tw = font.width(title);
        g.drawCenteredString(font, title, left + W / 2, top + 10, ForgeFrame.VALUE);
        ForgeFrame.rule(g::fill, left + 10, left + W / 2 - tw / 2 - 6, top + 13);
        ForgeFrame.rule(g::fill, left + W / 2 + tw / 2 + 6, left + W - 10, top + 13);
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        answer(-1);
    }

    @Override
    public void removed() {
        answer(-1);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
