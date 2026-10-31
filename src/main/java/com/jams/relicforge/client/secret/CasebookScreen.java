package com.jams.relicforge.client.secret;

import com.jams.relicforge.core.secret.Evidence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Secrets step 3: the Casebook, leafed through. Newest cards first, a notebook's worth to a spread; hover one to see it
 * close. It never says what a card means and never joins two.
 */
public class CasebookScreen extends Screen {
    static final int W = 260, H = 180, CW = 52, CH = 36, COLS = 4, ROWS = 3;

    private final int roll;
    private final List<Evidence> cards;
    private int page, left, top;

    public static void open(int roll, List<Evidence> cards) {
        Minecraft.getInstance().setScreen(new CasebookScreen(roll, cards));
    }

    private CasebookScreen(int roll, List<Evidence> cards) {
        super(Component.translatable("relicforge.secret.casebook.title"));
        this.roll = roll;
        this.cards = new ArrayList<>(cards);
        java.util.Collections.reverse(this.cards);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    private int pages() {
        return Math.max(1, (cards.size() + COLS * ROWS * 2 - 1) / (COLS * ROWS * 2));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        // The notebook open: two pages either side of the spine.
        g.fill(left - 4, top - 4, left + W + 4, top + H + 4, 0xFF4A3020);
        g.fill(left, top, left + W / 2 - 1, top + H, 0xFFEDE4CC);
        g.fill(left + W / 2 + 1, top, left + W, top + H, 0xFFEDE4CC);
        g.fill(left + W / 2 - 1, top, left + W / 2 + 1, top + H, 0xFFB8A888);
        for (int y = top + 12; y < top + H; y += 10) {
            g.fill(left + 4, y, left + W / 2 - 5, y + 1, 0x308090B0);
            g.fill(left + W / 2 + 5, y, left + W - 4, y + 1, 0x308090B0);
        }
        Evidence hover = null;
        int hx = 0, hy = 0;
        if (cards.isEmpty()) g.drawCenteredString(font, Component.translatable("relicforge.secret.board.empty"), left + W / 4, top + H / 2 - 4, 0xFF807060);
        int per = COLS / 2 * ROWS;
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < per * 2 / 2; i++) {
                int idx = page * per * 2 + side * per + i;
                if (idx >= cards.size()) break;
                int col = i % (COLS / 2), row = i / (COLS / 2);
                int x = left + side * (W / 2 + 1) + 10 + col * (CW + 14), y = top + 14 + row * (CH + 18);
                Evidence e = cards.get(idx);
                CardArt.card(g, font, e, x, y, CW, CH, roll, null, false);
                if (mx >= x && mx < x + CW && my >= y && my < y + CH) { hover = e; hx = x; hy = y; }
            }
        }
        String pg = (page + 1) + " / " + pages();
        g.drawCenteredString(font, pg, left + W / 2, top + H + 8, 0xFFD8C8A8);
        if (hover != null) {
            int bw = 150, bh = 100, bx = Math.min(width - bw - 4, hx + CW + 6), by = Math.min(height - bh - 4, hy);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            CardArt.card(g, font, hover, bx, by, bw, bh, roll, null, true);
            g.pose().popPose();
        }
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        page = Math.max(0, Math.min(pages() - 1, page - (int) Math.signum(delta)));
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (my > top && my < top + H) {
            if (mx < left + W / 2) page = Math.max(0, page - 1);
            else page = Math.min(pages() - 1, page + 1);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
