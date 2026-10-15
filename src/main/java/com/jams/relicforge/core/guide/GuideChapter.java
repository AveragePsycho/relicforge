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
 */
public final class GuideChapter {
    public final String id;
    public final Icon icon;
    private final List<GuidePage> pages = new ArrayList<>();
    /** Section title keys by the index of the section's first page. */
    private final TreeMap<Integer, String> sections = new TreeMap<>();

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
