package com.jams.relicforge.client.rune;

import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.guide.visual.WritDemo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Document family. A Writ Leaf held up to read (item.WritLeafItem): the folio it was torn from, its one lost word cut in it. Nothing else. */
public class WritLeafScreen extends Screen {
    private static final int W = 150, H = 166;
    private final String kind, word;
    private final int writ, chamber;

    public static void open(String kind, int writ, int chamber, String word) {
        Minecraft.getInstance().setScreen(new WritLeafScreen(kind, writ, chamber, word));
    }

    private WritLeafScreen(String kind, int writ, int chamber, String word) {
        super(Component.translatable("item.relicforge.writ_leaf"));
        this.kind = kind;
        this.writ = writ;
        this.chamber = chamber;
        this.word = word;
    }

    @Override
    protected void init() {
        com.jams.relicforge.client.UiSounds.page(0.8f, 0.5f); // the leaf held up
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        WritDemo.leaf(GuiCanvas.fills(g), (width - W) / 2, (height - H) / 2, W, H, kind, writ, chamber, word);
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
