package com.jams.relicforge.client.advancement;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.advancements.FrameType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * The advancement binder's drawing (2026-10-20): the textures tools/gen_binder_textures.py writes, and the few things
 * drawn with fills (the title label, pencil and ink lines, the sticky-note hover, tally marks). Everything is in GUI
 * pixels, laid out like vanilla's AdvancementsScreen so its scroll and click maths still hold.
 */
public final class BinderArt {
    /** The page's margin rules (red, then green) and the pencilled notes in it. */
    public static final int MARGIN_RED = 0xC8D9746E, MARGIN_RED_FAINT = 0x78D9746E, MARGIN_GREEN = 0xC85E9A6A, MARGIN_NOTE = 0xB46F6A62;
    private BinderArt() {}

    static final ResourceLocation BOARD = tex("board"), FRAMES = tex("frames"), DIVIDER_TABS = tex("dividers"), STAINS = tex("stains"),
            DOODLES = tex("doodles"), TOAST = tex("toast");
    static final ResourceLocation VANILLA_TABS = new ResourceLocation("textures/gui/advancements/tabs.png");

    public static final int PAPER = 0xFFEFE6D0, INK_BLUE = 0xFF24418F, PENCIL = 0xFF6F6A62, RED_PEN = 0xFFC0302A, DARK_INK = 0xFF1F1A14,
            GRAPHITE = 0xFF5A5348, LABEL = 0xFFF3ECD8, LABEL_INK = 0xFF2B2620, NOTE = 0xFFF6E27C;

    /** Each divider's paper tile and its size (BinderBook.DIVIDERS order). */
    private static final int[][] PAPER_SIZE = {{32, 32}, {36, 36}, {32, 32}, {40, 40}, {36, 36}, {48, 8}, {64, 64}, {32, 32}, {40, 40}, {32, 32}};

    static ResourceLocation tex(String name) {
        return new ResourceLocation(RelicForge.MODID, "textures/gui/binder/" + name + ".png");
    }

    /** Tiles the divider's paper over the page (234x113 at x, y), shifted by the scroll so it moves with the tree. */
    static void paper(GuiGraphics g, int divider, int x, int y, int scrollX, int scrollY) {
        ResourceLocation tex = tex("bg_" + BinderBook.DIVIDERS.get(divider));
        int tw = PAPER_SIZE[divider][0], th = PAPER_SIZE[divider][1];
        int ox = Math.floorMod(scrollX, tw) - tw, oy = Math.floorMod(scrollY, th) - th;
        for (int ty = oy; ty < 113; ty += th)
            for (int tx = ox; tx < 234; tx += tw)
                g.blit(tex, x + tx, y + ty, 0, 0, tw, th, tw, th);
    }

    /** A coffee ring (kind 0-3) or drip (4), 48x48 GUI pixels, at its centre. */
    static void stain(GuiGraphics g, int kind, int cx, int cy, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        g.blit(STAINS, cx - 24, cy - 24, 48, 48, kind * 192, 0, 192, 192, 960, 192);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** A pencil doodle (0 creature, 1 arrow, 2 smiley, 3 star), 24x16. */
    static void doodle(GuiGraphics g, int kind, int x, int y) {
        RenderSystem.enableBlend();
        g.blit(DOODLES, x, y, kind * 24, 0, 24, 16, 96, 16);
    }

    /** The board over everything but the tooltips: bookcloth, rings, the page's edges and dog-ear (window at x, y). */
    static void board(GuiGraphics g, int x, int y) {
        RenderSystem.enableBlend();
        g.blit(BOARD, x - 2, y - 1, 0, 0, 264, 152, 264, 152);
    }

    /** The typed title label taped to the board, and the count of filed pages on the right. */
    static void label(GuiGraphics g, Font font, int x, int y, String title, String count) {
        int w = font.width(title) + 10;
        g.fill(x + 7, y + 4, x + 7 + w, y + 15, LABEL);
        g.fill(x + 7, y + 14, x + 7 + w, y + 15, 0xFFC9BC9C);
        g.drawString(font, title, x + 12, y + 6, LABEL_INK, false);
        tape(g, x + 4, y + 3, 7, 5);
        tape(g, x + w + 3, y + 10, 7, 5);
        g.drawString(font, count, x + 252 - font.width(count) - 10, y + 6, 0xC8E4C9B8, false);
    }

    static void tape(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0x96E9DDB4);
        for (int i = 0; i < h; i += 2) {
            g.fill(x - 1, y + i, x, y + i + 1, 0x4BE9DDB4);
            g.fill(x + w, y + i + 1, x + w + 1, y + i + 2, 0x4BE9DDB4);
        }
    }

    /** A frame from frames.png: the frame type's column (redacted = column 3), done row 0 or not-yet row 1. */
    static void frame(GuiGraphics g, FrameType type, boolean redacted, boolean done, int x, int y) {
        int col = redacted ? 3 : switch (type) {
            case TASK -> 0;
            case GOAL -> 1;
            case CHALLENGE -> 2;
        };
        RenderSystem.enableBlend();
        g.blit(FRAMES, x, y, col * 26, done ? 0 : 26, 26, 26, 104, 52);
    }

    /** The icon, faded to a pencil ghost while the page isn't done. */
    static void icon(GuiGraphics g, ItemStack icon, int x, int y, boolean done) {
        g.renderFakeItem(icon, x, y);
        if (!done) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(x, y, x + 16, y + 16, 0xA8EFE6D0);
            g.pose().popPose();
        }
    }

    /** A horizontal line in blue ink (done) or broken pencil (not yet). */
    static void hLine(GuiGraphics g, int x0, int x1, int y, boolean done) {
        int a = Math.min(x0, x1), b = Math.max(x0, x1);
        if (done) g.fill(a, y, b + 1, y + 1, 0xC824418F);
        else for (int p = a; p <= b; p += 3) g.fill(p, y, Math.min(p + 2, b + 1), y + 1, 0x966F6A62);
    }

    static void vLine(GuiGraphics g, int x, int y0, int y1, boolean done) {
        int a = Math.min(y0, y1), b = Math.max(y0, y1);
        if (done) g.fill(x, a, x + 1, b + 1, 0xC824418F);
        else for (int p = a; p <= b; p += 3) g.fill(x, p, x + 1, Math.min(p + 2, b + 1), 0x966F6A62);
    }

    /** A red pen tick, 7x5. */
    static void tick(GuiGraphics g, int x, int y) {
        int[][] pts = {{0, 2}, {1, 3}, {2, 4}, {3, 3}, {4, 2}, {5, 1}, {6, 0}};
        for (int[] p : pts) {
            g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, RED_PEN);
            if (p[0] >= 2) g.fill(x + p[0], y + p[1] + 1, x + p[0] + 1, y + p[1] + 2, 0x8CC0302A);
        }
    }

    /** Progress as pencil tallies, four strokes and a slash; the rest faint. Returns the x after them. */
    static int tally(GuiGraphics g, int x, int y, int done, int of) {
        int cx = x;
        for (int k = 0; k < of; k++) {
            int col = k < done ? 0xE62B2B2B : 0x5A6F6A62;
            if (k % 5 == 4) {
                for (int i = 0; i < 10; i++) g.fill(cx - 9 + i, y + 6 - i * 6 / 10, cx - 8 + i, y + 7 - i * 6 / 10, col);
                cx += 4;
            } else {
                g.fill(cx, y, cx + 1, y + 7, col);
                cx += 2;
            }
        }
        return cx;
    }

    /**
     * The hover: a sticky note with the title in ink, the description in graphite, and a footer line (tallies and a
     * count while in progress, "Filed" and a tick once done). Kept on screen.
     */
    static void note(GuiGraphics g, Font font, int x, int y, int screenW, int screenH, FormattedCharSequence title,
                     List<FormattedCharSequence> desc, String footer, int tallyDone, int tallyOf, boolean done) {
        int w = font.width(title);
        for (FormattedCharSequence l : desc) w = Math.max(w, font.width(l));
        int footW = footer == null ? 0 : font.width(footer) + (tallyOf > 0 && tallyOf <= 30 ? tallyWidth(tallyOf) + 6 : 0) + (done ? 10 : 0);
        w = Math.max(w, footW) + 10;
        int lines = 1 + desc.size() + (footer == null ? 0 : 1);
        int h = lines * 10 + 6;
        if (x + w > screenW - 4) x = Math.max(4, screenW - 4 - w);
        if (y + h > screenH - 4) y = Math.max(4, screenH - 4 - h);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x + 2, y + 3, x + w + 2, y + h + 3, 0x462A1E10);
        g.fill(x, y, x + w, y + h, NOTE);
        g.fill(x, y, x + w, y + 3, 0xFFE2CB6C);
        for (int k = 0; k < 6; k++) {                                   // dog-eared bottom-right corner
            g.fill(x + w - 6 + k, y + h - 1 - k, x + w, y + h - k, 0xFFF8EBA0);
            g.fill(x + w - 6 + k, y + h - 1 - k, x + w - 5 + k, y + h - k, 0xFFC9B45A);
        }
        int ty = y + 5;
        g.drawString(font, title, x + 5, ty, DARK_INK, false);
        for (FormattedCharSequence l : desc) g.drawString(font, l, x + 5, ty += 10, GRAPHITE, false);
        if (footer != null) {
            ty += 10;
            int fx = x + 5;
            if (tallyOf > 0 && tallyOf <= 30) fx = tally(g, fx, ty, tallyDone, tallyOf) + 6;
            g.drawString(font, footer, fx, ty, done ? RED_PEN : 0xFF8A8070, false);
            if (done) tick(g, fx + font.width(footer) + 3, ty + 1);
        }
        g.pose().popPose();
    }

    private static int tallyWidth(int of) {
        int w = 0;
        for (int k = 0; k < of; k++) w += k % 5 == 4 ? 4 : 2;
        return w;
    }

    // --- tabs --------------------------------------------------------------------------------------------------------

    /** Where vanilla puts tab {@code index} (AdvancementTabType's layout): x, y relative to the window, and the side. */
    static int[] tabPos(int index) {
        int i = index % 26;
        if (i < 8) return new int[] {32 * i, -28, 0, i, 8};
        i -= 8;
        if (i < 8) return new int[] {32 * i, 136, 1, i, 8};
        i -= 8;
        if (i < 5) return new int[] {-28, 28 * i, 2, i, 5};
        i -= 5;
        return new int[] {248, 28 * i, 3, i, 5};
    }

    static boolean overTab(int index, int wx, int wy, double mx, double my) {
        int[] p = tabPos(index);
        int w = p[2] < 2 ? 28 : 32, h = p[2] < 2 ? 32 : 28;
        return mx > wx + p[0] && mx < wx + p[0] + w && my > wy + p[1] && my < wy + p[1] + h;
    }

    /** Vanilla's grey tab, for other mods' tabs while the binder is open. */
    static void vanillaTab(GuiGraphics g, int index, int wx, int wy, boolean selected) {
        int[] p = tabPos(index);
        int[][] side = {{0, 0, 28, 32}, {84, 0, 28, 32}, {0, 64, 32, 28}, {96, 64, 32, 28}};
        int[] s = side[p[2]];
        int u = s[0];
        if (p[3] > 0) u += s[2];
        if (p[3] == p[4] - 1) u += s[2];
        g.blit(VANILLA_TABS, wx + p[0], wy + p[1], u, selected ? s[1] + s[3] : s[1], s[2], s[3]);
    }

    /** An index divider in its colour, turned to face out of whichever side of the window vanilla puts the tab on. */
    static void dividerTab(GuiGraphics g, int index, int divider, int wx, int wy, boolean selected) {
        int[] p = tabPos(index);
        int x = wx + p[0], y = wy + p[1];
        RenderSystem.enableBlend();
        g.pose().pushPose();
        switch (p[2]) {
            case 1 -> { g.pose().translate(x, y + 32, 0); g.pose().scale(1, -1, 1); }
            case 2 -> { g.pose().translate(x, y + 28, 0); g.pose().mulPose(Axis.ZP.rotationDegrees(-90)); }
            case 3 -> { g.pose().translate(x + 32, y, 0); g.pose().mulPose(Axis.ZP.rotationDegrees(90)); }
            default -> g.pose().translate(x, y, 0);
        }
        // The flip for a bottom-row tab reverses the quad's winding, which back-face culling would throw away.
        if (p[2] == 1) RenderSystem.disableCull();
        g.blit(DIVIDER_TABS, 0, 0, divider * 28, selected ? 0 : 32, 28, 32, 28 * BinderBook.DIVIDERS.size(), 64);
        if (p[2] == 1) RenderSystem.enableCull();
        g.pose().popPose();
    }

    /** The tab's icon, where vanilla's AdvancementTabType.drawIcon puts it. */
    static void tabIcon(GuiGraphics g, int index, int wx, int wy, ItemStack icon) {
        int[] p = tabPos(index);
        int[][] off = {{6, 9}, {6, 6}, {10, 5}, {6, 5}};
        g.renderFakeItem(icon, wx + p[0] + off[p[2]][0], wy + p[1] + off[p[2]][1]);
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }
}
