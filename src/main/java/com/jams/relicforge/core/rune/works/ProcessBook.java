package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What the modules do to items, from data packs (Runeworks). Pure: the Minecraft side hands over the files and
 * matches inputs (an item id, or "#" and a tag) against stacks.
 * <pre>
 * relicforge/process/&lt;operation&gt;/&lt;id&gt;.json   { "input": "minecraft:cobblestone", "count": 1,
 *                                                    "outputs": [{"item": "minecraft:gravel", "count": 1, "chance": 1}] }
 *     operations: crush, wash, sift, mill, press, chill ("count" is how many of the input one working takes), and
 *     &lt;module&gt;_rich for any module's Deed III
 * relicforge/byproduct/&lt;id&gt;.json   { "source": "minecraft:iron_ingot", "outputs": [...] }   a slurry's, at the Sifter
 *                                  ("source": "*" for any slurry without its own)
 * relicforge/burn/&lt;id&gt;.json        { "input": "#relicforge:shards/common", "mana": 20 }     Kiln fuel that makes Mana
 * </pre>
 * Ores need no entry: anything a furnace smelts that's a raw ore crushes to grit by the generic rule (the Minecraft
 * side), and grit washes and smelts by it. An entry with {@code "disabled": true} removes the one of that id.
 */
public final class ProcessBook {
    public static final String PROCESS = "process/", BYPRODUCT = "byproduct/", BURN = "burn/";
    /** The operations recipes can be written for. */
    public static final List<String> OPERATIONS = List.of("crush", "wash", "sift", "mill", "press", "chill");

    /**
     * A module's Deed III recipes (design automation/writ-language, "Condensed Mana"): operation "&lt;module&gt;_rich", worked
     * only with a flask pressed Rich.
     */
    public static boolean rich(String op) {
        if (!op.endsWith("_rich")) return false;
        ModuleKind k = ModuleKind.byId(op.substring(0, op.length() - 5));
        return k != null && !k.grand();
    }

    /** @param count how many of the input one working takes (a Press's nine; 1 elsewhere) */
    public record Recipe(String id, String input, int count, List<WorksRules.Output> outputs) {}

    public record Fuel(String id, String input, double mana) {}

    private final Map<String, Map<String, Recipe>> recipes = new LinkedHashMap<>();
    private final Map<String, List<WorksRules.Output>> byproducts = new LinkedHashMap<>();
    private final Map<String, Fuel> fuels = new LinkedHashMap<>();

    public static final ProcessBook EMPTY = new ProcessBook();

    /** The first recipe of {@code operation} whose input {@code matches}, or null. */
    public Recipe find(String operation, Predicate<String> matches) {
        Map<String, Recipe> m = recipes.get(operation);
        if (m == null) return null;
        for (Recipe r : m.values()) if (matches.test(r.input())) return r;
        return null;
    }

    public List<Recipe> recipes(String operation) {
        Map<String, Recipe> m = recipes.get(operation);
        return m == null ? List.of() : List.copyOf(m.values());
    }

    /** A byproduct entry for any slurry without its own. */
    public static final String ANY = "*";

    /** What a Sifter sorts out of {@code source}'s slurry (the smelted item's id): its own entry's, else the "*" one's. */
    public List<WorksRules.Output> byproducts(String source) {
        List<WorksRules.Output> own = byproducts.get(source);
        return own != null ? own : byproducts.getOrDefault(ANY, List.of());
    }

    /** The first fuel whose input {@code matches}, or null. */
    public Fuel fuel(Predicate<String> matches) {
        for (Fuel f : fuels.values()) if (matches.test(f.input())) return f;
        return null;
    }

    public int size() {
        int n = byproducts.size() + fuels.size();
        for (Map<String, Recipe> m : recipes.values()) n += m.size();
        return n;
    }

    public record Result(ProcessBook book, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        ProcessBook book = new ProcessBook();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().endsWith(".json")) continue;
            String where = f.namespace() + ":" + f.path();
            try {
                if (f.path().startsWith(PROCESS)) {
                    String rest = f.path().substring(PROCESS.length(), f.path().length() - 5);
                    int slash = rest.indexOf('/');
                    if (slash < 0 || rest.indexOf('/', slash + 1) >= 0) continue;
                    String op = rest.substring(0, slash);
                    if (!OPERATIONS.contains(op) && !rich(op)) throw new IllegalArgumentException("no operation " + op);
                    String id = id(f.namespace(), rest.substring(slash + 1));
                    Map<String, Object> m = Json.parseObject(f.text());
                    Map<String, Recipe> ops = book.recipes.computeIfAbsent(op, k -> new LinkedHashMap<>());
                    ops.remove(id);
                    if (Boolean.TRUE.equals(m.get("disabled"))) continue;
                    int count = m.get("count") instanceof Number n ? n.intValue() : 1;
                    if (count < 1 || count > 64) throw new IllegalArgumentException("count must be 1 to 64");
                    ops.put(id, new Recipe(id, input(m), count, outputs(m)));
                } else if (f.path().startsWith(BYPRODUCT)) {
                    Map<String, Object> m = Json.parseObject(f.text());
                    String source = String.valueOf(m.get("source"));
                    if (!source.contains(":") && !source.equals(ANY)) throw new IllegalArgumentException("source must be an item id or *");
                    book.byproducts.remove(source);
                    if (!Boolean.TRUE.equals(m.get("disabled"))) book.byproducts.put(source, outputs(m));
                } else if (f.path().startsWith(BURN)) {
                    String name = f.path().substring(BURN.length(), f.path().length() - 5);
                    if (name.contains("/")) continue;
                    String id = id(f.namespace(), name);
                    Map<String, Object> m = Json.parseObject(f.text());
                    book.fuels.remove(id);
                    if (Boolean.TRUE.equals(m.get("disabled"))) continue;
                    double mana = m.get("mana") instanceof Number n ? n.doubleValue() : -1;
                    if (mana <= 0) throw new IllegalArgumentException("mana must be above 0");
                    book.fuels.put(id, new Fuel(id, input(m), mana));
                }
            } catch (RuntimeException e) {
                errors.add(where + ": " + e.getMessage());
            }
        }
        return new Result(book, errors);
    }

    private static String id(String namespace, String name) {
        return namespace.equals("relicforge") ? name : namespace + ":" + name;
    }

    private static String input(Map<String, Object> m) {
        String in = String.valueOf(m.get("input"));
        if (!in.contains(":")) throw new IllegalArgumentException("input must be an item id or #tag");
        return in;
    }

    private static List<WorksRules.Output> outputs(Map<String, Object> m) {
        if (!(m.get("outputs") instanceof List<?> l) || l.isEmpty()) throw new IllegalArgumentException("needs outputs");
        List<WorksRules.Output> out = new ArrayList<>();
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> e)) throw new IllegalArgumentException("an output must be an object");
            String item = String.valueOf(e.get("item"));
            if (!item.contains(":")) throw new IllegalArgumentException("output item must be an item id");
            int count = e.get("count") instanceof Number n ? n.intValue() : 1;
            double chance = e.get("chance") instanceof Number n ? n.doubleValue() : 1;
            if (count < 1 || count > 64 || chance <= 0 || chance > 1) throw new IllegalArgumentException("bad count or chance for " + item);
            out.add(new WorksRules.Output(item, count, chance));
        }
        return Collections.unmodifiableList(out);
    }
}
