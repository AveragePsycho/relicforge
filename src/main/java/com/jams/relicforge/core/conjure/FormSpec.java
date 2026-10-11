package com.jams.relicforge.core.conjure;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.Scaling;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A form's settings (rf242): the optional {@code "settings"} block of a form's JSON, so a datapack form conjures
 * something rather than loading and handing you nothing. A new form is made like one of the built-in ones (its item,
 * model, way of being used and kind of delivery it needs) and then sets its own numbers and, for a weapon, its own
 * trick. Example, a long blade that cleaves:
 * <pre>
 * "settings": {
 *   "like": "katana",
 *   "trick": "cleave",
 *   "damage": 7,
 *   "speed": 1.1,
 *   "reach": {"base": 0.5, "per_tier": 0.1}
 * }
 * </pre>
 * A built-in form may carry settings too, to change its own numbers or trick. Numbers may grow with rarity
 * ({@code per_tier}, core.compose.Scaling), not level: a conjured weapon is the same in every hand.
 *
 * @param like    the built-in form it is made like ({@link #BUILT_IN}; "" for its own id, a built-in one)
 * @param trick   what a weapon's hits do beside landing the relic, one of {@link #TRICKS} ("" for its look's own)
 * @param numbers damage (attack damage at Common; each rarity adds 1 as for every weapon), speed (swings a second), reach (blocks more than an arm), share (of a full
 *                relic hit each hit, throw or trap lands), lifetime (seconds it lasts), charges (throws, traps or
 *                structures a cast)
 * @param unknown fields this block has that aren't settings (a typo), for the load log
 */
public record FormSpec(String like, String trick, Map<String, Object> numbers, List<String> unknown) {

    public static final FormSpec NONE = new FormSpec("", "", Map.of(), List.of());

    /** The built-in forms, by the delivery tag each needs (wielded, hurled, lobbed, placed, placeable, orbiting). */
    public static final Map<String, List<String>> BUILT_IN = builtIn();

    private static Map<String, List<String>> builtIn() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("wielded", List.of("blade", "greataxe", "hammer", "spear", "bow", "chakram", "shield", "gauntlet", "dagger", "greatsword",
                "katana", "rapier", "scythe", "mace", "halberd", "staff", "claws"));
        m.put("hurled", List.of("javelin", "harpoon"));
        m.put("lobbed", List.of("flask", "grenade"));
        m.put("placed", List.of("glyph", "mine", "totem", "snare"));
        m.put("placeable", List.of("pillar", "barricade", "bridge", "dome"));
        m.put("orbiting", List.of("blades", "spears", "boulders", "shards"));
        return java.util.Collections.unmodifiableMap(m);
    }

    /** A weapon's tricks, each the one a built-in weapon has; "none" for plain hits. */
    public static final Map<String, String> TRICKS = tricks();

    private static Map<String, String> tricks() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("flurry", "blade");
        m.put("cleave", "greataxe");
        m.put("shockwave", "hammer");
        m.put("combo", "gauntlet");
        m.put("backstab", "dagger");
        m.put("rift", "greatsword");
        m.put("draw_cut", "katana");
        m.put("thrust", "rapier");
        m.put("reap", "scythe");
        m.put("crush", "mace");
        m.put("brace", "halberd");
        m.put("none", "");
        return java.util.Collections.unmodifiableMap(m);
    }

    /** Weapons whose right-click is their own (a bow's draw, a shield's guard...): they take no trick. */
    public static final List<String> NO_TRICK = List.of("bow", "chakram");
    public static final List<String> NUMBERS = List.of("damage", "speed", "reach", "share", "lifetime", "charges");
    public static final List<String> FIELDS = List.of("like", "trick", "damage", "speed", "reach", "share", "lifetime", "charges");
    public static final List<String> WEAPON_NUMBERS = List.of("damage", "speed", "reach");

    public FormSpec {
        like = like == null ? "" : like;
        trick = trick == null ? "" : trick;
        numbers = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(numbers == null ? Map.of() : numbers));
        unknown = List.copyOf(unknown == null ? List.of() : unknown);
    }

    /** A form made like {@code like} with {@code trick} and these numbers as name-value pairs (plain or growing). */
    public static FormSpec of(String like, String trick, Object... numbers) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < numbers.length; i += 2) m.put((String) numbers[i], numbers[i + 1]);
        return new FormSpec(like, trick, m, List.of());
    }

    public boolean isEmpty() {
        return equals(NONE);
    }

    public boolean has(String number) {
        return numbers.containsKey(number);
    }

    /** A number at {@code tier}, or {@code fallback} when it isn't set. */
    public double num(String number, int tier, double fallback) {
        Object v = numbers.get(number);
        if (v instanceof Number n) return n.doubleValue();
        if (Scaling.scaled(v)) return Scaling.value((Map<?, ?>) v, new Scaling.Scale(tier, 1));
        return fallback;
    }

    // --- resolving --------------------------------------------------------------------------

    /** The settings of the form {@code form}, or NONE. */
    public static FormSpec of(AxisPool pool, String form) {
        if (pool == null || form.isEmpty()) return NONE;
        return pool.get(AxisType.FORM, form).map(AxisEntry::conjure).orElse(NONE);
    }

    /** The built-in form {@code form} looks and works like: what its settings are made like, else itself. */
    public static String look(AxisPool pool, String form) {
        String like = of(pool, form).like();
        return like.isEmpty() ? form : like;
    }

    /** A built-in weapon's own trick ("none" for one without). */
    public static String trickOf(String builtIn) {
        for (Map.Entry<String, String> e : TRICKS.entrySet()) if (e.getValue().equals(builtIn) && !builtIn.isEmpty()) return e.getKey();
        return "none";
    }

    /** The trick {@code form}'s weapon has: its settings', else its look's own. */
    public static String trick(AxisPool pool, String form) {
        String t = of(pool, form).trick();
        return t.isEmpty() ? trickOf(look(pool, form)) : t;
    }

    /** Whether {@code form} isn't simply a built-in form as it comes: made like another, or with its own trick. */
    public static boolean own(AxisPool pool, String form) {
        return !look(pool, form).equals(form) || !trick(pool, form).equals(trickOf(form));
    }

    /** The delivery tag a built-in form needs, or "". */
    public static String kindOf(String builtIn) {
        for (Map.Entry<String, List<String>> e : BUILT_IN.entrySet()) if (e.getValue().contains(builtIn)) return e.getKey();
        return "";
    }

    // --- JSON -------------------------------------------------------------------------------

    public static FormSpec read(Object v) {
        if (!(v instanceof Map<?, ?> m)) return NONE;
        List<String> unknown = new ArrayList<>();
        Map<String, Object> numbers = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!FIELDS.contains(k)) unknown.add(k);
            else if (NUMBERS.contains(k)) numbers.put(k, e.getValue());
        }
        return new FormSpec(m.get("like") instanceof String s ? s.toLowerCase(Locale.ROOT) : "",
                m.get("trick") instanceof String t ? t.toLowerCase(Locale.ROOT) : "", numbers, unknown);
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!like.isEmpty()) j.put("like", like);
        if (!trick.isEmpty()) j.put("trick", trick);
        for (String k : NUMBERS) if (numbers.containsKey(k)) j.put(k, numbers.get(k));
        return j;
    }

    /** Why the form {@code e}'s settings can't be used, or null. A form the mod doesn't know must have them. */
    public static String problem(AxisEntry e) {
        FormSpec s = e.conjure();
        boolean builtIn = !kindOf(e.id()).isEmpty();
        if (s.isEmpty()) {
            return builtIn ? null : "a form the mod doesn't know by id needs a \"settings\" block with \"like\": the built-in form it's made like "
                    + BUILT_IN.values();
        }
        if (!s.unknown().isEmpty()) return "unknown form \"settings\" field(s) " + s.unknown() + " (fields: " + FIELDS + ")";
        // rf246: a built-in form keeps its own item and look, so "like" on one would be explained but never seen.
        if (builtIn && !s.like().isEmpty() && !s.like().equals(e.id())) {
            return "a built-in form keeps its own look; leave out \"like\", or give the new form an id of its own";
        }
        String look = s.like().isEmpty() ? e.id() : s.like();
        String kind = kindOf(look);
        if (kind.isEmpty()) {
            return s.like().isEmpty() ? "a new form needs \"like\": one of " + BUILT_IN.values() : "\"like\" \"" + s.like()
                    + "\" isn't a built-in form (one of " + BUILT_IN.values() + ")";
        }
        if (!e.requiresAny().contains(kind)) return "a form made like a " + look + " needs a " + kind + " delivery: \"requires_any\": [\"" + kind + "\"]";
        if (!s.trick().isEmpty()) {
            if (!TRICKS.containsKey(s.trick())) return "unknown \"trick\" \"" + s.trick() + "\" (one of " + TRICKS.keySet() + ")";
            if (!kind.equals("wielded") || NO_TRICK.contains(look)) return "only a melee weapon has a \"trick\" (a " + look + " doesn't)";
        }
        if (kind.equals("orbiting") && !s.numbers().isEmpty()) return "a form made like an orbit takes \"like\" alone";
        for (Map.Entry<String, Object> n : s.numbers().entrySet()) {
            String k = n.getKey();
            if (WEAPON_NUMBERS.contains(k) && !kind.equals("wielded")) return "\"" + k + "\" is for weapons (a " + look + " isn't one)";
            if (k.equals("charges") && kind.equals("wielded")) return "a weapon has no \"charges\" (it never runs out of hits)";
            Object v = n.getValue();
            if (Scaling.scaled(v)) {
                Map<?, ?> m = (Map<?, ?>) v;
                for (Object f : m.keySet()) {
                    if (!Scaling.FIELDS.contains(String.valueOf(f))) return "unknown field \"" + f + "\" in \"" + k + "\"";
                    if (!(m.get(f) instanceof Number)) return "\"" + k + "." + f + "\" needs a number";
                }
                if (m.containsKey("per_level")) return "a form's \"" + k + "\" grows with rarity (per_tier), not level";
            } else if (!(v instanceof Number)) {
                return "\"" + k + "\" is a number or {\"base\": n, \"per_tier\": n}";
            }
            for (int tier = 0; tier <= Scaling.MAX_TIER; tier++) {
                String p = range(k, s.num(k, tier, 0));
                if (p != null) return Scaling.scaled(v) ? p + " (at tier " + tier + ")" : p;
            }
        }
        return null;
    }

    private static String range(String k, double v) {
        return switch (k) {
            case "damage" -> v < 0 || v > 20 ? "a form's damage is 0 to 20" : null;
            case "speed" -> v < 0.5 || v > 4 ? "a form's speed is 0.5 to 4 swings a second" : null;
            case "reach" -> v < 0 || v > 3 ? "a form's reach is 0 to 3 blocks" : null;
            case "share" -> v < 0.1 || v > 2 ? "a form's share is 0.1 to 2 of a hit" : null;
            case "lifetime" -> v < 5 || v > 120 ? "a form's lifetime is 5 to 120 seconds" : null;
            case "charges" -> v < 1 || v > 8 ? "a form's charges is 1 to 8" : null;
            default -> null;
        };
    }
}
