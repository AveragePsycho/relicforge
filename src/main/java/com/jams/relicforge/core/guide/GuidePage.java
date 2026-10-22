package com.jams.relicforge.core.guide;

import java.util.function.Supplier;

/**
 * One page: a picture and a caption of a line or three under it.
 *
 * @param visual  makes the page's picture (a new one each time the page opens)
 * @param caption the lang key of the caption
 * @param unlock  the advancement (e.g. {@code relicforge:main/annex}) that writes this page into the reader's book,
 *                or null for a page that is always there (rf393: later pages are found, not read ahead)
 */
public record GuidePage(Supplier<Visual> visual, String caption, String unlock) {
    /** rf490: an unlock starting with this waits on the reader having made that named alloy (AlloyBook), not on an advancement. */
    public static final String ALLOY_UNLOCK = "alloy:";

    public GuidePage(Supplier<Visual> visual, String caption) {
        this(visual, caption, null);
    }

    public static GuidePage of(Supplier<Visual> visual, String caption) {
        return new GuidePage(visual, caption);
    }

    /** Whether a reader who has earned what {@code earned} says has this page. */
    public boolean shownTo(java.util.function.Predicate<String> earned) {
        return unlock == null || earned.test(unlock);
    }
}
