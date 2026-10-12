package com.jams.relicforge.core.blight.annex;

/**
 * The Annex's house rules (part 5, project file blight/blight-annex-design.md sections 4, 5.2, 5.3 and 7; step 2):
 * haul, death caches, the Recall Flare, what the Annex takes of what you build, and the Ward Lantern.
 */
public final class AnnexRules {
    private AnnexRules() {}

    /** How long a dead player's cache holds their region open (three days), so the party can fetch it. */
    public static final int CACHE_TICKS = 3 * 24000;
    /** A Ward Lantern's bubble: how far it reaches and how long it burns. */
    public static final int LANTERN_RADIUS = 12, LANTERN_TICKS = 2 * 60 * 20;
    /** After a Lantern burns out, how long before the region lets another be lit (no endless shelter). */
    public static final int LANTERN_REST = 3 * 60 * 20;
    /**
     * How long a block you placed stands before the Annex takes it. The design takes once Attention passes 25 (step 3);
     * until Attention exists this stands in for it.
     */
    public static final int TAKE_AFTER = 2 * 60 * 20;
    /** The most placed blocks a region takes per second, and the most it remembers. */
    public static final int TAKES_PER_SECOND = 6, PLACED_CAP = 4096;
    /** A Recall Flare's channel. */
    public static final int RECALL_TICKS = 10 * 20;
    /** How far the flare's call carries: every creature this near comes for you. */
    public static final double RECALL_CALL = 160;

    /** Whether an offset from a lit Lantern lies in its bubble. */
    public static boolean inBubble(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz <= (double) LANTERN_RADIUS * LANTERN_RADIUS;
    }

    /** Whether a block placed at {@code placedAt} is the Annex's to take at {@code now}. */
    public static boolean taken(long placedAt, long now) {
        return now - placedAt >= TAKE_AFTER;
    }

    /** Whether a new Lantern may be lit, the last having burned until {@code lastUntil} (0 for never). */
    public static boolean canLight(long lastUntil, long now) {
        return lastUntil == 0 || now >= lastUntil + LANTERN_REST;
    }

    /** Whether a cache (or a Lantern) lit until {@code until} has run out at {@code now}. */
    public static boolean spent(long until, long now) {
        return now >= until;
    }
}
