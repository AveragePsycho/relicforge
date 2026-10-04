package com.jams.relicforge.core.compose;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which relics or attacks a rule or modifier applies to, by tag (see {@code RelicTags}):
 * {@code "for": {"any": ["element:fire"], "all": ["projectile"], "none": ["role:reactive"]}}.
 * Empty sets don't filter: {@link #ALL} matches everything. A relic's own motifs always apply to it;
 * scopes matter for rules that come from elsewhere (artifacts, set bonuses, stats).
 */
public record Scope(Set<String> any, Set<String> all, Set<String> none) {
    public static final Scope ALL = new Scope(Set.of(), Set.of(), Set.of());

    public Scope {
        any = Set.copyOf(any);
        all = Set.copyOf(all);
        none = Set.copyOf(none);
    }

    public static Scope anyOf(String... tags) {
        return new Scope(Set.of(tags), Set.of(), Set.of());
    }

    public boolean matches(Set<String> tags) {
        for (String t : none) if (tags.contains(t)) return false;
        for (String t : all) if (!tags.contains(t)) return false;
        if (any.isEmpty()) return true;
        for (String t : any) if (tags.contains(t)) return true;
        return false;
    }

    public boolean isAll() {
        return any.isEmpty() && all.isEmpty() && none.isEmpty();
    }

    /** From JSON: an object with any/all/none lists, or a bare list (meaning "any"). */
    public static Scope read(Object v) {
        if (v instanceof List<?> l) return new Scope(strings(l), Set.of(), Set.of());
        if (!(v instanceof Map<?, ?> m)) return ALL;
        return new Scope(strings(m.get("any")), strings(m.get("all")), strings(m.get("none")));
    }

    public Map<String, Object> write() {
        Map<String, Object> j = new LinkedHashMap<>();
        if (!any.isEmpty()) j.put("any", sorted(any));
        if (!all.isEmpty()) j.put("all", sorted(all));
        if (!none.isEmpty()) j.put("none", sorted(none));
        return j;
    }

    private static Set<String> strings(Object v) {
        Set<String> out = new LinkedHashSet<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    private static List<String> sorted(Set<String> s) {
        List<String> l = new ArrayList<>(s);
        l.sort(String::compareTo);
        return l;
    }
}
