package com.jams.relicforge.core.data;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.SynergyTable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the axis pool and synergy table from datapack files. Pure: the Minecraft side lists the
 * files and hands over their text, the client rebuilds the same pool from what the server sends.
 *
 * Files, under {@code data/<namespace>/relicforge/}:
 *   {@code <axis>/<name>.json}     one entry; axis is delivery, payload, motif, modifier, element or form.
 *                                  Its id is the name, or "namespace:name" outside the relicforge namespace.
 *   {@code synergies/<name>.json}  {"pairs": [{"a": "water", "b": "ice", "score": 2}, ...]}
 * Packs override files by path the usual way; "disabled": true removes an entry.
 * Roll order (which matters for seeded rolls) is each entry's "order", then id.
 */
public final class PoolLoader {
    private PoolLoader() {}

    /** One datapack file: its namespace, its path below "relicforge/", and its text. */
    public record RawFile(String namespace, String path, String text) {}

    public record Result(AxisPool pool, SynergyTable synergies, List<String> errors, int entries) {}

    /** {@link #load(List, KnownIds)} without the game's registries: every item, block and creature id passes. */
    public static Result load(List<RawFile> files) {
        return load(files, KnownIds.ANY);
    }

    /** The pool and synergies in {@code files}, refusing entries that name what {@code ids} or the pool doesn't have. */
    public static Result load(List<RawFile> files, KnownIds ids) {
        List<String> errors = new ArrayList<>();
        record Pending(AxisEntry entry, double order, String source) {}
        Map<String, Pending> byKey = new LinkedHashMap<>();
        SynergyTable synergies = new SynergyTable();

        for (RawFile f : files) {
            String path = f.path();
            int slash = path.indexOf('/');
            if (slash < 0 || !path.endsWith(".json")) continue;
            String folder = path.substring(0, slash);
            String name = path.substring(slash + 1, path.length() - 5);
            Map<String, Object> json;
            try {
                json = Json.parseObject(f.text());
            } catch (RuntimeException | StackOverflowError e) {
                errors.add(f.namespace() + ":" + path + ": " + e.getMessage());
                continue;
            }
            if (folder.equals("synergies")) {
                readSynergies(json, synergies, errors, f);
                continue;
            }
            AxisType axis = AxisJson.axisOfFolder(folder);
            if (axis == null) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            String key = axis.id() + "/" + id;
            if (AxisJson.disabled(json)) {
                byKey.remove(key);
                continue;
            }
            try {
                // An override without its own "order" keeps the place of the entry it replaces.
                Pending previous = byKey.get(key);
                double order = json.containsKey("order") || previous == null ? AxisJson.order(json) : previous.order();
                AxisEntry entry = AxisJson.read(axis, id, json);
                String problem = AxisJson.problem(entry);
                if (problem != null) {
                    errors.add(f.namespace() + ":" + path + ": " + problem);
                    continue;
                }
                byKey.put(key, new Pending(entry, order, f.namespace() + ":" + path));
            } catch (RuntimeException | StackOverflowError e) {
                errors.add(f.namespace() + ":" + path + ": " + e.getMessage());
            }
        }

        // rf246: what an entry names elsewhere (resources, the game's items and creatures) is checked once all are read.
        Map<String, com.jams.relicforge.core.resource.ResourceSpec> resources = new LinkedHashMap<>();
        for (Pending p : byKey.values()) {
            if (p.entry().axis() == AxisType.RESOURCE) resources.put(p.entry().id(), p.entry().resource());
        }
        byKey.values().removeIf(p -> {
            String problem = PoolChecks.problem(p.entry(), resources, ids);
            if (problem != null) errors.add(p.source() + ": " + problem);
            return problem != null;
        });

        List<Pending> ordered = new ArrayList<>(byKey.values());
        ordered.sort(Comparator.comparingDouble(Pending::order).thenComparing(p -> p.entry().id()));
        AxisPool pool = new AxisPool();
        for (Pending p : ordered) pool.add(p.entry());
        return new Result(pool, synergies, errors, ordered.size());
    }

    private static void readSynergies(Map<String, Object> json, SynergyTable table, List<String> errors, RawFile f) {
        if (!(json.get("pairs") instanceof List<?> pairs)) return;
        for (Object o : pairs) {
            if (o instanceof Map<?, ?> m && m.get("a") instanceof String a && m.get("b") instanceof String b && m.get("score") instanceof Number n) {
                table.set(a, b, n.intValue());
            } else {
                errors.add(f.namespace() + ":" + f.path() + ": bad synergy pair " + o);
            }
        }
    }

    /** The files that reproduce {@code pool} and {@code synergies} exactly (used to ship the defaults). */
    public static Map<String, String> export(AxisPool pool, SynergyTable synergies) {
        Map<String, String> out = new LinkedHashMap<>();
        int order = 0;
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : pool.entries(axis)) {
                out.put(AxisJson.folder(axis) + "/" + e.id() + ".json", Json.write(AxisJson.write(e, order++)));
            }
        }
        List<Object> pairs = new ArrayList<>();
        for (Map.Entry<String, Integer> p : synergies.pairs().entrySet()) {
            String[] ab = p.getKey().split("\\|");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("a", ab[0]);
            m.put("b", ab[1]);
            m.put("score", p.getValue());
            pairs.add(m);
        }
        Map<String, Object> syn = new LinkedHashMap<>();
        syn.put("pairs", pairs);
        out.put("synergies/default.json", Json.write(syn));
        return out;
    }
}
