package com.jams.relicforge.core.resource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a resource is (rf238): the {@code "resource"} block of an entry in the {@code resource} folder, beside Mana and
 * Stamina (which stay built in, paid by every relic's cost). A resource fills from what its bearer does, spends on
 * relics that ask for it, and shows on the HUD while an equipped relic uses it. Example, heat:
 * <pre>
 * "resource": {
 *   "name": "Heat",
 *   "color": "#FF8A2B",
 *   "max": 100,
 *   "regen": -12,
 *   "delay": 1.5,
 *   "overheat": 4
 * }
 * </pre>
 *
 * @param name     its name in a sentence and on the HUD ("" for its id, capitalised)
 * @param color    its colour as 0xRRGGBB (-1 for a plain grey)
 * @param max      the most it holds, 1 to {@link ResourceRules#MAX_MAX}
 * @param start    what it holds the first time it's used (and after a death that doesn't keep it)
 * @param regen    what it gains each second by itself; below 0 it fades instead
 * @param delay    seconds after it last went up or down before regen (or fading) starts
 * @param gains    what it gains from its bearer's doings, by {@link ResourceRules#EVENTS}: "hit" (hurting a creature),
 *                 "kill", "struck" (being hurt), "cast" (casting any relic)
 * @param overheat seconds it locks for on reaching its most (0: it never does): the relics that use it can't be
 *                 cast and it vents back to nothing
 * @param keep     whether it survives its bearer's death
 * @param perRelic whether each relic that uses it has its own (charges), rather than one shared by them all
 * @param unknown  fields this block has that aren't resource fields (a typo), for the load log
 */
public record ResourceSpec(String name, int color, double max, double start, double regen, double delay, Map<String, Double> gains,
                           double overheat, boolean keep, boolean perRelic, List<String> unknown) {

    public static final ResourceSpec NONE = new ResourceSpec("", -1, 0, 0, 0, 0, Map.of(), 0, false, false, List.of());

    /** The fields a resource block may have. */
    public static final List<String> FIELDS = List.of("name", "color", "max", "start", "regen", "delay", "gain", "overheat", "keep", "per_relic");

    public ResourceSpec {
        name = name == null ? "" : name;
        gains = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(gains == null ? Map.of() : gains));
        unknown = List.copyOf(unknown == null ? List.of() : unknown);
    }

    public boolean isEmpty() {
        return equals(NONE);
    }

    /** What it gains on {@code event} (0 for nothing). */
    public double gain(String event) {
        return gains.getOrDefault(event, 0.0);
    }

    /** The lang key of {@code id}'s name ("relicforge.resource.rage"), which wins over the entry's own name (rf253). */
    public static String langKey(String id) {
        return "relicforge.resource." + id.replace(':', '.');
    }

    /** Its name, or {@code id} capitalised when it has none. */
    public String displayName(String id) {
        if (!name.isEmpty()) return name;
        String bare = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return bare.isEmpty() ? bare : Character.toUpperCase(bare.charAt(0)) + bare.substring(1);
    }

    /** Whether it shows as pips (a handful of whole charges) rather than a bar. */
    public boolean pips() {
        return max <= ResourceRules.MAX_PIPS && max == Math.rint(max);
    }

    // --- JSON -------------------------------------------------------------------------------

    /** Reads a {@code "resource"} block (anything that isn't an object reads as {@link #NONE}). */
    public static ResourceSpec read(Object v) {
        if (!(v instanceof Map<?, ?> m)) return NONE;
        List<String> unknown = new ArrayList<>();
        for (Object k : m.keySet()) if (!FIELDS.contains(String.valueOf(k))) unknown.add(String.valueOf(k));
        Map<String, Double> gains = new LinkedHashMap<>();
        if (m.get("gain") instanceof Map<?, ?> g) {
            for (Map.Entry<?, ?> e : g.entrySet()) {
                String event = String.valueOf(e.getKey());
                if (!ResourceRules.EVENTS.contains(event)) unknown.add("gain." + event);
                else if (e.getValue() instanceof Number n) gains.put(event, n.doubleValue());
                else unknown.add("gain." + event + " (a number)");
            }
        }
        Object c = m.get("color");
        int color = c == null ? -1 : parseColor(String.valueOf(c));
        if (c != null && color < 0) unknown.add("color \"" + c + "\" (colours are written #RRGGBB)");
        double max = num(m, "max", 100);
        return new ResourceSpec(m.get("name") instanceof String s ? s : "", color, max, num(m, "start", 0), num(m, "regen", 0),
                num(m, "delay", 0), gains, num(m, "overheat", 0), Boolean.TRUE.equals(m.get("keep")),
                Boolean.TRUE.equals(m.get("per_relic")), unknown);
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!name.isEmpty()) j.put("name", name);
        if (color >= 0) j.put("color", String.format(Locale.ROOT, "#%06X", color));
        j.put("max", n(max));
        if (start != 0) j.put("start", n(start));
        if (regen != 0) j.put("regen", n(regen));
        if (delay != 0) j.put("delay", n(delay));
        if (!gains.isEmpty()) {
            Map<String, Object> g = new LinkedHashMap<>();
            for (String event : ResourceRules.EVENT_ORDER) if (gains.containsKey(event)) g.put(event, n(gains.get(event)));
            j.put("gain", g);
        }
        if (overheat != 0) j.put("overheat", n(overheat));
        if (keep) j.put("keep", true);
        if (perRelic) j.put("per_relic", true);
        return j;
    }

    /** A whole number written as one (100, not 100.0). */
    private static Object n(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9 ? (Object) (int) v : (Object) v;
    }

    private static double num(Map<?, ?> m, String k, double fallback) {
        return m.get(k) instanceof Number n ? n.doubleValue() : fallback;
    }

    /** "#RRGGBB" (or "RRGGBB", "0xRRGGBB") as 0xRRGGBB; -1 if it isn't one. */
    static int parseColor(String s) {
        String hex = s.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        else if (hex.startsWith("0x") || hex.startsWith("0X")) hex = hex.substring(2);
        if (hex.length() != 6) return -1;
        try {
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
