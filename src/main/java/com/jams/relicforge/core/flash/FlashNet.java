package com.jams.relicforge.core.flash;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Flash Marks relic's inked weapons (cornerstone 30), kept on its stack: each ink's id and the name of the weapon it
 * went on. A weapon carries the same id in its own tag; ink wiped here is gone from it too, wherever it is. Thrown
 * marks aren't kept: they're the running server's. Immutable.
 */
public record FlashNet(List<Ink> inks, int next) {
    public static final FlashNet NEW = new FlashNet(List.of(), 1);

    /** One inked weapon. */
    public record Ink(int id, String name) {}

    public FlashNet {
        inks = List.copyOf(inks);
    }

    public boolean has(int id) {
        return inks.stream().anyMatch(i -> i.id() == id);
    }

    /** With a new ink on a weapon named {@code name}; the oldest is wiped past {@code max}. */
    public FlashNet ink(String name, int max) {
        List<Ink> l = new ArrayList<>(inks);
        l.add(new Ink(next, name));
        while (l.size() > Math.max(1, max)) l.remove(0);
        return new FlashNet(l, next + 1);
    }

    /** The id the next ink gets. */
    public int nextId() {
        return next;
    }

    public FlashNet wipe(int id) {
        List<Ink> l = new ArrayList<>(inks);
        l.removeIf(i -> i.id() == id);
        return new FlashNet(l, next);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> l = new ArrayList<>();
        for (Ink i : inks) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", i.id());
            o.put("name", i.name());
            l.add(o);
        }
        m.put("inks", l);
        m.put("next", next);
        return Json.write(m);
    }

    public static FlashNet fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Ink> l = new ArrayList<>();
            if (m.get("inks") instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> i && i.get("id") instanceof Number n) l.add(new Ink(n.intValue(), String.valueOf(i.get("name"))));
                }
            }
            int next = m.get("next") instanceof Number n ? n.intValue() : 1;
            for (Ink i : l) next = Math.max(next, i.id() + 1);
            return new FlashNet(l, next);
        } catch (RuntimeException e) {
            return NEW;
        }
    }
}
