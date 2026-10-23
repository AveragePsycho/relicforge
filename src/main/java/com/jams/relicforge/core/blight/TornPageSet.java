package com.jams.relicforge.core.blight;

/**
 * The Encroachment set of torn pages (mid-game E1, Jams G10/G12 A): five pages in the same unknown hand as the first
 * loose page, about the Blight's coming, found as loot in Holds and Spire sites. Each player finds their own, in order
 * (the next one they haven't found), one copy for each player there. Reading one writes it into their Smith's Guide's
 * loose pages: each page waits on its own criterion of the advancement {@link #ADVANCEMENT}, so all five read earns it.
 * Project files midgame/midgame-gap-brainstorm.md.
 */
public final class TornPageSet {
    private TornPageSet() {}

    /** Pages in the set. */
    public static final int PAGES = 5;
    /** The advancement whose criteria the pages are (code-granted, tools/gen_advancements.py). */
    public static final String ADVANCEMENT = "main/encroachment";
    /** The chance a Hold floor's Knot leaves a page when it is cut (a Throne's Sovereign and a Spire's Crucible always do). */
    public static final double FLOOR_CHANCE = 0.5;
    /** How near a Knot (in blocks) a player must be when it's cut to find the page. */
    public static final double NEAR_KNOT = 32;

    /** A page number, kept to 1..PAGES. */
    public static int clamp(int page) {
        return Math.max(1, Math.min(PAGES, page));
    }

    /** The advancement criterion page {@code n} writes in. */
    public static String criterion(int n) {
        return "page_" + clamp(n);
    }

    /** What page {@code n}'s guide page waits on: {@code relicforge:main/encroachment#page_n} (an advancement's criterion). */
    public static String unlock(int n) {
        return "relicforge:" + ADVANCEMENT + "#" + criterion(n);
    }

    /** The next page someone who has found {@code found} (bit n-1 for page n) finds, or 0 with all found. */
    public static int next(int found) {
        for (int n = 1; n <= PAGES; n++) if ((found & (1 << (n - 1))) == 0) return n;
        return 0;
    }

    /** {@code found} with page {@code n} found too. */
    public static int with(int found, int n) {
        return found | (1 << (clamp(n) - 1));
    }
}
