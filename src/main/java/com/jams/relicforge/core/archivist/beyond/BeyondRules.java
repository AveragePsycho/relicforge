package com.jams.relicforge.core.archivist.beyond;

/**
 * The numbers of the dark between (Act 2, blight/archivist-finale-design.md sections 4 and 5, W1 + W3): cutting the
 * anchors, the thread-tenders that mend them, and the Font's share.
 */
public final class BeyondRules {
    private BeyondRules() {}

    // ---- the Font's share (W3) ------------------------------------------------------------------------------------

    /**
     * How much of the Font's share a player can hold, 0 to 1, with {@code cut} anchors cut: a quarter for finding it,
     * the rest earned anchor by anchor (design 5: "a charge that fills from cutting anchors and winning set pieces";
     * Act 3's set pieces add their own on top).
     */
    public static double shareCap(int cut) {
        int c = Math.max(0, Math.min(BeyondMap.ANCHORS, cut));
        return 0.25 + 0.75 * c / BeyondMap.ANCHORS;
    }

    /** Share drawn per second standing in the well: a whole share in 20 seconds. */
    public static final double SHARE_PER_SECOND = 0.05;

    /** What standing in the well for {@code seconds} does to a share of {@code now}, with {@code cut} anchors cut. */
    public static double draw(double now, double seconds, int cut) {
        double cap = shareCap(cut);
        if (now >= cap) return now;
        return Math.min(cap, now + SHARE_PER_SECOND * seconds);
    }

    // ---- anchors and knots (W1) -------------------------------------------------------------------------------------

    /** A knot's hardness to mine (obsidian is 50; it takes a good pick and some nerve). */
    public static final float KNOT_HARDNESS = 22f;
    /** When a knot breaks the anchor lashes: everyone this close is thrown back this hard. */
    public static final double LASH_RANGE = 10, LASH_PUSH = 1.4;
    /** And the lash hurts this much. */
    public static final float LASH_DAMAGE = 6f;

    /** Knots left on an anchor with these broken (a bit each). */
    public static int knotsLeft(int brokenMask) {
        return BeyondMap.KNOTS - Integer.bitCount(brokenMask & ((1 << BeyondMap.KNOTS) - 1));
    }

    // ---- thread-tenders ---------------------------------------------------------------------------------------------

    /** Tenders keep to anchors with a player this close, at most this many to an anchor, one more every this long. */
    public static final int TENDER_WAKE = 96, TENDERS_PER_ANCHOR = 3, TENDER_EVERY = 400;
    /** More of them while knots are broken: one more for each. */
    public static int tenderCap(int brokenKnots) {
        return TENDERS_PER_ANCHOR + Math.max(0, brokenKnots);
    }

    /** A tender mends a broken knot after working at it this long (ticks); a hit sets it back by this much. */
    public static final int MEND_TICKS = 160, MEND_SETBACK = 60;
    /** How far a tender goes for a player off its thread, and how close it holds when it means to strike. */
    public static final double TENDER_HUNT = 14, TENDER_STRIKE = 2.2;
    /** Its strike: damage, and the shove off the thread (most of the danger is the fall). */
    public static final float TENDER_DAMAGE = 4f;
    public static final double TENDER_SHOVE = 0.9;
    /** Its speed along a thread and through the air (blocks a tick). */
    public static final double TENDER_CRAWL = 0.22, TENDER_LEAP = 0.32;

    /**
     * Where a tender wants to be along a thread of {@code length} blocks, going from {@code at} toward {@code goal}
     * (both in blocks along it) at {@code speed} blocks a tick. Pure so the pacing is tested.
     */
    public static double crawl(double at, double goal, double speed) {
        double d = goal - at;
        if (Math.abs(d) <= speed) return goal;
        return at + Math.signum(d) * speed;
    }
}
