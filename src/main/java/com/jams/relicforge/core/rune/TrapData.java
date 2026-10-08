package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wild traps from datapacks (rf148): {@code relicforge/rune_trap/<id>.json} ({@link TrapBlueprint}) and
 * {@code relicforge/rune_trap_site/<id>.json} ({@link TrapSite}). Pure, like {@link RuneData}; a later
 * pack replaces an entry by id, and {@code "disabled": true} removes it.
 */
public final class TrapData {
    public static final String TRAPS = "rune_trap/", SITES = "rune_trap_site/";

    private final List<TrapBlueprint> traps;
    private final List<TrapSite> sites;

    public TrapData(List<TrapBlueprint> traps, List<TrapSite> sites) {
        this.traps = List.copyOf(traps);
        this.sites = List.copyOf(sites);
    }

    public static final TrapData EMPTY = new TrapData(List.of(), List.of());

    public List<TrapBlueprint> traps() {
        return traps;
    }

    public List<TrapSite> sites() {
        return sites;
    }

    public TrapBlueprint trap(String id) {
        for (TrapBlueprint b : traps) if (b.id().equals(id)) return b;
        return null;
    }

    public record Result(TrapData data, List<String> errors) {}

    public static Result load(List<PoolLoader.RawFile> files) {
        List<String> errors = new ArrayList<>();
        Map<String, Map<String, Object>> traps = entries(files, TRAPS, errors), sites = entries(files, SITES, errors);
        List<TrapBlueprint> t = new ArrayList<>();
        traps.forEach((id, m) -> {
            try {
                t.add(TrapBlueprint.read(id, m));
            } catch (RuntimeException e) {
                errors.add("rune_trap " + e.getMessage());
            }
        });
        List<TrapSite> s = new ArrayList<>();
        sites.forEach((id, m) -> {
            try {
                s.add(TrapSite.read(id, m));
            } catch (RuntimeException e) {
                errors.add("rune_trap_site " + e.getMessage());
            }
        });
        return new Result(new TrapData(t, s), errors);
    }

    private static Map<String, Map<String, Object>> entries(List<PoolLoader.RawFile> files, String folder, List<String> errors) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (PoolLoader.RawFile f : files) {
            if (!f.path().startsWith(folder) || !f.path().endsWith(".json")) continue;
            String name = f.path().substring(folder.length(), f.path().length() - 5);
            if (name.contains("/")) continue;
            String id = f.namespace().equals("relicforge") ? name : f.namespace() + ":" + name;
            try {
                Map<String, Object> m = Json.parseObject(f.text());
                out.remove(id);
                if (!Boolean.TRUE.equals(m.get("disabled"))) out.put(id, m);
            } catch (RuntimeException e) {
                errors.add(f.namespace() + ":" + f.path() + ": " + e.getMessage());
            }
        }
        return out;
    }
}
