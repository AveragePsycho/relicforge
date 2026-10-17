package com.jams.relicforge.core.archivist.beyond;

/**
 * The client's copy of the dark between's state (from {@code archivist.beyond.BeyondPacket}): which anchors are cut and
 * which knots are broken (the sky draws cut threads slack), and this player's share of the Font and how much of it they
 * may hold.
 */
public final class BeyondClient {
    private BeyondClient() {}

    private static volatile int cut;
    private static volatile int[] broken = new int[BeyondMap.ANCHORS];
    private static volatile double share, cap = BeyondRules.shareCap(0);

    public static void set(int cutMask, int[] brokenMasks, double s, double c) {
        cut = cutMask;
        broken = brokenMasks.length == BeyondMap.ANCHORS ? brokenMasks.clone() : new int[BeyondMap.ANCHORS];
        share = s;
        cap = c;
    }

    public static boolean cut(int anchor) {
        return (cut & (1 << anchor)) != 0;
    }

    public static int cutCount() {
        return Integer.bitCount(cut);
    }

    /** Knots still standing on an anchor. */
    public static int knotsLeft(int anchor) {
        return cut(anchor) ? 0 : BeyondRules.knotsLeft(broken[anchor]);
    }

    public static double share() {
        return share;
    }

    public static double cap() {
        return cap;
    }
}
