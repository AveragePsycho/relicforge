package com.jams.relicforge.core.ui.panel;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A relic's panel (rf83): a title, an accent colour and one page per part with something to set.
 * Built by the server for one player and one relic ({@code relic} is its seed), drawn by the client
 * with one renderer, so a new rite gets a polished screen by describing it.
 */
public record Panel(long relic, Map<String, Object> title, int accent, List<Page> pages) {
    public Panel {
        pages = List.copyOf(pages);
    }

    public Page page(String id) {
        for (Page p : pages) if (p.id().equals(id)) return p;
        return null;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("relic", Long.toString(relic));
        m.put("title", title);
        m.put("accent", (double) (accent & 0xFFFFFF));
        List<Object> ps = new ArrayList<>();
        for (Page p : pages) ps.add(p.toMap());
        m.put("pages", ps);
        return Json.write(m);
    }

    @SuppressWarnings("unchecked")
    public static Panel fromJson(String text) {
        Map<String, Object> m = Json.parseObject(text);
        List<Page> pages = new ArrayList<>();
        if (m.get("pages") instanceof List<?> ps) for (Object p : ps) if (p instanceof Map<?, ?> pm) pages.add(Page.fromMap(pm));
        return new Panel(Long.parseLong(String.valueOf(m.get("relic"))), (Map<String, Object>) m.get("title"),
                ((Number) m.getOrDefault("accent", 0xC8A050)).intValue(), pages);
    }
}
