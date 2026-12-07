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
    /**
     * Create integration (C9 A): an unlock "mod:create|relicforge:main/runeworks" waits on that mod being installed as
     * well as on the rest. Pages for another mod's parts stay out of books where the mod isn't.
     */
    public static final String MOD_UNLOCK = "mod:";

    /** An unlock that waits on {@code modId} being installed, then on {@code then}. */
    public static String mod(String modId, String then) {
        return MOD_UNLOCK + modId + "|" + then;
    }

    /** The mod a {@link #mod} unlock waits on, or null for any other unlock. */
    public static String modOf(String unlock) {
        if (unlock == null || !unlock.startsWith(MOD_UNLOCK)) return null;
        int bar = unlock.indexOf('|');
        return bar < 0 ? unlock.substring(MOD_UNLOCK.length()) : unlock.substring(MOD_UNLOCK.length(), bar);
    }

    /** What a {@link #mod} unlock waits on once the mod is there (null for nothing more); any other unlock as it is. */
    public static String afterMod(String unlock) {
        if (modOf(unlock) == null) return unlock;
        int bar = unlock.indexOf('|');
        return bar < 0 || bar == unlock.length() - 1 ? null : unlock.substring(bar + 1);
    }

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
