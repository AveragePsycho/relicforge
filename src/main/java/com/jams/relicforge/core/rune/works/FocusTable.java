package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How a focus relic's element bends the module it sits in (Runeworks), from data packs. Pure.
 * <pre>
 * relicforge/works_focus/&lt;element&gt;.json   { "crush": {"yield": 0.25}, "kiln": {"fuel": 1.25}, "cauldron": {"heat": true} }
 * </pre>
 * A module's entry may set any of {@link Bend}'s fields; what it leaves out stays plain. An element with no file, or a
 * module its file leaves out, works the plain operation. {@code "disabled": true} removes an element's file.
 */
public final class FocusTable {
    public static final String FOLDER = "works_focus/";

    /**
     * One element's bend on one module.
     *
     * @param speed     its pace times this
     * @param mana      its Mana per item times this
     * @param yield     added to each ore yield it gives (grit, washed grit, dust, purified dust per item)
     * @param byproduct a Wash Basin's slurry chance and a Sifter's byproduct chances times this
     * @param fuel      a Kiln's Mana from fuel times this
     * @param heat      it heats itself (a Cauldron or Still needs nothing hot under it)
     * @param presmelt  a Crushing Wheel's grit comes out already smelted (no yield past one)
     * @param doubled   data recipe outputs from it come out twice over (a necrotic wheel's bone meal)
     */
    public record Bend(double speed, double mana, double yield, double byproduct, double fuel, boolean heat, boolean presmelt,
                       boolean doubled) {
        public static final Bend PLAIN = new Bend(1, 1, 0, 1, 1, false, false, false);

        public boolean plain() {
            return equals(PLAIN);
        }
    }

    private final Map<String, Map<String, Bend>> bends = new LinkedHashMap<>();

    public static final FocusTable EMPTY = new FocusTable();

    /** How {@code element} bends {@code kind}: plain when either is unknown. */
    public Bend bend(String element, ModuleKind kind) {
        if (element == null || kind == null) return Bend.PLAIN;
        Map<String, Bend> m = bends.get(element);
        return m == null ? Bend.PLAIN : m.getOrDefault(kind.id, Bend.PLAIN);
    }

    /** The modules an element bends, in file order. */
    public Map<String, Bend> of(String element) {
        Map<String, Bend> m = bends.get(element);
        return m == null ? Map.of() : java.util.Collections.unmodifiableMap(m);
    }

    public int size() {
        return bends.size();
    }

    public record Result(FocusTable table, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        FocusTable t = new FocusTable();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String element = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (element.contains("/")) continue;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                t.bends.remove(element);
                if (Boolean.TRUE.equals(m.get("disabled"))) continue;
                Map<String, Bend> per = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : m.entrySet()) {
                    ModuleKind kind = ModuleKind.byId(e.getKey());
                    if (kind == null) throw new IllegalArgumentException("no module " + e.getKey());
                    if (!(e.getValue() instanceof Map<?, ?> b)) throw new IllegalArgumentException(e.getKey() + " must be an object");
                    per.put(kind.id, bend(b));
                }
                t.bends.put(element, per);
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return new Result(t, errors);
    }

    private static Bend bend(Map<?, ?> b) {
        for (Object k : b.keySet()) {
            if (!List.of("speed", "mana", "yield", "byproduct", "fuel", "heat", "presmelt", "doubled").contains(String.valueOf(k))) {
                throw new IllegalArgumentException("unknown bend " + k);
            }
        }
        double speed = num(b, "speed", 1), mana = num(b, "mana", 1), yield = num(b, "yield", 0), byproduct = num(b, "byproduct", 1),
                fuel = num(b, "fuel", 1);
        if (speed <= 0 || speed > 4 || mana < 0 || mana > 4 || yield < -1 || yield > 1 || byproduct < 0 || byproduct > 4 || fuel <= 0 || fuel > 4) {
            throw new IllegalArgumentException("a bend is out of range");
        }
        return new Bend(speed, mana, yield, byproduct, fuel, Boolean.TRUE.equals(b.get("heat")), Boolean.TRUE.equals(b.get("presmelt")),
                Boolean.TRUE.equals(b.get("doubled")));
    }

    private static double num(Map<?, ?> b, String key, double fallback) {
        return b.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }
}
