package com.jams.relicforge.core.ui.panel;

import java.util.LinkedHashMap;
import java.util.Map;

/** One tab of a panel (rf83): what a relic part (its rite, later its arrays) lets you set. */
public record Page(String id, Map<String, Object> title, Widget body) {
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("body", body.toMap());
        return m;
    }

    @SuppressWarnings("unchecked")
    public static Page fromMap(Map<?, ?> m) {
        return new Page(String.valueOf(m.get("id")), m.get("title") instanceof Map<?, ?> t ? (Map<String, Object>) t : Txt.lit(""),
                Widget.fromMap((Map<?, ?>) m.get("body")));
    }
}
