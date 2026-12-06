package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.FloorPlan;
import com.jams.relicforge.core.secret.SealStamps;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.network.BoardActionPacket;
import com.jams.relicforge.network.BoardPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Document family. Secrets step 3: an Incident Board's cork screen (secrets design, "The board"). Four sheets:
 *
 * <ul>
 *   <li><b>Cork</b>: drag a card from your Casebook (left) onto the cork to pin a copy; drag a pin to move it; shift-drag
 *       from one pin to another for red thread; right-click a pin to take it down (the board's Crew), right-click a thread
 *       to cut it; ctrl-click a pin to copy it into your Casebook (secondhand). Write a note below and press Enter.</li>
 *   <li><b>Key</b>: every glyph and the board's guess for it. Click a glyph to drop down every word and pick one
 *       (rf672; words guessed for other glyphs show faint), right-click to clear it.
 *       Three right at once ink in for good, and every card on the board shows the inked words.</li>
 *   <li><b>Floor Plan</b>: the Premises' rooms, inked as their seals open, pencilled in near a pinned clue.</li>
 *   <li><b>Drawer</b>: what was taken down, for the Crew to put back.</li>
 * </ul>
 *
 * Its only tells: a thread between two clues of one Fact pulls taut, and every clue of a Fact strung together turns its
 * pins brass. No text says "right".
 */
public class IncidentBoardScreen extends Screen {
    static final int CW = 34, CH = 24, STRIP = 50, TAB = 14;
    static final int CORK = 0, KEY = 1, PLAN = 2, DRAWER = 3;
    static final int RED = CardArt.Cork.RED, BRASS = CardArt.Cork.BRASS;

    private BoardPacket data;
    private int sheet = CORK;
    private int left, top, w, h;
    /** The cork's box. */
    private int cx0, cy0, cx1, cy1;
    private int stripScroll;
    private EditBox note;
    /** The pin the pointer was over last frame, so moving onto one ticks once. */
    private int lastHoverPin = -1;

    /** What's being dragged: a Casebook card (index), a pin (id), or thread from a pin (id). */
    private int dragCard = -1, dragPin = -1, threadFrom = -1;
    private double dragDx, dragDy;
    private boolean closed;

    public static void receive(BoardPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof IncidentBoardScreen s && s.data.pos().equals(msg.pos())) {
            s.data = msg;
            return;
        }
        // Not over another screen, and not again just after it was shut (a late update).
        if (mc.screen != null && !(mc.screen instanceof IncidentBoardScreen)) return;
        if (msg.pos().equals(lastClosed) && System.currentTimeMillis() - closedAt < 1000) return;
        mc.setScreen(new IncidentBoardScreen(msg));
    }

    private static net.minecraft.core.BlockPos lastClosed;
    private static long closedAt;

    private IncidentBoardScreen(BoardPacket data) {
        super(Component.translatable("relicforge.secret.board.title"));
        this.data = data;
    }

    @Override
    protected void init() {
        // rf655: a joined board's cork is as many boards wide and high as the wall.
        w = Math.min(width - 16, 340 + 120 * (data.cols() - 1));
        h = Math.min(height - 16, 220 + 60 * (data.rows() - 1));
        left = (width - w) / 2;
        top = (height - h) / 2;
        cx0 = left + STRIP + 8;
        cy0 = top + TAB + 4;
        cx1 = left + w - 6;
        cy1 = top + h - 22;
        // Plan 08: the note is written on a paper slip pinned under the cork, not in a vanilla box.
        note = new EditBox(font, cx0 + 4, cy1 + 7, Math.max(60, cx1 - cx0 - 2) - 8, 10, Component.translatable("relicforge.secret.board.note"));
        note.setBordered(false);
        note.setTextColor(CardArt.INK);
        note.setMaxLength(Board.NOTE_LENGTH);
        note.setHint(Component.translatable("relicforge.secret.board.note"));
        addRenderableWidget(note);
    }

    private void send(int op, int a, int b, float x, float y) {
        ModNetwork.CHANNEL.sendToServer(BoardActionPacket.of(data.pos(), op, a, b, x, y));
        switch (op) {
            case BoardActionPacket.PIN, BoardActionPacket.RESTORE -> UiSounds.pin(1f);
            case BoardActionPacket.UNPIN -> UiSounds.pin(0.8f);
            case BoardActionPacket.THREAD -> UiSounds.pin(1.2f);
            case BoardActionPacket.CUT -> UiSounds.pin(1.4f);
            case BoardActionPacket.MOVE -> UiSounds.card(1f);
            case BoardActionPacket.COPY, BoardActionPacket.TAKE -> UiSounds.card(1.15f);
            case BoardActionPacket.GUESS -> UiSounds.stamp(1.1f);
            case BoardActionPacket.DISCARD -> UiSounds.page(0.7f);
            default -> {}
        }
    }

    // --- drawing -----------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        // Frame and tabs.
        g.fill(left - 3, top - 3, left + w + 3, top + h + 3, CardArt.Cork.FRAME);
        g.fill(left, top, left + w, top + h, CardArt.Cork.BACK);
        String[] tabs = {"cork", "key", "plan", "drawer"};
        int tx = cx0;
        for (int i = 0; i < tabs.length; i++) {
            Component c = Component.translatable("relicforge.secret.board.tab." + tabs[i]);
            int tw = font.width(c) + 10;
            g.fill(tx, top + 2, tx + tw, top + TAB, i == sheet ? CardArt.Cork.TAB : CardArt.Cork.TAB_IDLE);
            g.drawString(font, c, tx + 5, top + 4, i == sheet ? CardArt.Cork.TAB_INK : CardArt.Cork.TAB_INK_IDLE, false);
            tx += tw + 3;
        }
        drawStrip(g, mx, my);
        note.visible = sheet == CORK;
        if (note.visible) {
            int nx = cx0, ny = cy1 + 4, nw = Math.max(60, cx1 - cx0 - 2);
            g.fill(nx - 1, ny - 1, nx + nw + 1, ny + 15, CardArt.Cork.NOTE_EDGE);
            g.fill(nx, ny, nx + nw, ny + 14, note.isFocused() || note.isHovered() ? CardArt.Cork.KEY_HOVER : CardArt.Cork.KEY);
        }
        switch (sheet) {
            case KEY -> {
                drawKey(g, mx, my);
                if (picking >= 0) drawPick(g, mx, my);
            }
            case PLAN -> drawPlan(g);
            case DRAWER -> drawDrawer(g, mx, my);
            default -> drawCork(g, mx, my);
        }
        super.render(g, mx, my, pt);
    }

    /** The left strip: your Casebook, newest first, to drag from. */
    private void drawStrip(GuiGraphics g, int mx, int my) {
        g.fill(left + 4, top + TAB + 4, left + STRIP + 4, top + h - 6, CardArt.Cork.STRIP);
        CardArt.small(g, font, Component.translatable("relicforge.secret.board.casebook").getString(), left + 4 + STRIP / 2, top + TAB + 6, CardArt.Cork.STRIP_TITLE);
        g.enableScissor(left + 4, top + TAB + 12, left + STRIP + 4, top + h - 6);
        int n = data.casebook().size();
        for (int i = 0; i < n; i++) {
            int idx = n - 1 - i;
            int x = left + 4 + (STRIP - CW) / 2, y = top + TAB + 14 + i * (CH + 4) - stripScroll;
            if (y + CH < top + TAB + 12 || y > top + h) continue;
            CardArt.card(g, font, data.casebook().get(idx), x, y, CW, CH, data.roll(), data.board(), false);
        }
        g.disableScissor();
        if (n == 0) CardArt.small(g, font, Component.translatable("relicforge.secret.board.empty").getString(), left + 4 + STRIP / 2, top + TAB + 20, CardArt.Cork.STRIP_EMPTY);
    }

    /** Which Casebook card is under the mouse in the strip, or -1. */
    private int stripAt(double mx, double my) {
        if (mx < left + 4 || mx > left + STRIP + 4 || my < top + TAB + 12 || my > top + h - 6) return -1;
        int i = (int) Math.floor((my - (top + TAB + 14) + stripScroll) / (CH + 4));
        int n = data.casebook().size();
        return i >= 0 && i < n ? n - 1 - i : -1;
    }

    /** Jams 2026-11-03: a pin's card at each size (Board.SIZES), a slip up to a full sheet. */
    static final int[] SIZE_W = {CW, 52, 74, 100}, SIZE_H = {CH, 36, 52, 70};

    static int cw(Board.Pin p) {
        return SIZE_W[Math.max(0, Math.min(SIZE_W.length - 1, p.size))];
    }

    static int ch(Board.Pin p) {
        return SIZE_H[Math.max(0, Math.min(SIZE_H.length - 1, p.size))];
    }

    private int px(Board.Pin p) {
        return cx0 + Math.round(p.x * Math.max(1, cx1 - cx0 - cw(p)));
    }

    private int py(Board.Pin p) {
        return cy0 + Math.round(p.y * Math.max(1, cy1 - cy0 - ch(p)));
    }

    /** Whether (mx, my) is on pin {@code p}'s resize corner (bottom right) at (x, y). */
    private static boolean corner(Board.Pin p, int x, int y, double mx, double my) {
        return mx >= x + cw(p) - 5 && mx < x + cw(p) + 1 && my >= y + ch(p) - 5 && my < y + ch(p) + 1;
    }

    /** The size whose corner is nearest (w, h) from the card's top left. */
    static int sizeFor(double w, double h) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < SIZE_W.length; i++) {
            double d = Math.hypot(w - SIZE_W[i], h - SIZE_H[i]);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    /** The pin being resized by its corner (-1 none), and the size it's being dragged to. */
    private int resizePin = -1, resizeTo;

    private void drawCork(GuiGraphics g, int mx, int my) {
        // Cork: a warm base speckled in blocks.
        g.fill(cx0, cy0, cx1, cy1, CardArt.Cork.CORK);
        for (int y = cy0; y < cy1; y += 4)
            for (int x = cx0; x < cx1; x += 4) {
                int hsh = (x * 73856093 ^ y * 19349663) >>> 3;
                if ((hsh & 7) == 0) g.fill(x, y, Math.min(cx1, x + 2), Math.min(cy1, y + 2), CardArt.Cork.CORK_DARK);
                else if ((hsh & 15) == 1) g.fill(x, y, Math.min(cx1, x + 2), Math.min(cy1, y + 2), CardArt.Cork.CORK_LIGHT);
            }
        Board b = data.board();
        g.enableScissor(cx0, cy0, cx1, cy1);
        // Cards and notes.
        Board.Pin hover = null;
        for (Board.Pin p : b.pins) {
            int x = px(p), y = py(p);
            if (p.id == dragPin) {
                x = (int) (mx - dragDx);
                y = (int) (my - dragDy);
            }
            int w = p.id == resizePin ? SIZE_W[resizeTo] : cw(p), hh = p.id == resizePin ? SIZE_H[resizeTo] : ch(p);
            boolean big = p.size >= 2 && p.id != resizePin;
            if (p.isNote()) CardArt.note(g, font, p, x, y, w, hh, big);
            else CardArt.card(g, font, p.card, x, y, w, hh, data.roll(), b, big);
            if (mx >= x && mx < x + w && my >= y && my < y + hh && dragPin < 0 && dragCard < 0 && resizePin < 0) hover = p;
        }
        // The corner to drag a card bigger or smaller by, on the one under the mouse.
        if (hover != null) {
            int x = px(hover) + cw(hover), y = py(hover) + ch(hover);
            g.fill(x - 5, y - 1, x, y, CardArt.Cork.PIN_SHADOW);
            g.fill(x - 1, y - 5, x, y, CardArt.Cork.PIN_SHADOW);
            g.fill(x - 3, y - 3, x - 1, y - 1, CardArt.Cork.PIN_SHADOW);
        }
        // Threads over the cards, pin to pin: taut ones straight, slack ones sagging.
        for (int i = 0; i < b.threads.size(); i++) {
            Board.Pin a = b.find(b.threads.get(i)[0]), c = b.find(b.threads.get(i)[1]);
            if (a == null || c == null) continue;
            boolean taut = i < data.taut().length && data.taut()[i];
            thread(g, px(a) + cw(a) / 2, py(a) + 3, px(c) + cw(c) / 2, py(c) + 3, taut);
        }
        if (threadFrom >= 0) {
            Board.Pin a = b.find(threadFrom);
            if (a != null) thread(g, px(a) + cw(a) / 2, py(a) + 3, mx, my, false);
        }
        // Pin heads: brass on a Fact strung whole.
        for (Board.Pin p : b.pins) {
            int x = p.id == dragPin ? (int) (mx - dragDx) : px(p), y = p.id == dragPin ? (int) (my - dragDy) : py(p);
            int head = data.brass().contains(p.id) ? BRASS : RED;
            int w = p.id == resizePin ? SIZE_W[resizeTo] : cw(p), hh = p.id == resizePin ? SIZE_H[resizeTo] : ch(p);
            g.fill(x + w / 2 - 2, y + 1, x + w / 2 + 2, y + 5, CardArt.Cork.PIN_HOLE);
            g.fill(x + w / 2 - 1, y + 2, x + w / 2 + 1, y + 4, head);
            // A pin hole beside a card naming somewhere nobody on the board has been: where a card is missing.
            if (data.holes().contains(p.id)) {
                g.fill(x + w + 3, y + hh / 2 - 2, x + w + 6, y + hh / 2 + 1, CardArt.Cork.CLIP);
                g.fill(x + w + 4, y + hh / 2 - 1, x + w + 5, y + hh / 2, CardArt.Cork.CLIP_DARK);
            }
        }
        g.disableScissor();
        int hoverId = hover != null ? hover.id : -1;
        if (hoverId >= 0 && hoverId != lastHoverPin) UiSounds.hover();
        lastHoverPin = hoverId;
        if (dragCard >= 0 && dragCard < data.casebook().size())
            CardArt.card(g, font, data.casebook().get(dragCard), (int) (mx - CW / 2.0), (int) (my - CH / 2.0), CW, CH, data.roll(), b, false);
        // Close up of what's under the mouse.
        int si = stripAt(mx, my);
        if (hover != null && hover.size < 2 || si >= 0 && dragCard < 0 && hover == null) {
            int bw = 150, bh = 100, bx = Math.min(width - bw - 4, mx + 12), by = Math.min(height - bh - 4, my + 4);
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            if (hover != null && hover.isNote()) CardArt.note(g, font, hover, bx, by, bw, bh / 2 + 10, true);
            else CardArt.card(g, font, hover != null ? hover.card : data.casebook().get(si), bx, by, bw, bh, data.roll(), b, true);
            g.pose().popPose();
        }
    }

    /** A red thread from (x0, y0) to (x1, y1): straight when taut, a sag in the middle when slack. */
    private static void thread(GuiGraphics g, int x0, int y0, int x1, int y1, boolean taut) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(2, (int) len);
        double sag = taut ? 0 : Math.min(18, len * 0.12);
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t + sag * 4 * t * (1 - t));
            g.fill(x, y, x + 1, y + 1, taut ? CardArt.Cork.STRING_TAUT : CardArt.Cork.STRING);
        }
    }

    /** The thread under (mx, my) on the cork: its index, or -1. */
    private int threadAt(double mx, double my) {
        Board b = data.board();
        for (int i = 0; i < b.threads.size(); i++) {
            Board.Pin a = b.find(b.threads.get(i)[0]), c = b.find(b.threads.get(i)[1]);
            if (a == null || c == null) continue;
            boolean taut = i < data.taut().length && data.taut()[i];
            double x0 = px(a) + cw(a) / 2.0, y0 = py(a) + 3, x1 = px(c) + cw(c) / 2.0, y1 = py(c) + 3;
            double len = Math.hypot(x1 - x0, y1 - y0), sag = taut ? 0 : Math.min(18, len * 0.12);
            for (int k = 0; k <= 20; k++) {
                double t = k / 20.0, x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t + sag * 4 * t * (1 - t);
                if (Math.hypot(mx - x, my - y) < 3) return i;
            }
        }
        return -1;
    }

    private Board.Pin pinAt(double mx, double my) {
        Board b = data.board();
        for (int i = b.pins.size() - 1; i >= 0; i--) {
            Board.Pin p = b.pins.get(i);
            int x = px(p), y = py(p);
            if (mx >= x && mx < x + cw(p) && my >= y && my < y + ch(p)) return p;
        }
        return null;
    }

    // The Key: 40 glyphs in 8 columns, each with the board's guess beneath.
    private static final int KCOLS = 8;

    private int[] keyCell(int i) {
        int cw = (cx1 - cx0) / KCOLS, ch = (cy1 - cy0) / 5;
        return new int[] {cx0 + (i % KCOLS) * cw, cy0 + (i / KCOLS) * ch, cw, ch};
    }

    private void drawKey(GuiGraphics g, int mx, int my) {
        g.fill(cx0, cy0, cx1, cy1, CardArt.Cork.CARD);
        Board b = data.board();
        for (int i = 0; i < HouseScript.COUNT; i++) {
            int[] c = keyCell(i);
            boolean ink = b.inked[i];
            boolean over = mx >= c[0] && mx < c[0] + c[2] && my >= c[1] && my < c[1] + c[3];
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, ink ? CardArt.Cork.KEY_INKED : over ? CardArt.Cork.KEY_HOVER : CardArt.Cork.KEY);
            int s = Math.max(3, Math.min(c[2], c[3]) / 6);
            CardArt.glyph(g, i, c[0] + c[2] / 2 - s, c[1] + 4, s, Math.max(1, s / 2), ink ? CardArt.Cork.BLUE_INK : CardArt.INK);
            String word = b.guess[i] >= 0 ? Word.values()[b.guess[i]].english() : "?";
            int col = ink ? CardArt.Cork.PEN : b.guess[i] >= 0 ? CardArt.Cork.GUESS : CardArt.Cork.BLANK;
            CardArt.small(g, font, word, c[0] + c[2] / 2, c[1] + c[3] - 9, col);
        }
    }

    // rf672: the Key's dropdown. Picking a word for glyph {@link #picking}: a blank, then every word in the script's
    // order (numerals, ways, times, places, verbs, things, not), in columns under the glyph's cell.
    private int picking = -1;
    private static final int PICK_COLS = 5, PICK_W = 54, PICK_H = 11;

    /** The dropdown's box {x, y, w, h}, under the glyph's cell, kept on the sheet. */
    private int[] pickBox() {
        int n = Word.values().length + 1, rows = (n + PICK_COLS - 1) / PICK_COLS;
        int w = PICK_COLS * PICK_W + 4, hh = rows * PICK_H + 4;
        int[] c = keyCell(picking);
        int x = Math.max(cx0, Math.min(cx1 - w, c[0] + c[2] / 2 - w / 2));
        int y = c[1] + c[3];
        if (y + hh > cy1) y = Math.max(cy0, c[1] - hh);
        return new int[] {x, y, w, hh};
    }

    /** Which entry of the dropdown is under the mouse: -1 blank, a Word ordinal, or -2 for none. */
    private int pickAt(double mx, double my) {
        int[] b = pickBox();
        if (mx < b[0] + 2 || mx >= b[0] + b[2] - 2 || my < b[1] + 2 || my >= b[1] + b[3] - 2) return -2;
        int col = (int) ((mx - b[0] - 2) / PICK_W), row = (int) ((my - b[1] - 2) / PICK_H), i = row * PICK_COLS + col;
        return i <= Word.values().length ? i - 1 : -2;
    }

    private void drawPick(GuiGraphics g, int mx, int my) {
        int[] b = pickBox();
        Board board = data.board();
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, CardArt.Cork.NOTE_EDGE);
        g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], CardArt.Cork.NOTE);
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (int i = 0; i < HouseScript.COUNT; i++) if (i != picking && board.guess[i] >= 0) used.add(board.guess[i]);
        int over = pickAt(mx, my);
        for (int i = 0; i <= Word.values().length; i++) {
            int word = i - 1;
            int x = b[0] + 2 + (i % PICK_COLS) * PICK_W, y = b[1] + 2 + (i / PICK_COLS) * PICK_H;
            boolean cur = board.guess[picking] == word;
            if (word == over) g.fill(x, y, x + PICK_W - 1, y + PICK_H - 1, CardArt.Cork.WORD_HOVER);
            else if (cur) g.fill(x, y, x + PICK_W - 1, y + PICK_H - 1, CardArt.Cork.WORD_CURRENT);
            String label = word < 0 ? "-" : Word.values()[word].english();
            int col = word >= 0 && used.contains(word) ? CardArt.Cork.WORD_USED : cur ? CardArt.Cork.PEN : CardArt.Cork.WORD;
            g.drawString(font, label, x + 3, y + 2, col, false);
        }
        g.pose().popPose();
    }

    /** The Floor Plan: a blueprint of the Premises, one room per seal. */
    private void drawPlan(GuiGraphics g) {
        g.fill(cx0, cy0, cx1, cy1, CardArt.Cork.BLUEPRINT);
        for (int x = cx0; x < cx1; x += 8) g.fill(x, cy0, x + 1, cy1, ForgeKit.light(0x30));
        for (int y = cy0; y < cy1; y += 8) g.fill(cx0, y, cx1, y + 1, ForgeKit.light(0x30));
        List<FloorPlan.Room> rooms = data.plan();
        int n = rooms.size();
        if (n == 0) return;
        // Floors by layer, top down; each floor's rooms left to right, a unit apart.
        java.util.TreeMap<Integer, List<Integer>> floors = new java.util.TreeMap<>();
        for (int i = 0; i < n; i++) floors.computeIfAbsent(rooms.get(i).layer(), k -> new ArrayList<>()).add(i);
        int wide = 1, deep = 0;
        for (List<Integer> f : floors.values()) {
            int fw = -1, fh = 0;
            for (int i : f) {
                fw += rooms.get(i).w() + 1;
                fh = Math.max(fh, rooms.get(i).h());
            }
            wide = Math.max(wide, fw);
            deep += fh + 2;
        }
        int u = Math.max(5, Math.min(14, Math.min((cx1 - cx0 - 16) / wide, (cy1 - cy0 - 10) / Math.max(1, deep))));
        int[] rx = new int[n], ry = new int[n];
        int[] laneY = new int[n];
        int y = cy0 + Math.max(6, (cy1 - cy0 - deep * u) / 2) + u;
        for (List<Integer> f : floors.values()) {
            int fw = -1, fh = 0;
            for (int i : f) {
                fw += rooms.get(i).w() + 1;
                fh = Math.max(fh, rooms.get(i).h());
            }
            int x = (cx0 + cx1 - fw * u) / 2;
            for (int k = 0; k < f.size(); k++) {
                int i = f.get(k);
                FloorPlan.Room r = rooms.get(i);
                rx[i] = x;
                ry[i] = y + ((k & 1) == 0 ? 0 : (fh - r.h()) * u);   // staggered, so the floor isn't a row of boxes
                laneY[i] = y + fh * u + u;   // the hall under this floor
                x += (r.w() + 1) * u;
            }
            y += (fh + 2) * u;
        }
        // Corridors first, under the rooms: where one seal's clues sit behind another.
        for (int k = 0; k < data.links().size(); k++) {
            int a = data.links().get(k)[0], b = data.links().get(k)[1];
            if (a >= n || b >= n || !shown(a) || !shown(b)) continue;
            boolean ink = inked(a) && inked(b);
            int ax = rx[a] + rooms.get(a).w() * u / 2, ay = ry[a] + rooms.get(a).h() * u / 2;
            int bx = rx[b] + rooms.get(b).w() * u / 2, by = ry[b] + rooms.get(b).h() * u / 2;
            if (rooms.get(a).layer() == rooms.get(b).layer() && Math.abs(floorIndex(floors, a) - floorIndex(floors, b)) == 1) {
                int cy = Math.max(ry[a], ry[b]) + u / 2;
                hall(g, Math.min(ax, bx), cy, Math.max(ax, bx), cy, ink);
            } else {
                int lane = (rooms.get(a).layer() <= rooms.get(b).layer() ? laneY[a] : laneY[b]) - u / 2 + (k % 3 - 1) * 5;
                hall(g, ax, ay, ax, lane, ink);
                hall(g, ax, lane, bx, lane, ink);
                hall(g, bx, lane, bx, by, ink);
            }
        }
        for (int i = 0; i < n; i++) if (shown(i)) room(g, rooms.get(i), rx[i], ry[i], u, inked(i), (data.torn() >> i & 1) != 0, i);
    }

    private boolean inked(int i) {
        return i < 64 && (data.inkedRooms() >> i & 1) != 0;
    }

    /** Rooms nobody on the board has a card of stay off the plan. */
    private boolean shown(int i) {
        return i < 64 && ((data.inkedRooms() | data.pencilled()) >> i & 1) != 0;
    }

    /** Where room {@code i} stands in its floor's row. */
    private static int floorIndex(java.util.TreeMap<Integer, List<Integer>> floors, int i) {
        for (List<Integer> f : floors.values()) if (f.contains(i)) return f.indexOf(i);
        return -1;
    }

    /** A corridor, three wide: walls either side, inked or pencilled. */
    private static void hall(GuiGraphics g, int x0, int y0, int x1, int y1, boolean ink) {
        int c = ink ? CardArt.Cork.LINE_INKED : CardArt.Cork.LINE;
        if (y0 == y1) {
            int a = Math.min(x0, x1), b = Math.max(x0, x1) + 1;
            if (ink) g.fill(a, y0 - 1, b, y0 + 2, CardArt.Cork.LINE_SHADOW);
            for (int x = a; x < b; x++) if (ink || (x & 2) == 0) {
                g.fill(x, y0 - 2, x + 1, y0 - 1, c);
                g.fill(x, y0 + 2, x + 1, y0 + 3, c);
            }
        } else {
            int a = Math.min(y0, y1), b = Math.max(y0, y1) + 1;
            if (ink) g.fill(x0 - 1, a, x0 + 2, b, CardArt.Cork.LINE_SHADOW);
            for (int yy = a; yy < b; yy++) if (ink || (yy & 2) == 0) {
                g.fill(x0 - 2, yy, x0 - 1, yy + 1, c);
                g.fill(x0 + 2, yy, x0 + 3, yy + 1, c);
            }
        }
    }

    /**
     * A room: its floor cells, its parquet laid in its seal's stamp (faint, a pattern rather than a label: Jams
     * 2026-11-03), a lamp per Fact (lit once strung whole here or the seal is open), walls where the floor ends.
     */
    private static void room(GuiGraphics g, FloorPlan.Room r, int x, int y, int u, boolean ink, boolean torn, int seed) {
        int wall = ink ? CardArt.Cork.LINE_INKED : CardArt.Cork.LINE;
        // Inked rooms are filled; pencilled ones cover what runs under them in a lighter wash, so halls don't show through.
        for (int cy = 0; cy < r.h(); cy++) for (int cx = 0; cx < r.w(); cx++)
            if (r.has(cx, cy)) g.fill(x + cx * u, y + cy * u, x + cx * u + u, y + cy * u + u, ink ? CardArt.Cork.LINE_SHADOW : CardArt.Cork.ROOM);
        // Parquet: the stamp's 5x5 laid over and over with a tile of grout between, from the room's corner.
        int t = u >= 9 ? 2 : 1, tile = ink ? CardArt.Cork.TILE_INKED : CardArt.Cork.TILE;
        for (int py = 1; py + t <= r.h() * u - 1; py += t)
            for (int px = 1; px + t <= r.w() * u - 1; px += t) {
                int col = (px - 1) / t % 6, row = (py - 1) / t % 6;
                if (col == 5 || row == 5 || !SealStamps.inked(r.stamp(), col, row)) continue;
                if (!r.has(px / u, py / u) || !r.has((px + t - 1) / u, (py + t - 1) / u)) continue;
                g.fill(x + px, y + py, x + px + t, y + py + t, tile);
            }
        // Walls: every cell edge with no floor beyond it.
        for (int cy = 0; cy < r.h(); cy++)
            for (int cx = 0; cx < r.w(); cx++) {
                if (!r.has(cx, cy)) continue;
                int x0 = x + cx * u, y0 = y + cy * u;
                if (!r.has(cx, cy - 1)) edge(g, x0, y0, u, true, wall, ink);
                if (!r.has(cx, cy + 1)) edge(g, x0, y0 + u - 1, u, true, wall, ink);
                if (!r.has(cx - 1, cy)) edge(g, x0, y0, u, false, wall, ink);
                if (!r.has(cx + 1, cy)) edge(g, x0 + u - 1, y0, u, false, wall, ink);
            }
        // Lamps, one to a cell, in reading order.
        int k = 0;
        for (int cy = 0; cy < r.h() && k < r.facts(); cy++)
            for (int cx = 0; cx < r.w() && k < r.facts(); cx++) {
                if (!r.has(cx, cy)) continue;
                int lx = x + cx * u + u / 2 - 1, ly = y + cy * u + u / 2 - 1;
                if (k < r.lit()) {
                    g.fill(lx - 1, ly - 1, lx + 3, ly + 3, CardArt.Cork.LAMP_GLOW);
                    g.fill(lx, ly, lx + 2, ly + 2, ForgeFrame.VALUE);
                } else g.fill(lx, ly, lx + 2, ly + 2, ink ? CardArt.Cork.LAMP_INKED : CardArt.Cork.LAMP);
                k++;
            }
        if (torn) tear(g, x, y, r.w() * u, r.h() * u, seed);
    }

    /** One wall of a cell; pencilled walls dashed, on the screen's grain so they line up cell to cell. */
    private static void edge(GuiGraphics g, int x, int y, int len, boolean across, int c, boolean solid) {
        for (int i = 0; i < len; i++) {
            int px = across ? x + i : x, py = across ? y : y + i;
            if (!solid && ((across ? px : py) & 2) != 0) continue;
            g.fill(px, py, px + 1, py + 1, c);
        }
    }

    /** A broken cell's room: its wall burst open and a jagged split across it, in red ink. */
    private static void tear(GuiGraphics g, int x, int y, int w, int h, int seed) {
        int c = CardArt.Cork.BREACH, px = x + w / 3, py = y;
        g.fill(x + w / 3 - 2, y, x + w / 3 + 4, y + 1, CardArt.Cork.LINE_SHADOW);   // the gap in the wall
        for (int k = 0; k < 8 && py < y + h - 1; k++) {
            int nx = Math.max(x + 1, Math.min(x + w - 2, px + ((seed * 31 + k * 17) % 7) - 3)), ny = Math.min(y + h - 1, py + h / 8 + 1);
            for (int t = 0; t <= 4; t++) {
                int ax = px + (nx - px) * t / 4, ay = py + (ny - py) * t / 4;
                g.fill(ax, ay, ax + 1, ay + 2, c);
            }
            px = nx;
            py = ny;
        }
    }

    private void drawDrawer(GuiGraphics g, int mx, int my) {
        g.fill(cx0, cy0, cx1, cy1, CardArt.Cork.DRAWER);
        Board b = data.board();
        if (b.drawer.isEmpty()) CardArt.small(g, font, Component.translatable("relicforge.secret.board.empty").getString(), (cx0 + cx1) / 2, (cy0 + cy1) / 2, CardArt.Cork.DRAWER_TEXT);
        int cols = Math.max(1, (cx1 - cx0 - 8) / (CW + 8));
        for (int i = 0; i < b.drawer.size(); i++) {
            Board.Pin p = b.drawer.get(i).pin();
            int x = cx0 + 6 + (i % cols) * (CW + 8), y = cy0 + 6 + (i / cols) * (CH + 8);
            if (p.isNote()) CardArt.note(g, font, p, x, y, CW, CH, false);
            else CardArt.card(g, font, p.card, x, y, CW, CH, data.roll(), b, false);
            if (data.crew() && mx >= x && mx < x + CW && my >= y && my < y + CH) g.fill(x, y, x + CW, y + CH, ForgeKit.light(0x40));
        }
        if (data.crew() && !b.drawer.isEmpty())
            CardArt.small(g, font, Component.translatable("relicforge.secret.board.drawer_hint").getString(), (cx0 + cx1) / 2, cy1 - 8, CardArt.Cork.DRAWER_TEXT);
    }

    private int drawerAt(double mx, double my) {
        int cols = Math.max(1, (cx1 - cx0 - 8) / (CW + 8));
        for (int i = 0; i < data.board().drawer.size(); i++) {
            int x = cx0 + 6 + (i % cols) * (CW + 8), y = cy0 + 6 + (i / cols) * (CH + 8);
            if (mx >= x && mx < x + CW && my >= y && my < y + CH) return i;
        }
        return -1;
    }

    // --- input -------------------------------------------------------------------------------------

    private boolean onCork(double mx, double my) {
        return mx >= cx0 && mx < cx1 && my >= cy0 && my < cy1;
    }

    private float fx(double mx) {
        return fx(mx, SIZE_W[Board.DEFAULT_SIZE]);
    }

    private float fy(double my) {
        return fy(my, SIZE_H[Board.DEFAULT_SIZE]);
    }

    /** A card {@code w} wide at screen x {@code mx}, as a fraction of the cork. */
    private float fx(double mx, int w) {
        return (float) ((mx - cx0) / Math.max(1, cx1 - cx0 - w));
    }

    private float fy(double my, int h) {
        return (float) ((my - cy0) / Math.max(1, cy1 - cy0 - h));
    }

    /** Sets the board's guess for glyph {@code i} (-1 blank): shown at once, the server's answer follows. */
    private void guess(int i, int word) {
        data.board().guess[i] = word;
        send(BoardActionPacket.GUESS, i, word, 0, 0);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Tabs.
        if (my >= top + 2 && my < top + TAB) {
            picking = -1;
            int tx = cx0;
            String[] tabs = {"cork", "key", "plan", "drawer"};
            for (int i = 0; i < tabs.length; i++) {
                int tw = font.width(Component.translatable("relicforge.secret.board.tab." + tabs[i])) + 10;
                if (mx >= tx && mx < tx + tw) {
                    if (sheet != i) UiSounds.page(1f);
                    sheet = i;
                    return true;
                }
                tx += tw + 3;
            }
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (sheet == KEY) {
            if (picking >= 0) {
                int word = pickAt(mx, my);
                if (word != -2 && button == 0) guess(picking, word);
                picking = -1;
                return true;
            }
            for (int i = 0; i < HouseScript.COUNT; i++) {
                int[] c = keyCell(i);
                if (mx < c[0] || mx >= c[0] + c[2] || my < c[1] || my >= c[1] + c[3] || data.board().inked[i]) continue;
                if (button == 1) guess(i, -1);
                else picking = i;
                return true;
            }
            return false;
        }
        if (sheet == DRAWER) {
            // Jams 2026-11-03: click pins it back; right-click takes it into your Casebook; shift-right-click bins it.
            int i = drawerAt(mx, my);
            if (i < 0 || !data.crew()) return i >= 0;
            int op = button == 1 ? (hasShiftDown() ? BoardActionPacket.DISCARD : BoardActionPacket.TAKE) : BoardActionPacket.RESTORE;
            send(op, i, 0, 0, 0);
            data.board().drawer.remove(i);   // gone here at once, so a quick second click can't land on the next one
            return true;
        }
        if (sheet != CORK) return false;
        int si = stripAt(mx, my);
        if (si >= 0 && button == 0) {
            dragCard = si;
            UiSounds.card(0.9f);
            return true;
        }
        if (!onCork(mx, my)) return false;
        Board.Pin p = pinAt(mx, my);
        if (button == 1) {
            if (p != null && data.crew()) {
                send(BoardActionPacket.UNPIN, p.id, 0, 0, 0);
                return true;
            }
            int t = threadAt(mx, my);
            if (t >= 0 && data.crew()) {
                int[] th = data.board().threads.get(t);
                send(BoardActionPacket.CUT, th[0], th[1], 0, 0);
                return true;
            }
            return false;
        }
        if (p == null) return false;
        if (corner(p, px(p), py(p), mx, my)) {   // its corner: drag it bigger or smaller
            resizePin = p.id;
            resizeTo = p.size;
            return true;
        }
        if (hasControlDown()) {
            send(BoardActionPacket.COPY, p.id, 0, 0, 0);
            return true;
        }
        if (hasShiftDown()) {
            threadFrom = p.id;
            return true;
        }
        dragPin = p.id;
        dragDx = mx - px(p);
        dragDy = my - py(p);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragCard >= 0) {
            int w = SIZE_W[Board.DEFAULT_SIZE], hh = SIZE_H[Board.DEFAULT_SIZE];
            if (onCork(mx, my)) send(BoardActionPacket.PIN, dragCard, 0, fx(mx - w / 2.0, w), fy(my - hh / 2.0, hh));
            dragCard = -1;
            return true;
        }
        if (dragPin >= 0) {
            Board.Pin p = data.board().find(dragPin);
            if (p != null && onCork(mx, my)) {
                float x = fx(mx - dragDx, cw(p)), y = fy(my - dragDy, ch(p));
                data.board().move(p.id, x, y);   // stays where it was dropped while the server agrees
                send(BoardActionPacket.MOVE, p.id, 0, x, y);
            }
            dragPin = -1;
            return true;
        }
        if (resizePin >= 0) {
            Board.Pin p = data.board().find(resizePin);
            if (p != null && p.size != resizeTo) {
                // Keep its top left where it is: its fractions are over the cork less its own size.
                int x = px(p), y = py(p);
                data.board().resize(p.id, resizeTo);
                float fx = fx(x, cw(p)), fy = fy(y, ch(p));
                data.board().move(p.id, fx, fy);
                send(BoardActionPacket.RESIZE, p.id, resizeTo, 0, 0);
                send(BoardActionPacket.MOVE, p.id, 0, fx, fy);
            }
            resizePin = -1;
            return true;
        }
        if (threadFrom >= 0) {
            Board.Pin to = pinAt(mx, my);
            if (to != null && to.id != threadFrom) send(BoardActionPacket.THREAD, threadFrom, to.id, 0, 0);
            threadFrom = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (resizePin >= 0) {
            Board.Pin p = data.board().find(resizePin);
            if (p != null) resizeTo = sizeFor(mx - px(p), my - py(p));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        // Jams 2026-11-03: the wheel over a pinned card sizes it up or down too.
        if (sheet == CORK && onCork(mx, my) && dragPin < 0 && resizePin < 0) {
            Board.Pin p = pinAt(mx, my);
            if (p != null) {
                int to = Math.max(0, Math.min(Board.SIZES - 1, p.size + (delta > 0 ? 1 : -1)));
                if (to != p.size) {
                    int x = px(p), y = py(p);
                    data.board().resize(p.id, to);
                    float fx = fx(x, cw(p)), fy = fy(y, ch(p));
                    data.board().move(p.id, fx, fy);
                    send(BoardActionPacket.RESIZE, p.id, to, 0, 0);
                    send(BoardActionPacket.MOVE, p.id, 0, fx, fy);
                }
                return true;
            }
        }
        if (mx < cx0) {
            int most = Math.max(0, data.casebook().size() * (CH + 4) - (h - TAB - 20));
            stripScroll = (int) Math.max(0, Math.min(most, stripScroll - delta * 16));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (note.isFocused() && (key == 257 || key == 335)) {   // Enter: pin the note somewhere near the middle
            String text = note.getValue().strip();
            if (!text.isEmpty()) {
                int n = data.board().pins.size();
                ModNetwork.CHANNEL.sendToServer(new BoardActionPacket(data.pos(), BoardActionPacket.NOTE, 0, 0,
                        0.4f + (n * 37 % 20) / 100f, 0.4f + (n * 53 % 20) / 100f, text));
                note.setValue("");
                UiSounds.pin(1f);
            }
            return true;
        }
        if (note.isFocused() && key != 256) return note.keyPressed(key, scan, mods) || true;
        if (key == 256 && picking >= 0) {   // Escape shuts the dropdown, not the board
            picking = -1;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        if (closed) return;
        closed = true;
        lastClosed = data.pos();
        closedAt = System.currentTimeMillis();
        ModNetwork.CHANNEL.sendToServer(BoardActionPacket.of(data.pos(), BoardActionPacket.CLOSE, 0, 0, 0, 0));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
