package com.jams.relicforge.core.horde;

/**
 * A crowd body's kept blows (crowd wounds): at most {@link #KEEP} HIT args (AgentEvents.hit), the same on the server
 * (sent with the seed to a player who first sees a wounded body) and on every client (from the HIT events), so a late
 * viewer, a hero and a mid-distance body all show the same wounds. Pure; works on a slice of a shared int array.
 */
public final class WoundRecord {
    private WoundRecord() {}

    /** Blows kept a body. */
    public static final int KEEP = 8;
    /**
     * A kept blow that later blows on the same spot merged into (bit 31 of the kept arg; never set on a HIT event): it
     * draws as a deeper wound.
     */
    public static final int DEEP = 1 << 31;
    static final int BROKEN = 1 << 30;
    /** A new blow this near (world px) a kept one of the same limb and kind merges into it. */
    public static final int MERGE_PX = 3;
    /** The newest this many kept blows are not evicted while an older one can be. */
    public static final int FRESH = 2;
    /** Decal kinds (WoundDecals draws them). */
    public static final int GASH = 0, PUNCTURE = 1, BULLET = 2, BURN = 3, BORE = 4, SHAFT = 5;

    private static final com.jams.relicforge.core.gore.WoundStyle[] STYLES = com.jams.relicforge.core.gore.WoundStyle.values();
    private static final com.jams.relicforge.core.gore.WoundFamily[] FAMILIES = com.jams.relicforge.core.gore.WoundFamily.values();

    /** The mark a blow leaves, by weapon style, then by wound family. */
    public static int kind(int arg) {
        int st = AgentEvents.hitStyle(arg), fa = AgentEvents.hitFamily(arg);
        if (st < STYLES.length) {
            switch (STYLES[st]) {
                case BULLET, PELLETS, RIVET, EXIT -> { return BULLET; }
                case ARROW, BOLT, LODGED -> { return SHAFT; }
                case BORE -> { return BORE; }
                case STAB, PUNCTURE, TRIDENT, SPIKE, BITE -> { return PUNCTURE; }
                default -> { }
            }
        }
        if (fa < FAMILIES.length) {
            switch (FAMILIES[fa]) {
                case BURN, SHOCK, FREEZE, CORRODE -> { return BURN; }
                case PIERCE -> { return PUNCTURE; }
                default -> { }
            }
        }
        return GASH;
    }

    /** How much a blow shows: Broken, then deepened, then a shaft or bore before a plain mark. */
    public static int weight(int arg) {
        int w = AgentEvents.hitBroken(arg) ? 4 : 0;
        if ((arg & DEEP) != 0) w += 1;
        int k = kind(arg);
        if (k == SHAFT || k == BORE) w += 2;
        return w;
    }

    /** The blow less what may change while it is kept (Broken, deep): what its look is rolled from. */
    public static int look(int arg) {
        return arg & ~(DEEP | BROKEN);
    }

    /** Squared distance (world px) between two blows' points. */
    static int dist2(int a, int b) {
        int dx = AgentEvents.hitX(a) - AgentEvents.hitX(b), dy = AgentEvents.hitY(a) - AgentEvents.hitY(b),
                dz = AgentEvents.hitZ(a) - AgentEvents.hitZ(b);
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Adds a blow to {@code a[off .. off + n)} (oldest first); returns the new count. The same on the server and every
     * client, so all keep the same blows:
     * <ul>
     * <li>a blow within {@link #MERGE_PX} of a kept one on the same limb and of the same kind (not a shaft: each arrow
     *     shows) merges into it: the kept one stays where it is, turns {@link #DEEP} and takes the new one's Broken;</li>
     * <li>else, with room, it is added;</li>
     * <li>full: the lightest kept blow goes, of the lightest the one nearest another kept one (the least seen loss),
     *     then the oldest; the newest {@link #FRESH} are spared while an older one can go. A new blow lighter than the
     *     one that would go is not kept.</li>
     * </ul>
     * A kept blow never changes its look (variant, turn, tilt come from {@link #look}), only grows deeper.
     */
    public static int push(int[] a, int off, int n, int arg) {
        arg &= ~DEEP;
        int kind = kind(arg);
        if (kind != SHAFT) {
            int limb = arg & 7, best = -1, bestD = MERGE_PX * MERGE_PX + 1;
            for (int k = 0; k < n; k++) {
                int x = a[off + k];
                if ((x & 7) != limb || kind(x) != kind) continue;
                int d = dist2(x, arg);
                if (d < bestD) { bestD = d; best = k; }
            }
            if (best >= 0) {
                a[off + best] |= DEEP | (arg & BROKEN);
                return n;
            }
        }
        if (n < KEEP) {
            a[off + n] = arg;
            return n + 1;
        }
        int pool = n - FRESH;
        int drop = -1, dw = Integer.MAX_VALUE, dd = Integer.MAX_VALUE;
        for (int k = 0; k < pool; k++) {
            int w = weight(a[off + k]);
            if (w > dw) continue;
            int near = Integer.MAX_VALUE;
            for (int j = 0; j < n; j++) if (j != k) near = Math.min(near, dist2(a[off + k], a[off + j]));
            if (w < dw || near < dd) { dw = w; dd = near; drop = k; }
        }
        if (drop < 0 || weight(arg) < dw) return n;
        System.arraycopy(a, off + drop + 1, a, off + drop, n - 1 - drop);
        a[off + n - 1] = arg;
        return n;
    }

    /** Broken mask bits (the limb bits of AgentEvents.LOST_*, arms and legs), from per-limb wear (100 = Broken). */
    public static int broken(byte[] wear, int off) {
        int m = 0;
        for (int k = 0; k < 4; k++) if ((wear[off + k] & 0xFF) >= 100) m |= 1 << k;
        return m;
    }
}
