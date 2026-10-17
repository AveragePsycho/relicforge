package com.jams.relicforge.core.archivist.beyond;

import com.jams.relicforge.core.archivist.ArchivistClient;

/**
 * The client's copy of the dark between's state (from {@code archivist.beyond.BeyondPacket}): which knots are broken,
 * and this player's share of the Font and how much of it they may hold. Which anchors are cut comes with the rest of
 * the finale's state ({@link ArchivistClient#anchorCut}); the sky draws cut threads slack.
 */
public final class BeyondClient {
    private BeyondClient() {}

    private static volatile int[] broken = new int[BeyondMap.ANCHORS];
    private static volatile double share, cap = BeyondRules.shareCap(0);

    public static void set(int[] brokenMasks, double s, double c) {
        broken = brokenMasks.length == BeyondMap.ANCHORS ? brokenMasks.clone() : new int[BeyondMap.ANCHORS];
        share = s;
        cap = c;
    }

    public static boolean cut(int anchor) {
        return ArchivistClient.anchorCut(anchor);
    }

    public static int cutCount() {
        return Integer.bitCount(ArchivistClient.anchorsCutMask());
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
