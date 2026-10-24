package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.panel.Page;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Every translated text on a panel page has lang taking exactly its arguments, all the way down (cornerstones 42-49). */
final class PanelTexts {
    private PanelTexts() {}

    static void check(Page page) {
        walk(page.toMap());
    }

    private static void walk(Object o) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String key) {
                String template = TestLang.map().get(key);
                assertNotNull(template, "missing lang " + key);
                List<?> args = m.get("a") instanceof List<?> l ? l : List.of();
                assertEquals(args.size(), TestLang.placeholders(template), key + " argument count");
            }
            for (Object v : m.values()) walk(v);
        } else if (o instanceof List<?> l) {
            for (Object v : l) walk(v);
        }
    }
}
