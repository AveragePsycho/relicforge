package com.jams.relicforge.core.ui.panel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One piece of a panel (rf83): a kind, an id (empty for widgets nobody can act on), its properties
 * and its children. The kinds and what they take are in {@link Widgets}; the client draws each kind
 * one way, so every panel looks and behaves alike.
 */
public record Widget(String kind, String id, Map<String, Object> props, List<Widget> children) {
    public Widget {
        props = Collections.unmodifiableMap(new LinkedHashMap<>(props));
        children = List.copyOf(children);
    }

    public Object prop(String key) {
        return props.get(key);
    }

    public double num(String key, double fallback) {
        return props.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }

    public String str(String key, String fallback) {
        return props.get(key) instanceof String s ? s : fallback;
    }

    public boolean bool(String key, boolean fallback) {
        return props.get(key) instanceof Boolean b ? b : fallback;
    }

    /** Whether the player may act on it (widgets are enabled unless they say otherwise). */
    public boolean enabled() {
        return bool("enabled", true);
    }

    /** A choice's options (or a strip's tiles): each a map with at least a "value". */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> options() {
        Object o = props.get("options");
        if (!(o instanceof List<?> list)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object e : list) if (e instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
        return out;
    }

    /** A list property (empty if absent). */
    public List<Object> list(String key) {
        return props.get(key) instanceof List<?> l ? new ArrayList<>(l) : List.of();
    }

    /** The same widget with one more property. */
    public Widget with(String key, Object value) {
        Map<String, Object> p = new LinkedHashMap<>(props);
        p.put(key, value);
        return new Widget(kind, id, p, children);
    }

    /** This widget or a descendant with that id, or null. */
    public Widget find(String id) {
        if (!id.isEmpty() && id.equals(this.id)) return this;
        for (Widget c : children) {
            Widget w = c.find(id);
            if (w != null) return w;
        }
        return null;
    }

    /** Every widget in the tree, this first. */
    public List<Widget> flatten() {
        List<Widget> out = new ArrayList<>();
        flatten(out);
        return out;
    }

    private void flatten(List<Widget> out) {
        out.add(this);
        for (Widget c : children) c.flatten(out);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        if (!id.isEmpty()) m.put("id", id);
        if (!props.isEmpty()) m.put("props", props);
        if (!children.isEmpty()) {
            List<Object> cs = new ArrayList<>();
            for (Widget c : children) cs.add(c.toMap());
            m.put("children", cs);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    public static Widget fromMap(Map<?, ?> m) {
        String kind = String.valueOf(m.get("kind"));
        String id = m.get("id") instanceof String s ? s : "";
        Map<String, Object> props = m.get("props") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
        List<Widget> children = new ArrayList<>();
        if (m.get("children") instanceof List<?> cs) for (Object c : cs) if (c instanceof Map<?, ?> cm) children.add(fromMap(cm));
        return new Widget(kind, id, props, children);
    }
}
