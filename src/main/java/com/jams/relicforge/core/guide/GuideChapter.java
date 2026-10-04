package com.jams.relicforge.core.guide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A chapter: its id (its title is {@code guide.relicforge.chapter.<id>}), its tab icon and its pages. */
public final class GuideChapter {
    public final String id;
    public final Icon icon;
    private final List<GuidePage> pages = new ArrayList<>();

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

    /** Adds a page at {@code index} (clamped), for pages that belong between existing ones. */
    public GuideChapter insert(int index, GuidePage page) {
        pages.add(Math.max(0, Math.min(pages.size(), index)), page);
        return this;
    }

    public List<GuidePage> pages() {
        return Collections.unmodifiableList(pages);
    }

    public String title() {
        return "guide.relicforge.chapter." + id;
    }
}
