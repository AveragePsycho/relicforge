package com.jams.relicforge.core.stats;

import java.util.Locale;

/**
 * A stat amount as it reads on a tooltip or the character sheet: shares and multipliers as
 * percentages ("+4%"), flat stats and core attributes as numbers ("+3").
 */
public final class StatFormat {
    private StatFormat() {}

    public static String amount(String stat, double v) {
        String sign = v >= 0 ? "+" : "";
        if (isAttribute(stat) || Stats.def(stat).kind() == Stats.Kind.FLAT) return sign + num(v);
        return sign + num(v * 100) + "%";
    }

    public static boolean isAttribute(String stat) {
        for (Attribute a : Attribute.values()) if (a.id().equals(stat)) return true;
        return false;
    }

    public static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-6 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.1f", v);
    }
}
