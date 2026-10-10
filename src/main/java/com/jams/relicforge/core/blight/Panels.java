package com.jams.relicforge.core.blight;

/**
 * Connected panels (rf205): where a block sits in a panel along one line of a face. Like blocks next to each other
 * join, but only within a fixed grid {@code size} blocks wide, so a long run breaks into panels and every panel has
 * its frame. Used by the client's TiledModel for plating.
 */
public final class Panels {
    private Panels() {}

    public static final int ALONE = 0, FIRST = 1, MIDDLE = 2, LAST = 3;

    /**
     * The place of the block at coordinate {@code a} along a line: {@link #ALONE}, {@link #FIRST} (it joins the one
     * ahead only), {@link #MIDDLE} or {@link #LAST}. {@code ahead} and {@code behind} say whether the neighbours at
     * a + 1 and a - 1 are the same block.
     */
    public static int place(int a, boolean ahead, boolean behind, int size) {
        boolean joinAhead = ahead && Math.floorDiv(a + 1, size) == Math.floorDiv(a, size);
        boolean joinBehind = behind && Math.floorDiv(a - 1, size) == Math.floorDiv(a, size);
        return joinAhead ? (joinBehind ? MIDDLE : FIRST) : (joinBehind ? LAST : ALONE);
    }
}
