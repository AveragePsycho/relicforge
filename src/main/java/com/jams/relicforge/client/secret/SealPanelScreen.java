package com.jams.relicforge.client.secret;

import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SealEntryPacket;
import com.jams.relicforge.network.SealPanelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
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
    static final int PLATE = 0xFF34373A, RIM = 0xFF1C1E20, KEY = 0xFF26282A, KEY_HOVER = 0xFF3E4246, INK = 0xFFD9CCA4,
            STRIP = 0xFF12100E, AMBER = 0xFFF2B648, DARK_LAMP = 0xFF3A2A18, BRASS = 0xFFC9A257;
    static final int COLS = 8, K = 22, GAP = 3, MAX = 12;

    private SealPanelPacket panel;
    private final List<Integer> keyed = new ArrayList<>();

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
        for (int i = 0; i < stamps.length; i++) CardArt.stamp(g, stamps[i], x0 + 5 + i * 16, y0 + 5, 2, 0xFF8A7A55);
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
        int lvx = x0 + w - 24, lvy = y0 + 30;
        g.fill(lvx + 5, lvy, lvx + 9, lvy + 20, hover == -2 ? BRASS : 0xFF8A6E3A);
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
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_BUTTON_CLICK_ON, 1.2f, 0.5f));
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
        if (!keyed.isEmpty()) keyed.remove(keyed.size() - 1);
    }

    void send() {
        if (keyed.isEmpty() || !keys()) return;
        ModNetwork.CHANNEL.sendToServer(new SealEntryPacket(panel.pos(), keyed.stream().mapToInt(Integer::intValue).toArray()));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, 1.0f, 0.6f));
        keyed.clear();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
