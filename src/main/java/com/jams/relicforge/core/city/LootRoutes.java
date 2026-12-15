package com.jams.relicforge.core.city;

import java.util.Map;

/**
 * Which of our loot tables a city container's table also rolls (brief C, "loot hook"). Routes come from the loot
 * modifier's JSON: an exact table id, or a pattern ending in {@code *} whose matched rest replaces the {@code *} of the
 * target ({@code groundzero:chests/*} to {@code relicforge:chests/city/*} sends {@code groundzero:chests/hospital} to
 * {@code relicforge:chests/city/hospital}). An exact route wins over a pattern; a longer pattern over a shorter one.
 */
public final class LootRoutes {
    private LootRoutes() {}

    /** The table {@code table} also rolls, or null. */
    public static String route(Map<String, String> routes, String table) {
        String exact = routes.get(table);
        if (exact != null) return exact;
        String best = null;
        int bestLen = -1;
        for (Map.Entry<String, String> e : routes.entrySet()) {
            String k = e.getKey();
            if (!k.endsWith("*")) continue;
            String prefix = k.substring(0, k.length() - 1);
            if (!table.startsWith(prefix) || prefix.length() <= bestLen) continue;
            String rest = table.substring(prefix.length());
            String v = e.getValue();
            best = v.endsWith("*") ? v.substring(0, v.length() - 1) + rest : v;
            bestLen = prefix.length();
        }
        return best;
    }
}
