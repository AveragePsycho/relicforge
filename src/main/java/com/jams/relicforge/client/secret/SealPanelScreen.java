package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SealEntryPacket;
import com.jams.relicforge.network.SealPanelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Document family. Secrets step 6: a shut seal site's panel. A steel plate with a key for every House Script glyph (in the script's own
 * order, which tells nobody anything), a strip that shows what's been keyed, a lever to send it, and a row of lamps: one
 * for each Fact the site still wants, lit as they're answered. No words anywhere. Backspace or right-click takes the
 * last glyph off; Enter or the lever sends. Where nothing still wanted is keyed (rf675) it's the plate and lamps alone.
 */
public class SealPanelScreen extends Screen {
    static final int PLATE = CardArt.Plate.STEEL, RIM = CardArt.Plate.RIM, KEY = CardArt.Plate.KEY, KEY_HOVER = CardArt.Plate.KEY_HOVER, INK = CardArt.Plate.INK,
            STRIP = CardArt.Plate.STRIP, AMBER = CardArt.Plate.AMBER, DARK_LAMP = CardArt.Plate.DARK_LAMP, BRASS = CardArt.Plate.BRASS;
    static final int COLS = 8, K = 22, GAP = 3, MAX = 12;

    private SealPanelPacket panel;
    private final List<Integer> keyed = new ArrayList<>();
    /** What the pointer was over last frame, so moving onto a key or the lever ticks once. */
    private int lastHover = -1;

    SealPanelScreen(SealPanelPacket panel) {
        super(Component.empty());
        this.panel = panel;
    }

    /** Opens it, or (already open on this site) just updates its lamps. */
    public static void open(SealPanelPacket p) {
        if (Minecraft.getInstance().screen instanceof SealPanelScreen s && s.panel.pos().equals(p.pos())) {
            s.panel = p;
            return;
        }
        Minecraft.getInstance().setScreen(new SealPanelScreen(p));
    }

    /** The glyphs it has keys for, in glyph order. */
    int[] keyset() {
        if (panel.only().length > 0) {
            int[] k = panel.only().clone();
            java.util.Arrays.sort(k);
            return k;
        }
        int[] all = new int[HouseScript.COUNT];
        for (int i = 0; i < all.length; i++) all[i] = i;
        return all;
    }

    int rows() {
        return (keyset().length + COLS - 1) / COLS;
    }

    boolean keys() {
        return panel.keys();
    }

    int w() {
        if (!keys()) return Math.max(60, panel.lamps() * 12 + 24);
        return COLS * (K + GAP) - GAP + 24;
    }

    int h() {
        if (!keys()) return 24;
        return 34 + 22 + rows() * (K + GAP) + 12;
    }

    int x0() {
        return (width - w()) / 2;
    }

    int y0() {
        return (height - h()) / 2;
    }

    /** The glyph key under (mx, my), -2 the lever, or -1. */
    int at(double mx, double my) {
        if (!keys()) return -1;
        int kx = x0() + 12, ky = y0() + 56;
        int[] ks = keyset();
        for (int i = 0; i < ks.length; i++) {
            int x = kx + (i % COLS) * (K + GAP), y = ky + (i / COLS) * (K + GAP);
            if (mx >= x && mx < x + K && my >= y && my < y + K) return ks[i];
        }
        int lx = x0() + w() - 24, ly = y0() + 30;
        if (mx >= lx && mx < lx + 14 && my >= ly && my < ly + 20) return -2;
        return -1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int x0 = x0(), y0 = y0(), w = w(), h = h();
        g.fill(x0 - 3, y0 - 3, x0 + w + 3, y0 + h + 3, RIM);
        g.fill(x0, y0, x0 + w, y0 + h, PLATE);
        // Final review Q1 A: the seals' stamps, pressed into the plate's corner.
        int[] stamps = panel.stamps();
        for (int i = 0; i < stamps.length; i++) CardArt.stamp(g, stamps[i], x0 + 5 + i * 16, y0 + 5, 2, CardArt.Plate.STAMP);
        // The lamps: one per Fact wanted here.
        int n = panel.lamps(), lw = 8, lg = 4, lx = x0 + (w - (n * (lw + lg) - lg)) / 2;
        for (int i = 0; i < n; i++) {
            int x = lx + i * (lw + lg);
            g.fill(x - 1, y0 + 7, x + lw + 1, y0 + 17, RIM);
            g.fill(x, y0 + 8, x + lw, y0 + 16, i < panel.lit() ? AMBER : DARK_LAMP);
        }
        if (!keys()) {
            super.render(g, mx, my, pt);
            return;
        }
        // The strip: what's keyed.
        int sx = x0 + 12, sy = y0 + 26, sw = w - 44;
        g.fill(sx, sy, sx + sw, sy + 24, STRIP);
        for (int i = 0; i < keyed.size(); i++) CardArt.glyph(g, keyed.get(i), sx + 4 + i * 14, sy + 5, 6, 2, INK);
        // The lever.
        int hover = at(mx, my);
        if (hover != lastHover && (hover >= 0 || hover == -2)) UiSounds.hover();
        lastHover = hover;
        int lvx = x0 + w - 24, lvy = y0 + 30;
        g.fill(lvx + 5, lvy, lvx + 9, lvy + 20, hover == -2 ? BRASS : CardArt.Plate.LEVER);
        g.fill(lvx + 2, lvy, lvx + 12, lvy + 5, BRASS);
        // The keys.
        int kx = x0 + 12, ky = y0 + 56;
        int[] ks = keyset();
        for (int i = 0; i < ks.length; i++) {
            int gl = ks[i], x = kx + (i % COLS) * (K + GAP), y = ky + (i / COLS) * (K + GAP);
            g.fill(x, y, x + K, y + K, gl == hover ? KEY_HOVER : KEY);
            CardArt.glyph(g, gl, x + 5, y + 5, 5, 2, INK);
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1) {
            back();
            return true;
        }
        int a = at(mx, my);
        if (a == -2) {
            send();
            return true;
        }
        if (a >= 0 && keyed.size() < MAX) {
            keyed.add(a);
            UiSounds.key(1.2f);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            back();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    void back() {
        if (keyed.isEmpty()) return;
        keyed.remove(keyed.size() - 1);
        UiSounds.key(0.8f);
    }

    void send() {
        if (keyed.isEmpty() || !keys()) return;
        ModNetwork.CHANNEL.sendToServer(new SealEntryPacket(panel.pos(), keyed.stream().mapToInt(Integer::intValue).toArray()));
        UiSounds.lever(1.0f);
        keyed.clear();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
