package com.jams.relicforge.client;

import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;

/**
 * The client's copy of its Assimilation: XP and spent points from the server. Common classes only,
 * so packet handlers can reference it on a dedicated server.
 */
public final class ClientStats {
    private ClientStats() {}

    public static long xp;
    private static final int[] SPENT = new int[Attribute.values().length];

    /** New Leaf: pages turned, and the Path walked ("" before the first page). */
    public static int leaves;
    public static String path = "";

    /** New Leaf: the Echoes carried, one bit per Echo ordinal. */
    public static int echoes;

    public static boolean has(com.jams.relicforge.core.leaf.Echo e) {
        return (echoes & (1 << e.ordinal())) != 0;
    }

    public static void apply(long xp, int[] spent) {
        apply(xp, spent, leaves, path, echoes);
    }

    public static void apply(long xp, int[] spent, int leaves, String path, int echoes) {
        ClientStats.echoes = echoes;
        ClientStats.xp = xp;
        System.arraycopy(spent, 0, SPENT, 0, Math.min(spent.length, SPENT.length));
        ClientStats.leaves = leaves;
        ClientStats.path = path == null ? "" : path;
    }

    public static int level() {
        return Assimilation.levelFor(xp);
    }

    public static int spent(Attribute a) {
        return SPENT[a.ordinal()];
    }

    public static int unspent() {
        int n = 0;
        for (int s : SPENT) n += s;
        return Math.max(0, Assimilation.pointsAt(level()) - n);
    }
}
