package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.secret.Evidence;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Document family. Secrets step 3: the Casebook, leafed through. Newest cards first, a notebook's worth to a spread; hover one to see it
 * close. It never says what a card means and never joins two.
 */
public class CasebookScreen extends Screen {
    static final int W = 260, H = 180, CW = 52, CH = 36, COLS = 4, ROWS = 3;

    private final int roll;
    private final List<Evidence> cards;
    /** Final review Q3 A: service pins on the cover (kind x 65536 + roll). */
    private final int[] pins;
    private int page, left, top;

    public static void open(int roll, List<Evidence> cards) {
        open(roll, cards, new int[0]);
    }

    public static void open(int roll, List<Evidence> cards, int[] pins) {
        Minecraft.getInstance().setScreen(new CasebookScreen(roll, cards, pins));
    }

    private CasebookScreen(int roll, List<Evidence> cards, int[] pins) {
        super(Component.translatable("relicforge.secret.casebook.title"));
        this.pins = pins;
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
        g.fill(left - 4, top - 4, left + W + 4, top + H + 4, CardArt.Casebook.COVER);
        g.fill(left, top, left + W / 2 - 1, top + H, CardArt.Casebook.PAGE);
        g.fill(left + W / 2 + 1, top, left + W, top + H, CardArt.Casebook.PAGE);
        g.fill(left + W / 2 - 1, top, left + W / 2 + 1, top + H, CardArt.Casebook.GUTTER);
        for (int y = top + 12; y < top + H; y += 10) {
            g.fill(left + 4, y, left + W / 2 - 5, y + 1, CardArt.Casebook.RULE);
            g.fill(left + W / 2 + 5, y, left + W - 4, y + 1, CardArt.Casebook.RULE);
        }
        Evidence hover = null;
        int hx = 0, hy = 0;
        if (cards.isEmpty()) g.drawCenteredString(font, Component.translatable("relicforge.secret.board.empty"), left + W / 4, top + H / 2 - 4, CardArt.Casebook.EMPTY);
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
        int pinHover = pins(g, mx, my);
        String pg = (page + 1) + " / " + pages();
        g.drawCenteredString(font, pg, left + W / 2, top + H + 8, CardArt.Casebook.FOLIO);
        if (hover != null) {
            int bw = 150, bh = 100, bx = Math.min(width - bw - 4, hx + CW + 6), by = Math.min(height - bh - 4, hy);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            CardArt.card(g, font, hover, bx, by, bw, bh, roll, null, true);
            g.pose().popPose();
        }
        if (pinHover >= 0) {
            int v = pins[pinHover], kind = v / 65536;
            var kinds = com.jams.relicforge.core.secret.SealKind.values();
            if (kind < kinds.length) {
                Component name = Component.translatable("relicforge.secret.pin." + kinds[kind].name().toLowerCase(java.util.Locale.ROOT));
                g.renderTooltip(font, v % 65536 == (roll & 0xFFFF) ? name
                        : Component.translatable("relicforge.secret.pin.tarnished", name), mx, my);
            }
        }
        super.render(g, mx, my, pt);
    }

    /** Pin size and the most drawn on the cover's strip. */
    static final int PIN = 10, MOST_PINS = 22;

    /**
     * Final review Q3 A: the service pins along a leather strip over the book, brass with the seal kind's mark in dark
     * enamel; an older season's tarnished. Returns the one under the mouse, or -1.
     */
    private int pins(GuiGraphics g, int mx, int my) {
        if (pins.length == 0) return -1;
        int n = Math.min(pins.length, MOST_PINS), y = top - 4 - PIN - 6;
        g.fill(left + 8, y - 3, left + 8 + n * (PIN + 2) + 4, y + PIN + 3, CardArt.Casebook.COVER);
        int over = -1;
        for (int i = 0; i < n; i++) {
            int v = pins[i], x = left + 10 + i * (PIN + 2);
            boolean old = v % 65536 != (roll & 0xFFFF);
            int brass = old ? CardArt.Casebook.PIN_BRASS_OLD : CardArt.Casebook.PIN_BRASS, enamel = old ? CardArt.Casebook.PIN_ENAMEL_OLD : CardArt.Casebook.PIN_ENAMEL;
            g.fill(x, y, x + PIN, y + PIN, brass);
            g.fill(x + 1, y + 1, x + PIN - 1, y + PIN - 1, enamel);
            int m = (v / 65536) % com.jams.relicforge.core.secret.SealStamps.count();
            for (int r = 0; r < 5; r++)
                for (int c = 0; c < 5; c++)
                    if (com.jams.relicforge.core.secret.SealStamps.inked(m, c, r)) g.fill(x + 3 + c, y + 3 + r, x + 4 + c, y + 4 + r, brass);
            if (mx >= x && mx < x + PIN && my >= y && my < y + PIN) over = i;
        }
        return over;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int was = page;
        page = Math.max(0, Math.min(pages() - 1, page - (int) Math.signum(delta)));
        if (page != was) UiSounds.page(1.1f, 0.4f);
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (my > top && my < top + H) {
            int was = page;
            if (mx < left + W / 2) page = Math.max(0, page - 1);
            else page = Math.min(pages() - 1, page + 1);
            if (page != was) UiSounds.page(1.1f, 0.4f);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
