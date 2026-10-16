package com.jams.relicforge.core.guide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A chapter: its id (its title is {@code guide.relicforge.chapter.<id>}), its tab icon and its pages.
 * A long chapter can split its pages into named sections ({@link #section}); the book shows the open
 * page's section beside the chapter title and gaps between each section's page dots (rf377).
 * A page can wait on an advancement ({@link #page(java.util.function.Supplier, String, String)}): the reader's
 * copy ({@link #shownTo}) leaves it out until it's earned, and its sections reflow round the gap (rf392).
 */
public final class GuideChapter {
    public final String id;
    public final Icon icon;
    private final List<GuidePage> pages = new ArrayList<>();
    /** Section title keys by the index of the section's first page. */
    private final TreeMap<Integer, String> sections = new TreeMap<>();
    private int unwritten;

    GuideChapter(String id, Icon icon) {
        this.id = id;
        this.icon = icon;
    }

    /** Adds a page at the end. */
    public GuideChapter page(GuidePage page) {
        pages.add(page);
        return this;
    }

    /** Adds a page, captioned {@code caption}, at the end. */
    public GuideChapter page(java.util.function.Supplier<Visual> visual, String caption) {
        return page(GuidePage.of(visual, caption));
    }

    /** Adds a page that only appears once the reader has the advancement {@code unlock} (e.g. {@code relicforge:main/annex}). */
    public GuideChapter page(java.util.function.Supplier<Visual> visual, String caption, String unlock) {
        return page(new GuidePage(visual, caption, unlock));
    }

    /**
     * The chapter as this reader has it: only the pages {@code earned} unlocks, sections kept on the pages left
     * (a section with none left goes), and {@link #unwritten()} counting the pages still to find.
     */
    public GuideChapter shownTo(java.util.function.Predicate<String> earned) {
        GuideChapter out = new GuideChapter(id, icon);
        for (int i = 0; i < pages.size(); i++) {
            if (!pages.get(i).shownTo(earned)) {
                out.unwritten++;
                continue;
            }
            // A section starting here, or one whose first pages were all left out, starts at this page.
            Map.Entry<Integer, String> s = sections.floorEntry(i);
            if (s != null && !out.sections.containsValue(s.getValue())) out.sections.put(out.pages.size(), s.getValue());
            out.pages.add(pages.get(i));
        }
        return out;
    }

    /** How many of this chapter's pages the reader hasn't found yet (0 for the whole book). */
    public int unwritten() {
        return unwritten;
    }

    /** Starts a section, titled by the lang key {@code title}, at the next page added. */
    public GuideChapter section(String title) {
        sections.put(pages.size(), title);
        return this;
    }

    /** Adds a page at {@code index} (clamped), for pages that belong between existing ones (into the section there). */
    public GuideChapter insert(int index, GuidePage page) {
        int at = Math.max(0, Math.min(pages.size(), index));
        pages.add(at, page);
        TreeMap<Integer, String> moved = new TreeMap<>();
        for (Map.Entry<Integer, String> e : sections.entrySet()) moved.put(e.getKey() > at ? e.getKey() + 1 : e.getKey(), e.getValue());
        sections.clear();
        sections.putAll(moved);
        return this;
    }

    /** The section the page is in: its title key, first page and page count; null when the chapter has no sections there. */
    public Section sectionOf(int page) {
        Map.Entry<Integer, String> e = sections.floorEntry(page);
        if (e == null) return null;
        Integer next = sections.higherKey(e.getKey());
        return new Section(e.getValue(), e.getKey(), (next == null ? pages.size() : next) - e.getKey());
    }

    /** Whether a new section starts at this page (after the first). */
    public boolean startsSection(int page) {
        return page > 0 && sections.containsKey(page);
    }

    /** A run of pages under one title. */
    public record Section(String title, int first, int count) {}

    public List<GuidePage> pages() {
        return Collections.unmodifiableList(pages);
    }

    public String title() {
        return "guide.relicforge.chapter." + id;
    }
}
