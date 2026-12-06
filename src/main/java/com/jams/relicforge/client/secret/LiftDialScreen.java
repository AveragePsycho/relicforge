package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.network.LiftDialPacket;
import com.jams.relicforge.network.LiftRidePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * Document family. Secrets step 5: a service lift's dial. No buttons, no numbers anyone can read: a steel plate with a brass stop for each
 * floor it goes to, written in the House Script ("down" and the floor's digits). Turn it to one and the lift goes.
 */
public class LiftDialScreen extends Screen {
    static final int PLATE = CardArt.Plate.STEEL, RIM = CardArt.Plate.RIM, BRASS = CardArt.Plate.BRASS, BRASS_LIT = CardArt.Plate.BRASS_LIT, STOP = CardArt.Plate.KEY;
    static final int S = 5, T = 2, GAP = 6;

    private final LiftDialPacket dial;

    LiftDialScreen(LiftDialPacket dial) {
        super(Component.empty());
        this.dial = dial;
    }

    public static void open(LiftDialPacket dial) {
        Minecraft.getInstance().setScreen(new LiftDialScreen(dial));
    }

    /** A stop's width: its glyphs side by side. */
    static int width(int[] glyphs) {
        return glyphs.length * (2 * S + T + GAP) - GAP + 16;
    }

    int stopH() {
        return 2 * S + T + 14;
    }

    int plateW() {
        int w = 80;
        for (int[] g : dial.glyphs()) w = Math.max(w, width(g) + 24);
        return w;
    }

    int plateH() {
        return dial.depths().size() * (stopH() + 8) + 24;
    }

    /** The stop under (mx, my), or -1. */
    int at(double mx, double my) {
        int x0 = (width - plateW()) / 2, y0 = (height - plateH()) / 2;
        for (int i = 0; i < dial.depths().size(); i++) {
            int w = width(dial.glyphs().get(i)), sx = x0 + (plateW() - w) / 2, sy = y0 + 12 + i * (stopH() + 8);
            if (mx >= sx && mx < sx + w && my >= sy && my < sy + stopH()) return i;
        }
        return -1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int w = plateW(), h = plateH(), x0 = (width - w) / 2, y0 = (height - h) / 2;
        g.fill(x0 - 3, y0 - 3, x0 + w + 3, y0 + h + 3, RIM);
        g.fill(x0, y0, x0 + w, y0 + h, PLATE);
        // Rivets in the corners.
        for (int[] c : new int[][] {{x0 + 4, y0 + 4}, {x0 + w - 7, y0 + 4}, {x0 + 4, y0 + h - 7}, {x0 + w - 7, y0 + h - 7}})
            g.fill(c[0], c[1], c[0] + 3, c[1] + 3, RIM);
        int hover = at(mx, my);
        for (int i = 0; i < dial.depths().size(); i++) {
            int[] glyphs = dial.glyphs().get(i);
            int sw = width(glyphs), sx = x0 + (w - sw) / 2, sy = y0 + 12 + i * (stopH() + 8);
            int ink = i == hover ? BRASS_LIT : BRASS;
            g.fill(sx - 1, sy - 1, sx + sw + 1, sy + stopH() + 1, ink);
            g.fill(sx, sy, sx + sw, sy + stopH(), STOP);
            for (int k = 0; k < glyphs.length; k++) CardArt.glyph(g, glyphs[k], sx + 8 + k * (2 * S + T + GAP), sy + 7, S, T, ink);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = at(mx, my);
        if (i >= 0 && button == 0) {
            ModNetwork.CHANNEL.sendToServer(new LiftRidePacket(dial.pos(), dial.depths().get(i)));
            UiSounds.click(0.6f, 0.25f);
            onClose();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
