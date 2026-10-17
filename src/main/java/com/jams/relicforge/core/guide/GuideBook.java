package com.jams.relicforge.core.guide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Smith's Guide's contents: chapters of pages, each page a picture and a short caption.
 * {@link GuideContent} writes the book; anything else adds to it here, so a new feature documents
 * itself without touching the screen:
 * <pre>
 *   GuideBook.get().chapter("relics").page(MyDemo::new, "guide.relicforge.page.relics.my_rule");
 *   GuideBook.get().addChapter("gear", Icon.of("artifact_blade"), "artifacts").page(...);
 * </pre>
 * Add pages from common setup (or a static block in the feature's own guide class); the book is
 * read every time the guide opens. A page can wait on an advancement (a third argument to {@code page}); the
 * screen shows each reader {@link #shownTo} their own copy.
 */
public final class GuideBook {
    /** The size of every page's picture. */
    public static final int VISUAL_W = 248, VISUAL_H = 124;
    /** A caption fits this many lines under the picture. */
    public static final int CAPTION_LINES = 4;

    private static GuideBook instance;

    private final List<GuideChapter> chapters = new ArrayList<>();

    public static synchronized GuideBook get() {
        if (instance == null) {
            instance = new GuideBook();
            GuideContent.write(instance);
        }
        return instance;
    }

    /** A fresh book with just the default contents (for tests and previews). */
    public static GuideBook fresh() {
        GuideBook b = new GuideBook();
        GuideContent.write(b);
        return b;
    }

    /** Adds a chapter at the end. */
    public GuideChapter addChapter(String id, Icon icon) {
        return addChapter(id, icon, null);
    }

    /** Adds a chapter right after {@code after} (at the end if that isn't found), or returns it if it exists. */
    public GuideChapter addChapter(String id, Icon icon, String after) {
        GuideChapter existing = find(id);
        if (existing != null) return existing;
        GuideChapter c = new GuideChapter(id, icon);
        int at = chapters.size();
        for (int i = 0; i < chapters.size(); i++) if (chapters.get(i).id.equals(after)) at = i + 1;
        chapters.add(at, c);
        return c;
    }

    /** The chapter with this id; throws if there isn't one. */
    public GuideChapter chapter(String id) {
        GuideChapter c = find(id);
        if (c == null) throw new IllegalArgumentException("No guide chapter " + id);
        return c;
    }

    public GuideChapter find(String id) {
        for (GuideChapter c : chapters) if (c.id.equals(id)) return c;
        return null;
    }

    /**
     * The book as one reader has it (rf393): pages that wait on an advancement they haven't earned are left out, and
     * a chapter with no pages left (the loose pages, before any are found) goes from the tab list.
     */
    public GuideBook shownTo(java.util.function.Predicate<String> earned) {
        GuideBook b = new GuideBook();
        for (GuideChapter c : chapters) {
            GuideChapter mine = c.shownTo(earned);
            if (!mine.pages().isEmpty()) b.chapters.add(mine);
        }
        return b;
    }

    /** Every advancement some page waits on (rf417: what /relicforge guide unlock grants). */
    public java.util.Set<String> unlocks() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (GuideChapter c : chapters) for (GuidePage p : c.pages()) if (p.unlock() != null) out.add(p.unlock());
        return out;
    }

    public List<GuideChapter> chapters() {
        return Collections.unmodifiableList(chapters);
    }
}
