package com.jams.relicforge.core.guide;

import java.util.List;

/**
 * The open book: which chapter and page are showing, the page's live picture, and the whole spread
 * drawn onto a {@link Canvas}: the chapter tabs down the left (icon and title), the page's picture,
 * its caption, and the page dots and arrows along the bottom. The game's screen only scales it to
 * the window and passes input in; tests and previews draw exactly the same thing.
 *
 * <p>Coordinates are the panel's own, {@link #W} by {@link #H}, from its top-left corner.
 */
public final class GuideView {
    public static final int W = 380, H = 238;
    static final int LIST_X = 4, LIST_Y = 28, LIST_W = 110;
    static final int PAGE_X = LIST_X + LIST_W + 6, PAGE_W = W - PAGE_X - 4;
    static final int VIS_X = PAGE_X + (PAGE_W - GuideBook.VISUAL_W) / 2, VIS_Y = 42;
    static final int CAP_Y = VIS_Y + GuideBook.VISUAL_H + 6;
    static final int FOOT_Y = H - 17;

    public static final int PANEL = 0xF01E1A26, EDGE = 0xFF5B4A7A, PAPER = 0xFF2A2433, STAGE = 0xFF17131D;

    private static int lastChapter, lastPage;

    private final GuideBook book;
    private final AnvilArt art = new AnvilArt();
    private int chapter, page, ticks;
    private Visual visual;

    public GuideView(GuideBook book) {
        this(book, lastChapter, lastPage);
    }

    public GuideView(GuideBook book, int chapter, int page) {
        this.book = book;
        show(chapter, page);
    }

    private List<GuideChapter> chapters() {
        return book.chapters();
    }

    public int chapter() {
        return chapter;
    }

    public int page() {
        return page;
    }

    public Visual visual() {
        return visual;
    }

    /** Opens a chapter at a page (-1: its last page). */
    public void show(int c, int p) {
        chapter = Math.max(0, Math.min(chapters().size() - 1, c));
        int pages = chapters().get(chapter).pages().size();
        page = p < 0 ? pages - 1 : Math.max(0, Math.min(pages - 1, p));
        GuidePage gp = current();
        visual = gp == null ? null : gp.visual().get();
        lastChapter = chapter;
        lastPage = page;
    }

    public GuidePage current() {
        List<GuidePage> pages = chapters().get(chapter).pages();
        return pages.isEmpty() ? null : pages.get(page);
    }

    /** Turns one page forward or back, across chapters. Returns whether it moved. */
    public boolean turn(int d) {
        int pages = chapters().get(chapter).pages().size();
        if (d > 0) {
            if (page < pages - 1) show(chapter, page + 1);
            else if (chapter < chapters().size() - 1) show(chapter + 1, 0);
            else return false;
        } else {
            if (page > 0) show(chapter, page - 1);
            else if (chapter > 0) show(chapter - 1, -1);
            else return false;
        }
        return true;
    }

    public boolean canTurn(int d) {
        if (d > 0) return page < chapters().get(chapter).pages().size() - 1 || chapter < chapters().size() - 1;
        return page > 0 || chapter > 0;
    }

    public void tick() {
        ticks++;
        art.tick();
        if (ticks % 60 == 0) art.strike(0.35f);
        if (visual != null) visual.tick();
    }

    private int rowH() {
        return Math.min(16, (H - LIST_Y - 4) / Math.max(1, chapters().size()));
    }

    /** Which chapter tab is at (x, y), or -1. */
    public int tabAt(double x, double y) {
        if (x < LIST_X || x >= LIST_X + LIST_W || y < LIST_Y) return -1;
        int i = (int) ((y - LIST_Y) / rowH());
        return i < chapters().size() ? i : -1;
    }

    /** Which page dot (or arrow: -2 back, -3 forward) is at (x, y), or -1. */
    public int footAt(double x, double y) {
        if (y < FOOT_Y - 2 || y > FOOT_Y + 14) return -1;
        if (x >= PAGE_X && x < PAGE_X + 20) return -2;
        if (x >= PAGE_X + PAGE_W - 20 && x < PAGE_X + PAGE_W) return -3;
        int n = chapters().get(chapter).pages().size(), dx = dotsX(n);
        for (int i = 0; i < n; i++) if (x >= dx + i * 12 - 2 && x < dx + i * 12 + 9) return i;
        return -1;
    }

    private int dotsX(int n) {
        return PAGE_X + PAGE_W / 2 - n * 6;
    }

    /** A click; returns whether it turned the book (so the screen plays the page sound). */
    public boolean click(double x, double y) {
        int tab = tabAt(x, y);
        if (tab >= 0 && tab != chapter) {
            show(tab, 0);
            return true;
        }
        int foot = footAt(x, y);
        if (foot == -2) return turn(-1);
        if (foot == -3) return turn(1);
        if (foot >= 0 && foot != page) {
            show(chapter, foot);
            return true;
        }
        return false;
    }

    public void draw(Canvas c, int ox, int oy, double mouseX, double mouseY, float partial) {
        int mx = (int) Math.floor(mouseX) - ox, my = (int) Math.floor(mouseY) - oy;
        c.fill(ox - 1, oy - 1, ox + W + 1, oy + H + 1, EDGE);
        c.fill(ox, oy, ox + W, oy + H, PANEL);
        // Title.
        art.draw(c, ox + 18, oy + 8, 1, ticks + partial, 0xFFB040, false);
        c.text("item.relicforge.smiths_guide", ox + 50, oy + 9, Draw.EMBER);
        String where = "guide.relicforge.chapter_of";
        c.text(where, ox + W - 8 - c.width(where, chapter + 1, chapters().size()), oy + 9, Draw.MUTED, chapter + 1, chapters().size());
        c.fill(ox + 4, oy + 22, ox + W - 4, oy + 23, 0xFF3A3150);
        // Chapter tabs.
        int row = rowH(), hover = tabAt(mx, my);
        for (int i = 0; i < chapters().size(); i++) {
            GuideChapter ch = chapters().get(i);
            int ty = oy + LIST_Y + i * row;
            boolean on = i == chapter;
            if (on) c.fill(ox + LIST_X, ty, ox + LIST_X + LIST_W, ty + row - 1, 0xFF3A3150);
            else if (i == hover) c.fill(ox + LIST_X, ty, ox + LIST_X + LIST_W, ty + row - 1, 0xFF2A2433);
            if (on) c.fill(ox + LIST_X, ty, ox + LIST_X + 2, ty + row - 1, Draw.EMBER);
            float s = Math.min(1, (row - 2) / 16f);
            c.icon(ch.icon, ox + LIST_X + 4, ty + (row - 1 - Math.round(16 * s)) / 2, s);
            int tx = ox + LIST_X + 6 + Math.round(16 * s) + 2;
            fit(c, ch.title(), tx, ty + (row - 9) / 2, ox + LIST_X + LIST_W - 2 - tx, on ? Draw.WHITE : i == hover ? Draw.TEXT : Draw.MUTED);
        }
        // The page.
        c.fill(ox + PAGE_X, oy + 26, ox + PAGE_X + PAGE_W, oy + H - 4, PAPER);
        GuideChapter ch = chapters().get(chapter);
        c.text(ch.title(), ox + PAGE_X + 6, oy + 30, Draw.EMBER);
        GuidePage gp = current();
        Draw.box(c, ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, STAGE, 0xFF3A3150);
        if (gp != null && visual != null) {
            // Clipped, so sparks and the like can fly off the edge of the picture.
            c.clip(ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H);
            visual.draw(c, ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, partial);
            c.unclip();
            c.paragraph(gp.caption(), ox + VIS_X, oy + CAP_Y, GuideBook.VISUAL_W, Draw.TEXT);
        }
        // Page dots and arrows.
        int n = ch.pages().size(), dx = dotsX(n), foot = footAt(mx, my);
        for (int i = 0; i < n; i++) {
            int col = i == page ? Draw.EMBER : i == foot ? Draw.TEXT : 0xFF5B4A7A;
            c.fill(ox + dx + i * 12, oy + FOOT_Y + 4, ox + dx + i * 12 + 7, oy + FOOT_Y + 7, col);
        }
        arrowButton(c, ox + PAGE_X + 2, oy + FOOT_Y, "=<", canTurn(-1), foot == -2);
        arrowButton(c, ox + PAGE_X + PAGE_W - 18, oy + FOOT_Y, "=>", canTurn(1), foot == -3);
    }

    private static void arrowButton(Canvas c, int x, int y, String label, boolean active, boolean hover) {
        c.fill(x, y, x + 16, y + 12, !active ? 0xFF241E2E : hover ? 0xFF5B4A7A : 0xFF3A3150);
        c.text(label, x + 5, y + 2, active ? Draw.TEXT : 0xFF5B4A7A);
    }

    /** Text cut to fit with "..." (a hover shows the whole). */
    private static void fit(Canvas c, String key, int x, int y, int maxW, int colour) {
        if (c.width(key) <= maxW) {
            c.text(key, x, y, colour);
            return;
        }
        c.tip(x, y - 2, maxW, 12, key);
        c.scaled(key, x, y + 1, Math.max(0.6f, maxW / (float) c.width(key)), colour);
    }
}
