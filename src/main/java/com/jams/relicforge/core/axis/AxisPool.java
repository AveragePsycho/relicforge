package com.jams.relicforge.core.axis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Every entry the generator and the forge can draw from, grouped by axis. */
public final class AxisPool {
    private final Map<AxisType, Map<String, AxisEntry>> byAxis = new EnumMap<>(AxisType.class);

    public AxisPool() {
        for (AxisType type : AxisType.values()) byAxis.put(type, new LinkedHashMap<>());
    }

    public AxisPool add(AxisEntry entry) {
        Map<String, AxisEntry> map = byAxis.get(entry.axis());
        if (map.putIfAbsent(entry.id(), entry) != null) {
            throw new IllegalArgumentException("duplicate " + entry.axis().id() + " entry: " + entry.id());
        }
        return this;
    }

    /** Swaps in a new version of an entry already in the pool, keeping its place in the roll order. */
    public AxisPool replace(AxisEntry entry) {
        Map<String, AxisEntry> map = byAxis.get(entry.axis());
        if (!map.containsKey(entry.id())) throw new IllegalArgumentException("no " + entry.axis().id() + " entry to replace: " + entry.id());
        map.put(entry.id(), entry);
        return this;
    }

    /** Entries in registration order, which keeps weighted rolls deterministic. */
    public List<AxisEntry> entries(AxisType axis) {
        return Collections.unmodifiableList(new ArrayList<>(byAxis.get(axis).values()));
    }

    public Optional<AxisEntry> get(AxisType axis, String id) {
        return Optional.ofNullable(byAxis.get(axis).get(id));
    }

    public AxisEntry require(AxisType axis, String id) {
        return get(axis, id).orElseThrow(() -> new IllegalArgumentException("unknown " + axis.id() + " entry: " + id));
    }

    public int size() {
        int n = 0;
        for (Map<String, AxisEntry> m : byAxis.values()) n += m.size();
        return n;
    }
}
