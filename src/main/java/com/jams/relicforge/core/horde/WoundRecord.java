package com.jams.relicforge.core.horde;

/**
 * A crowd body's kept blows (crowd wounds): at most {@link #KEEP} HIT args (AgentEvents.hit), the same on the server
 * (sent with the seed to a player who first sees a wounded body) and on every client (from the HIT events), so a late
 * viewer, a hero and a mid-distance body all show the same wounds. Pure; works on a slice of a shared int array.
 */
public final class WoundRecord {
    private WoundRecord() {}

    public static final int KEEP = 4;

    /** How much a blow shows: one that Broke a limb, then by style (a shaft or bore before a plain hit). */
    public static int weight(int arg) {
        int w = AgentEvents.hitBroken(arg) ? 4 : 0;
        int style = AgentEvents.hitStyle(arg);
        if (style == com.jams.relicforge.core.gore.WoundStyle.ARROW.ordinal() || style == com.jams.relicforge.core.gore.WoundStyle.BOLT.ordinal()
                || style == com.jams.relicforge.core.gore.WoundStyle.BORE.ordinal()) w += 2;
        return w;
    }

    /**
     * Adds a blow to {@code a[off .. off + n)}; returns the new count. Full: the lightest kept blow goes (the oldest of
     * equals), unless the new one is lighter still.
     */
    public static int push(int[] a, int off, int n, int arg) {
        if (n < KEEP) {
            a[off + n] = arg;
            return n + 1;
        }
        int drop = -1, dw = Integer.MAX_VALUE;
        for (int k = 0; k < KEEP; k++) {
            int w = weight(a[off + k]);
            if (w < dw) { dw = w; drop = k; }
        }
        if (weight(arg) < dw) return n;
        System.arraycopy(a, off + drop + 1, a, off + drop, KEEP - 1 - drop);
        a[off + KEEP - 1] = arg;
        return n;
    }

    /** Broken mask bits (the limb bits of AgentEvents.LOST_*, arms and legs), from per-limb wear (100 = Broken). */
    public static int broken(byte[] wear, int off) {
        int m = 0;
        for (int k = 0; k < 4; k++) if ((wear[off + k] & 0xFF) >= 100) m |= 1 << k;
        return m;
    }
}
