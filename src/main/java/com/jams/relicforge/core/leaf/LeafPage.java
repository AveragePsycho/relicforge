package com.jams.relicforge.core.leaf;

import java.util.List;

/**
 * The Ledger's Pages tab (New Leaf): what the reader sees of their own pages. Shown once they have reached level 60 or
 * turned a page; until then the tab stays out of the book.
 *
 * @param level    their level now
 * @param peak     the highest they ever reached
 * @param leaves   pages turned
 * @param canTurn  whether they can turn one now (level 60, fewer than five turned, at a board)
 * @param points   the points they would lose
 * @param paragon  Paragon levels banked past 60
 * @param path     the Path walked now ("" before the first page)
 * @param echoes   the Echoes carried (ids)
 * @param offers   the Echoes this page offers (ids; empty when it can't be turned)
 * @param pages    every page turned over, oldest first
 */
public record LeafPage(int level, int peak, int leaves, boolean canTurn, int points, int paragon, String path, List<String> echoes,
                       List<String> offers, List<LeafBook.Page> pages) {
    public static final LeafPage EMPTY = new LeafPage(1, 1, 0, false, 0, 0, "", List.of(), List.of(), List.of());

    public LeafPage {
        if (path == null) path = "";
        echoes = echoes == null ? List.of() : List.copyOf(echoes);
        offers = offers == null ? List.of() : List.copyOf(offers);
        pages = pages == null ? List.of() : List.copyOf(pages);
    }

    /** Whether the tab shows at all. */
    public boolean any() {
        return leaves > 0 || peak >= Leaves.LEVEL;
    }
}
