package com.jams.relicforge.core.guide;

import com.jams.relicforge.core.ui.ForgeFrame;

import java.util.List;

/**
 * The open book: which chapter and page are showing, the page's live picture, and the whole spread
 * drawn onto a {@link Canvas}: the chapter tabs down the left (icon and title), the page's picture,
 * its caption, and the page dots and arrows along the bottom. The screen hands it the reader's own copy of the
 * book ({@link GuideBook#shownTo}); the last page of a chapter with pages still to find says so. The game's screen only scales it to
 * the window and passes input in; tests and previews draw exactly the same thing.
 *
 * <p>Coordinates are the panel's own, {@link #W} by {@link #H}, from its top-left corner.
 */
public final class GuideView {
    public static final int W = 380, H = 250;
    static final int LIST_X = 4, LIST_Y = 28, LIST_W = 110;
    static final int PAGE_X = LIST_X + LIST_W + 6, PAGE_W = W - PAGE_X - 4;
    static final int VIS_X = PAGE_X + (PAGE_W - GuideBook.VISUAL_W) / 2, VIS_Y = 42;
    static final int CAP_Y = VIS_Y + GuideBook.VISUAL_H + 6;
    static final int FOOT_Y = H - 17;

    /** The book's colours: ForgeFrame's walnut and brass (rf320), as the J sheet and the radial menu. */
    public static final int EDGE = ForgeFrame.EDGE, PAPER = Draw.PAPER, STAGE = Draw.STAGE;

    private static int lastChapter, lastPage;

    private final GuideBook book;
    private final AnvilArt art = new AnvilArt();
    private int chapter, page, ticks;
    private Visual visual;
    /** Guide pass (2026-10-27, Q3 A): the pages new to this reader, told when one is opened; the open one was new. */
    private java.util.function.Predicate<GuidePage> unread = p -> false;
    private java.util.function.Consumer<GuidePage> onRead = p -> {};
    private boolean fresh;
    /** The caption key of the page the hovered keyword link opens, from the last draw; null when none is hovered. */
    private String link;
    /** Keyword links' colour: the brass of the book's trim, lit. */
    public static final int LINK = 0xFFE8C170;
    /** The ribbon that marks a page written in since the reader last looked. */
    public static final int RIBBON = 0xFFC2412F, RIBBON_LIGHT = 0xFFE8735A;

    public GuideView(GuideBook book) {
        this(book, lastChapter, lastPage);
    }

    public GuideView(GuideBook book, int chapter, int page) {
        this.book = book;
        show(chapter, page);
    }

    /** Marks new pages with a ribbon (tab, page corner and page dot) and tells {@code onRead} as each is opened. */
    public GuideView reads(java.util.function.Predicate<GuidePage> unread, java.util.function.Consumer<GuidePage> onRead) {
        this.unread = unread;
        this.onRead = onRead;
        mark();
        return this;
    }

    private void mark() {
        GuidePage gp = current();
        fresh = gp != null && unread.test(gp);
        if (fresh) onRead.accept(gp);
    }

    /** Whether the open page was new when it was opened. */
    public boolean fresh() {
        return fresh;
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
        mark();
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
        GuideChapter ch = chapters().get(chapter);
        int[] dots = dots(ch);
        int dw = dotWidth(ch), pad = dw < DOT ? 0 : 2;
        for (int i = 0; i < dots.length; i++) if (x >= dots[i] - pad && x < dots[i] + Math.max(dw + pad, pitch(ch))) return i;
        return -1;
    }

    static final int DOT = 7, SECTION_GAP = 6;

    /**
     * Each page dot's left edge, centred between the arrows: 12 apart, closer when a long chapter needs it,
     * with a gap where a section starts (rf377). A chapter too long even for touching dots (rf490: the alloy pages)
     * draws them narrower ({@link #dotWidth}).
     */
    private static int[] dots(GuideChapter ch) {
        int n = ch.pages().size(), gaps = gaps(ch), pitch = pitch(ch), dw = dotWidth(ch);
        int x = PAGE_X + PAGE_W / 2 - (Math.max(0, n - 1) * pitch + dw + gaps * SECTION_GAP) / 2;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            if (ch.startsSection(i)) x += SECTION_GAP;
            out[i] = x;
            x += pitch;
        }
        return out;
    }

    private static int gaps(GuideChapter ch) {
        int gaps = 0;
        for (int i = 0; i < ch.pages().size(); i++) if (ch.startsSection(i)) gaps++;
        return gaps;
    }

    private static int pitch(GuideChapter ch) {
        int n = ch.pages().size();
        int room = PAGE_W - 48 - DOT - gaps(ch) * SECTION_GAP;
        return n < 2 ? 12 : Math.max(3, Math.min(12, room / (n - 1)));
    }

    /** How wide a chapter's page dots are: {@link #DOT}, narrower when they'd otherwise run into each other. */
    static int dotWidth(GuideChapter ch) {
        return Math.min(DOT, pitch(ch) - 1);
    }

    /** The chapter and page whose caption is {@code caption} in this reader's book, or null. */
    public int[] locate(String caption) {
        for (int c = 0; c < chapters().size(); c++) {
            List<GuidePage> pages = chapters().get(c).pages();
            for (int p = 0; p < pages.size(); p++) if (pages.get(p).caption().equals(caption)) return new int[] {c, p};
        }
        return null;
    }

    /** Follows a keyword link: opens the page whose caption is {@code caption}. Returns whether it moved. */
    public boolean follow(String caption) {
        int[] to = locate(caption);
        if (to == null || (to[0] == chapter && to[1] == page)) return false;
        show(to[0], to[1]);
        return true;
    }

    /** A click; returns whether it turned the book (so the screen plays the page sound). */
    public boolean click(double x, double y) {
        if (link != null && y >= CAP_Y && follow(link)) return true;
        if (visual != null && x >= VIS_X && y >= VIS_Y && x < VIS_X + GuideBook.VISUAL_W && y < VIS_Y + GuideBook.VISUAL_H
                && visual.click((int) Math.floor(x - VIS_X), (int) Math.floor(y - VIS_Y))) return true;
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
        window(c, ox, oy);
        // Title.
        art.draw(c, ox + 18, oy + 8, 1, ticks + partial, 0xFFB040, false);
        c.text("item.relicforge.smiths_guide", ox + 50, oy + 10, ForgeFrame.BRASS_LIGHT);
        String where = "guide.relicforge.chapter_of";
        c.text(where, ox + W - 10 - c.width(where, chapter + 1, chapters().size()), oy + 10, Draw.MUTED, chapter + 1, chapters().size());
        ForgeFrame.rule(c::fill, ox + 6, ox + W - 6, oy + 23);
        // Chapter tabs: brass plates, the open one lit with an ember edge.
        int row = rowH(), hover = tabAt(mx, my);
        for (int i = 0; i < chapters().size(); i++) {
            GuideChapter ch = chapters().get(i);
            int ty = oy + LIST_Y + i * row;
            boolean on = i == chapter;
            if (on) {
                c.fill(ox + LIST_X, ty, ox + LIST_X + LIST_W, ty + row - 1, ForgeFrame.PLATE_HOVER);
                c.fill(ox + LIST_X, ty, ox + LIST_X + LIST_W, ty + 1, 0x30FFFFFF);
                c.fill(ox + LIST_X, ty, ox + LIST_X + 2, ty + row - 1, Draw.EMBER);
            } else if (i == hover) c.fill(ox + LIST_X, ty, ox + LIST_X + LIST_W, ty + row - 1, ForgeFrame.PLATE);
            float s = Math.min(1, (row - 2) / 16f);
            c.icon(ch.icon, ox + LIST_X + 4, ty + (row - 1 - Math.round(16 * s)) / 2, s);
            int tx = ox + LIST_X + 6 + Math.round(16 * s) + 2;
            boolean news = false;
            for (GuidePage p : ch.pages()) news |= unread.test(p);
            fit(c, ch.title(), tx, ty + (row - 9) / 2, ox + LIST_X + LIST_W - 2 - tx - (news ? 6 : 0), on ? ForgeFrame.VALUE : i == hover ? Draw.TEXT : Draw.MUTED);
            if (news) ribbon(c, ox + LIST_X + LIST_W - 7, ty - 1, Math.min(row, 12));
        }
        // The page: a dark inset with a brass edge, the chapter's name, and the picture on its stage.
        Draw.box(c, ox + PAGE_X, oy + 26, PAGE_W, H - 30, PAPER, ForgeFrame.BRASS_DARK);
        GuideChapter ch = chapters().get(chapter);
        int titleW = c.text(ch.title(), ox + PAGE_X + 6, oy + 30, Draw.EMBER);
        GuideChapter.Section section = ch.sectionOf(page);
        if (section != null) {
            // The section beside the chapter title, after a small brass diamond, and the page within it on the right.
            int sx = ox + PAGE_X + 6 + titleW + 5;
            c.fill(sx + 1, oy + 33, sx + 2, oy + 36, ForgeFrame.BRASS);
            c.fill(sx, oy + 34, sx + 3, oy + 35, ForgeFrame.BRASS);
            String count = "guide.relicforge.section_page";
            int countW = c.width(count, page - section.first() + 1, section.count());
            fit(c, section.title(), sx + 8, oy + 30, ox + PAGE_X + PAGE_W - 12 - countW - sx - 8, ForgeFrame.BRASS_LIGHT);
            c.text(count, ox + PAGE_X + PAGE_W - 6 - countW, oy + 30, Draw.MUTED, page - section.first() + 1, section.count());
        }
        GuidePage gp = current();
        Draw.box(c, ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, STAGE, ForgeFrame.BRASS_DARK);
        if (gp != null && visual != null) {
            // Clipped, so sparks and the like can fly off the edge of the picture.
            c.clip(ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H);
            visual.draw(c, ox + VIS_X, oy + VIS_Y, GuideBook.VISUAL_W, GuideBook.VISUAL_H, partial);
            c.unclip();
            // Keyword links (STYLE.md, Links): a term with its own page in this reader's book opens it when clicked.
            link = c.linkedParagraph(gp.caption(), ox + VIS_X, oy + CAP_Y, GuideBook.VISUAL_W, Draw.TEXT, LINK,
                    text -> GuideLinks.get().find(text, gp.caption(), k -> locate(k) != null));
            int[] to = link == null ? null : locate(link);
            if (to != null) c.tip(ox + VIS_X, oy + CAP_Y, GuideBook.VISUAL_W, FOOT_Y - CAP_Y - 12, "guide.relicforge.link",
                    c.words(chapters().get(to[0]).title()));
        } else link = null;
        if (fresh) ribbon(c, ox + PAGE_X + PAGE_W - 12, oy + 25, 14);
        // rf393: a chapter with pages still to find says so on its last page.
        if (ch.unwritten() > 0 && page == ch.pages().size() - 1) {
            Draw.centred(c, "guide.relicforge.unwritten", ox + PAGE_X + PAGE_W / 2, oy + FOOT_Y - 11, Draw.MUTED);
        }
        // Page dots and arrows.
        int[] dots = dots(ch);
        int foot = footAt(mx, my), dw = dotWidth(ch);
        for (int i = 0; i < dots.length; i++) {
            int col = i == page ? Draw.EMBER : i == foot ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK;
            c.fill(ox + dots[i], oy + FOOT_Y + 4, ox + dots[i] + dw, oy + FOOT_Y + 7, col);
            if (unread.test(ch.pages().get(i))) c.fill(ox + dots[i], oy + FOOT_Y + 1, ox + dots[i] + dw, oy + FOOT_Y + 3, RIBBON);
            // Hovering a dot in a sectioned chapter names its section.
            GuideChapter.Section s = ch.sectionOf(i);
            if (s != null) c.tip(ox + dots[i] - (dw < DOT ? 0 : 2), oy + FOOT_Y, dw < DOT ? dw + 1 : DOT + 4, 12, s.title());
        }
        arrowButton(c, ox + PAGE_X + 2, oy + FOOT_Y, "=<", canTurn(-1), foot == -2);
        arrowButton(c, ox + PAGE_X + PAGE_W - 18, oy + FOOT_Y, "=>", canTurn(1), foot == -3);
    }

    /** A bookmark ribbon hanging from (x, y), 5 wide and {@code h} long, its end cut in a notch. */
    public static void ribbon(Canvas c, int x, int y, int h) {
        c.fill(x, y, x + 5, y + h - 2, RIBBON);
        c.fill(x, y, x + 1, y + h - 2, RIBBON_LIGHT);
        c.fill(x, y + h - 2, x + 2, y + h, RIBBON);
        c.fill(x + 3, y + h - 2, x + 5, y + h, RIBBON);
        c.fill(x + 4, y, x + 5, y + h, 0x40000000);
    }

    /** ForgeFrame's walnut window without its drop shadow (the book's drawing stays inside its own box). */
    private static void window(Canvas c, int x, int y) {
        int r = x + W, b = y + H;
        c.fill(x - 1, y - 1, r + 1, b + 1, ForgeFrame.EDGE);
        for (int i = 0; i < 4; i++) {
            int y0 = y + H * i / 4, y1 = y + H * (i + 1) / 4;
            c.fill(x, y0, r, y1, ForgeFrame.mix(ForgeFrame.WOOD_TOP, ForgeFrame.WOOD_BOTTOM, i / 3.0));
        }
        long seed = 0x5317L;
        for (int i = 0; i < H / 16; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int gy = y + 4 + (int) ((seed >>> 33) % (H - 8)), gx = x + 3 + (int) ((seed >>> 13) % (W / 2));
            c.fill(gx, gy, Math.min(r - 3, gx + 30 + (int) ((seed >>> 50) % (W / 3))), gy + 1, 0x0CFFFFFF);
        }
        ForgeFrame.outline(c::fill, x + 2, y + 2, W - 4, H - 4, ForgeFrame.BRASS);
        c.fill(x + 3, y + 3, r - 3, y + 4, 0x40FFFFFF);
        for (int[] s : new int[][] {{x + 4, y + 4}, {r - 6, y + 4}, {x + 4, b - 6}, {r - 6, b - 6}}) {
            c.fill(s[0], s[1], s[0] + 2, s[1] + 2, ForgeFrame.BRASS_LIGHT);
            c.fill(s[0] + 1, s[1] + 1, s[0] + 2, s[1] + 2, ForgeFrame.BRASS_DARK);
        }
    }

    private static void arrowButton(Canvas c, int x, int y, String label, boolean active, boolean hover) {
        c.fill(x - 1, y - 1, x + 17, y + 13, active ? ForgeFrame.BRASS_DARK : 0xFF2A2018);
        c.fill(x, y, x + 16, y + 12, !active ? Draw.CARD : hover ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        if (active) c.fill(x, y, x + 16, y + 1, 0x30FFFFFF);
        c.text(label, x + 5, y + 2, active ? (hover ? ForgeFrame.VALUE : Draw.TEXT) : ForgeFrame.BRASS_DARK);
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
