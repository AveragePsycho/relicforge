package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every reagent, by id and by item (rf106). Built from {@code relicforge/reagent/*.json} in data packs; an
 * entry with {@code "disabled": true} removes the reagent of that id. Essences aren't listed: any relic shard
 * is one ({@link Reagent#essence}).
 */
public final class ReagentBook {
    public static final String FOLDER = "reagent/";

    private final Map<String, Reagent> byId = new LinkedHashMap<>();
    private final Map<String, Reagent> byItem = new LinkedHashMap<>();

    public void add(Reagent r) {
        Reagent old = byId.remove(r.id());
        if (old != null) byItem.remove(old.item());
        byId.put(r.id(), r);
        byItem.put(r.item(), r);
    }

    public void remove(String id) {
        Reagent old = byId.remove(id);
        if (old != null) byItem.remove(old.item());
    }

    public Reagent get(String id) {
        return byId.get(id);
    }

    /** The reagent an item is ("minecraft:sugar"), or null. */
    public Reagent forItem(String itemId) {
        return byItem.get(itemId);
    }

    public Collection<Reagent> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public int size() {
        return byId.size();
    }

    public record Result(ReagentBook book, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        Map<String, Map<String, Object>> entries = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(FOLDER) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(FOLDER.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                entries.remove(id);
                entries.put(id, Json.parseObject(f.text()));
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        ReagentBook book = new ReagentBook();
        for (Map.Entry<String, Map<String, Object>> e : entries.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue().get("disabled"))) {
                book.remove(e.getKey());
                continue;
            }
            try {
                book.add(Reagent.read(e.getKey(), e.getValue()));
            } catch (IllegalArgumentException ex) {
                errors.add(ex.getMessage());
            }
        }
        return new Result(book, errors);
    }
}
