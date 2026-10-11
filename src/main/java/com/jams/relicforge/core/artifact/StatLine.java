package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One stat an artifact grants, as a range: {@code {"stat": "might", "min": 2, "max": 4}}. The
 * stat is a core attribute (might, finesse...) or a derived stat (crit_chance, fire_power...);
 * "{element}" in it stands for the artifact's element. Where in the range a piece lands is rolled
 * once and kept, then scaled by rarity and quality, so a datapack that retunes the range
 * retunes every piece already made.
 */
public record StatLine(String stat, double min, double max) {
    public static StatLine of(String stat, double min, double max) {
        return new StatLine(stat, min, max);
    }

    public static StatLine fixed(String stat, double value) {
        return new StatLine(stat, value, value);
    }

    /**
     * The stat with "{element}" filled in. A datapack element has no stats of its own (attributes are registered at
     * start-up), so it fills in its like's, which feed it as kin (core.element.ElementBook.kin).
     */
    public String resolve(String element) {
        return stat.replace("{element}", element.isEmpty() ? "force" : com.jams.relicforge.core.element.ElementBook.base(element));
    }

    public boolean elemental() {
        return stat.contains("{element}");
    }

    /** The value at {@code roll} (0..1) after {@code scale}, rounded the way the stat reads. */
    public double value(double roll, double scale) {
        double v = (min + (max - min) * Math.max(0, Math.min(1, roll))) * scale;
        return round(stat, v);
    }

    /** Attributes and flat stats in tenths (whole numbers for attributes); shares to a tenth of a percent. */
    public static double round(String stat, double v) {
        if (isAttribute(stat)) return Math.max(v > 0 ? 1 : 0, Math.round(v));
        if (Stats.def(stat).kind() == Stats.Kind.FLAT) return Math.round(v * 10) / 10.0;
        return Math.round(v * 1000) / 1000.0;
    }

    public static boolean isAttribute(String stat) {
        for (Attribute a : Attribute.values()) if (a.id().equals(stat)) return true;
        return false;
    }

    public static List<StatLine> readAll(Object v) {
        List<StatLine> out = new ArrayList<>();
        if (!(v instanceof List<?> l)) return out;
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> m) || !(m.get("stat") instanceof String s)) continue;
            double min = m.get("min") instanceof Number n ? n.doubleValue() : m.get("value") instanceof Number n2 ? n2.doubleValue() : 0;
            double max = m.get("max") instanceof Number n ? n.doubleValue() : min;
            out.add(new StatLine(s, min, max));
        }
        return out;
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("stat", stat);
        if (min == max) j.put("value", min);
        else {
            j.put("min", min);
            j.put("max", max);
        }
        return j;
    }

    public static List<Object> writeAll(List<StatLine> lines) {
        List<Object> out = new ArrayList<>();
        for (StatLine l : lines) out.add(l.write());
        return out;
    }
}
