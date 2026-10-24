package com.jams.relicforge.core.seal;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Seals relic's talisman case (cornerstone 26), kept on its stack: what it holds, and which talisman the next
 * release lets out. Immutable.
 *
 * @param held     the sealed talismans, oldest first
 * @param selected the one a release lets out (an index into held; clamped)
 */
public record SealCase(List<Sealed> held, int selected) {
    public static final SealCase EMPTY = new SealCase(List.of(), 0);

    public SealCase {
        held = List.copyOf(held);
        selected = held.isEmpty() ? 0 : Math.max(0, Math.min(held.size() - 1, selected));
    }

    public Sealed chosen() {
        return held.isEmpty() ? null : held.get(selected);
    }

    /** With {@code s} sealed in (it becomes the chosen one), or null if the case has no room. */
    public SealCase add(Sealed s, int slots) {
        if (held.size() >= slots) return null;
        List<Sealed> out = new ArrayList<>(held);
        out.add(s);
        return new SealCase(out, out.size() - 1);
    }

    /** Without the talisman at {@code i} (let out, or taken out of the case). */
    public SealCase remove(int i) {
        if (i < 0 || i >= held.size()) return this;
        List<Sealed> out = new ArrayList<>(held);
        out.remove(i);
        return new SealCase(out, i <= selected ? selected - 1 : selected);
    }

    public SealCase select(int i) {
        return i < 0 || i >= held.size() ? this : new SealCase(held, i);
    }

    /** More talismans than the case now holds (a modifier lost in forging): the newest of them, beyond it, are returned. */
    public List<Sealed> overflow(int slots) {
        return held.size() <= slots ? List.of() : held.subList(slots, held.size());
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> l = new ArrayList<>();
        for (Sealed s : held) l.add(s.toMap());
        m.put("held", l);
        m.put("selected", (double) selected);
        return Json.write(m);
    }

    public static SealCase fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Sealed> held = new ArrayList<>();
            if (m.get("held") instanceof List<?> l) {
                for (Object o : l) {
                    Sealed s = o instanceof Map<?, ?> sm ? Sealed.fromMap(sm) : null;
                    if (s != null) held.add(s);
                }
            }
            return new SealCase(held, (int) Sealed.num(m.get("selected")));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
