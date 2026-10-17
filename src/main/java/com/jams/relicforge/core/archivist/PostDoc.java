package com.jams.relicforge.core.archivist;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The cured Archivist's research (design 7.3, F10 A): once the Godbox has run, every deed carries {@link #TAG} (the
 * Archivist reads the Ledger itself now), and a few carry what only a cured world has: Blight left dormant in the
 * overworld, the finished dish (the Annex) it can bear to look at again, and Department Heads wearing its mark. The
 * post-doctoral lines of inquiry and title themes answer these tags.
 */
public final class PostDoc {
    private PostDoc() {}

    public static final String TAG = "postdoc";
    /** Blight fought in the overworld after the cure: what's left of it, asleep. */
    public static final String DORMANT = "dormant";
    /** Anything done in the Annex after the cure. */
    public static final String FINISHED_DISH = "finished_dish";
    /** A Department Head beaten after the cure, wearing the Archivist's mark. */
    public static final String MARKED = "marked";
    /** A deed against a Department Head, cured or not (research subject tag). */
    public static final String HEAD = "department_head";

    /** The tags a deed gains in a cured world ({@code tags} its own, {@code overworld}/{@code annex} where it happened). */
    public static Set<String> extra(boolean cured, boolean overworld, boolean annex, Set<String> tags) {
        Set<String> out = new LinkedHashSet<>();
        if (!cured) return out;
        out.add(TAG);
        if (overworld && tags.contains("blight")) out.add(DORMANT);
        if (annex) out.add(FINISHED_DISH);
        if (tags.contains(HEAD)) out.add(MARKED);
        return out;
    }
}
