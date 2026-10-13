package com.jams.relicforge.client.ui;

import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The walnut and brass pieces the Hearth, the Athanor and the crafting minigames are drawn with (rf295), so they
 * match the Spatial Core and character sheet ({@link ForgeFrame}): the window, inset item slots, the "?" plate,
 * a brass heading with its rule.
 */
public final class WorkshopSkin {
    private WorkshopSkin() {}

    /** Solid walnut, for small wells and backings drawn over the window. */
    public static final int WALNUT = 0xFF1E1610, WELL = 0xFF1C150F, SLOT_BG = 0xFF100B08, DISABLED = 0xFF241A12;

    /** A framed walnut window. */
    public static void window(GuiGraphics g, int x, int y, int w, int h, long seed) {
        ForgeFrame.window(g::fill, x, y, w, h, seed);
    }

    /**
     * An item slot sunk into the wood: a dark edge, a shadow on the top and left and a lit lip on the bottom and right,
     * ringed in {@code edge} when it isn't plain (the output, the bottles). {@code pad} is the room around the item.
     */
    public static void slot(GuiGraphics g, int sx, int sy, int pad, int edge) {
        int x0 = sx - pad, y0 = sy - pad, x1 = sx + 16 + pad, y1 = sy + 16 + pad;
        g.fill(x0, y0, x1, y1, edge);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, SLOT_BG);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0xFF000000);
        g.fill(x0 + 1, y0 + 2, x0 + 2, y1 - 1, 0xFF000000);
        g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0x22FFE6A0);
        g.fill(x1 - 2, y0 + 2, x1 - 1, y1 - 2, 0x22FFE6A0);
    }

    /** The "?" plate in a window's top right corner; lit while hovered. */
    public static void help(GuiGraphics g, Font font, int x, int y, boolean hover) {
        g.fill(x, y, x + 12, y + 11, ForgeFrame.EDGE);
        g.fill(x + 1, y + 1, x + 11, y + 10, hover ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(g::fill, x + 1, y + 1, 10, 9, hover ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        g.drawString(font, "?", x + 4, y + 2, hover ? 0xFFFFE6A0 : ForgeFrame.BRASS_LIGHT, false);
    }

    /** A brass heading with a rule running on to {@code ruleTo}. Returns the heading's width. */
    public static int heading(GuiGraphics g, Font font, Component text, int x, int y, int ruleTo) {
        g.drawString(font, text, x, y, ForgeFrame.BRASS_LIGHT, true);
        int w = font.width(text);
        ForgeFrame.rule(g::fill, x + w + 4, ruleTo, y + 4);
        return w;
    }
}
