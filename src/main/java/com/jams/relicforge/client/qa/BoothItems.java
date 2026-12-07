package com.jams.relicforge.client.qa;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * The photo booth's item page (QA only, never opened in play): one page of the mod's items drawn at twice GUI size on
 * a plain slot grey, in rows of {@link #COLS}, so report.py can cut each item out by its place in the grid.
 */
final class BoothItems extends Screen {
    static final int COLS = 12, ROWS = 6, PER_PAGE = COLS * ROWS;
    /** One cell, in GUI pixels: a 16 px item at 2x plus a 4 px gutter. */
    static final int CELL = 36;
    private final List<Item> items;
    private final int page;

    BoothItems(List<Item> items, int page) {
        super(Component.literal("Photo booth"));
        this.items = items;
        this.page = page;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0xFF8B8B8B);
        int left = (width - COLS * CELL) / 2, top = (height - ROWS * CELL) / 2;
        for (int i = 0; i < PER_PAGE; i++) {
            int n = page * PER_PAGE + i;
            if (n >= items.size()) break;
            int x = left + (i % COLS) * CELL, y = top + (i / COLS) * CELL;
            g.fill(x, y, x + CELL - 2, y + CELL - 2, 0xFF373737);
            g.fill(x + 1, y + 1, x + CELL - 2, y + CELL - 2, 0xFFFFFFFF);
            g.fill(x + 1, y + 1, x + CELL - 3, y + CELL - 3, 0xFF8B8B8B);
            g.pose().pushPose();
            g.pose().translate(x + 1, y + 1, 0);
            g.pose().scale(2f, 2f, 1f);
            g.renderItem(new ItemStack(items.get(n)), 0, 0);
            g.pose().popPose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
